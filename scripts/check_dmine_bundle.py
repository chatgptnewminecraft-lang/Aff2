#!/usr/bin/env python3
"""Check that the committed D.Mine Flask templates and static assets are the ones served."""
from __future__ import annotations

from pathlib import Path
import re

ROOT = Path(__file__).resolve().parents[1]
APP = ROOT / "app.py"
APP_HTML = ROOT / "app.html"
AUTH_HTML = ROOT / "auth.html"
ROOT_CSS = ROOT / "app.css"
ROOT_JS = ROOT / "app.js"
STATIC_CSS = ROOT / "static" / "css" / "app.css"
STATIC_JS = ROOT / "static" / "js" / "app.js"


def require(condition: bool, message: str) -> None:
    if not condition:
        raise SystemExit(message)


def main() -> None:
    for path in (APP, APP_HTML, AUTH_HTML, ROOT_CSS, ROOT_JS, STATIC_CSS, STATIC_JS):
        require(path.is_file(), f"Required D.Mine file is missing: {path.relative_to(ROOT)}")

    app = APP.read_text(encoding="utf-8")
    html = APP_HTML.read_text(encoding="utf-8")
    auth = AUTH_HTML.read_text(encoding="utf-8")
    require("template_folder=str(APP_DIR)" in app, "Flask must load root app.html/auth.html templates.")
    require('static_folder=str(APP_DIR / "static")' in app, "Flask must serve the committed static directory.")
    require("render_template(\"app.html\"" in app and "render_template(\"auth.html\"" in app,
            "D.Mine app/login routes must render the committed templates.")
    require("name=\"_csrf\"" in auth and "{{ csrf }}" in auth, "Login/register form must submit the CSRF token.")
    require("url_for('static', filename='css/app.css')" in html, "app.html must reference the static CSS file.")
    require("url_for('static', filename='js/app.js')" in html, "app.html must reference the static JS file.")
    require(ROOT_CSS.read_bytes() == STATIC_CSS.read_bytes(), "static/css/app.css is stale; sync it from app.css.")
    require(ROOT_JS.read_bytes() == STATIC_JS.read_bytes(), "static/js/app.js is stale; sync it from app.js.")
    for marker in ("websitePreviewHealth", "websiteLiveLink", "reloadWebsitePreview", "openWebsitePreview", "view-terramine", "terramineBuilderForm", "tmOperation", "terramineCommandForm"):
        require(marker in html or marker in ROOT_JS.read_text(encoding="utf-8"),
                f"Website preview control is missing: {marker}")
    require("validate_terramine_command" in app, "D.Mine TerraMine command allowlist is missing.")
    require("/terramine/command" in app, "D.Mine TerraMine command endpoint is missing.")
    print("D.Mine Flask templates/static paths OK; TerraMine local command editor is included; root and served CSS/JS are synchronized.")


if __name__ == "__main__":
    main()
