#!/usr/bin/env python3
"""Exercise the actual Flask routes used by D.Mine's UI without starting a server."""
from __future__ import annotations

import importlib.util
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SPEC = importlib.util.spec_from_file_location("dmine_app_check", ROOT / "app.py")
if SPEC is None or SPEC.loader is None:
    raise SystemExit("Unable to load app.py")
MODULE = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(MODULE)

APP = MODULE.app
APP.config.update(TESTING=True, SECRET_KEY="ci-test-only-not-a-real-secret")
CLIENT = APP.test_client()

for template_name in ("app.html", "auth.html"):
    try:
        APP.jinja_env.get_template(template_name)
    except Exception as exc:
        raise SystemExit(f"Flask template {template_name} failed to load: {exc}") from exc

for asset in ("css/app.css", "js/app.js"):
    response = CLIENT.get("/static/" + asset)
    if response.status_code != 200:
        raise SystemExit(f"/static/{asset} returned HTTP {response.status_code}")
    if not response.data:
        raise SystemExit(f"/static/{asset} is empty")
    print(f"/static/{asset}: HTTP {response.status_code}, {len(response.data)} bytes")

print("D.Mine Flask templates and active static routes OK.")
