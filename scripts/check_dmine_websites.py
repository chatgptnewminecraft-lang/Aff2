#!/usr/bin/env python3
"""Static integrity checks for D.Mine's local/public website previews."""
from __future__ import annotations

import json
import re
from html.parser import HTMLParser
from pathlib import Path
from urllib.parse import unquote, urlsplit

ROOT = Path(__file__).resolve().parents[1]
SITES = ROOT / "websites"


class AssetParser(HTMLParser):
    def __init__(self) -> None:
        super().__init__(convert_charrefs=True)
        self.refs: list[str] = []

    def handle_starttag(self, tag, attrs) -> None:
        for key, value in attrs:
            if key.lower() in {"src", "href", "poster"} and value:
                self.refs.append(value.strip())


def local_ref(value: str) -> str | None:
    value = value.strip()
    if not value or value.startswith(("#", "//")):
        return None
    parsed = urlsplit(value)
    if parsed.scheme.lower() in {"http", "https", "data", "mailto", "tel", "javascript"}:
        return None
    path = unquote(parsed.path).lstrip("/")
    if not path:
        return None
    return path


def scan_site(root: Path) -> tuple[int, list[str]]:
    queue = [("index.html",)]
    seen: set[str] = set()
    missing: list[str] = []
    css_url = re.compile(r'''url\(\s*(['"]?)(.*?)\1\s*\)''', re.IGNORECASE)
    while queue and len(seen) < 1000:
        rel = queue.pop(0)[0]
        if rel in seen:
            continue
        seen.add(rel)
        candidate = (root / rel).resolve()
        if candidate != root.resolve() and root.resolve() not in candidate.parents:
            missing.append(rel + " (unsafe path)")
            continue
        if not candidate.is_file():
            missing.append(rel)
            continue
        suffix = candidate.suffix.lower()
        if suffix in {".html", ".htm"}:
            parser = AssetParser()
            try:
                parser.feed(candidate.read_text(encoding="utf-8", errors="replace"))
            except OSError:
                missing.append(rel + " (unreadable)")
                continue
            refs = parser.refs
        elif suffix == ".css":
            text = candidate.read_text(encoding="utf-8", errors="replace")
            refs = [m.group(2) for m in css_url.finditer(text)]
        else:
            continue
        for raw in refs:
            local = local_ref(raw)
            if local is None:
                continue
            target = (Path(rel).parent / local).as_posix()
            if target not in seen:
                queue.append((target,))
    return len(seen), missing


def main() -> None:
    if not SITES.is_dir():
        raise SystemExit("websites directory is missing")
    roots = sorted(p for p in SITES.iterdir() if p.is_dir() and (p / "index.html").is_file())
    if not roots:
        raise SystemExit("No website index.html files found")
    for root in roots:
        manifest = root / "site.json"
        if not manifest.is_file():
            raise SystemExit(f"{root.name}: site.json is missing")
        data = json.loads(manifest.read_text(encoding="utf-8"))
        if data.get("payments_enabled", False):
            raise SystemExit(f"{root.name}: payments_enabled must remain false until payment provider and rank delivery are tested")
        checked, missing = scan_site(root)
        if missing:
            raise SystemExit(f"{root.name}: missing local preview assets: " + ", ".join(sorted(set(missing))[:20]))
        print(f"{root.name}: preview OK, {checked} HTML/CSS/local asset files checked, payments disabled")


if __name__ == "__main__":
    main()
