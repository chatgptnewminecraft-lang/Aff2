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

# The dedicated TerraMine endpoint accepts only the command family supported by TerraMineCore.
valid_commands = [
    "status",
    "set block DIRT 10",
    "set tool stone 500",
    "set pass stone 1000",
    "set warehouse 2 2000",
    "set upgrade magnet 1 300",
    "free upgrade magnet 1",
    "disable block DIRT",
    "level mine stone 20",
    "level upgrade magnet 1 50",
    "regen default 300",
    "regen reset earth",
    "ah formula 2.0 1.0",
    "luck 1 2.5",
    "blocks list stone",
    "blocks stone STONE 10",
    "quest set daily_earth daily earth DIRT 100 250",
    "quest disable daily_earth",
    "quest list",
]
for command in valid_commands:
    normalized = MODULE.validate_terramine_command(command)
    if not normalized or not normalized.startswith("tmeconomy "):
        raise SystemExit(f"TerraMine command should be accepted: {command}")
invalid_commands = [
    "stop",
    "op somebody",
    "set block DIRT 10; stop",
    "set block DIRT -1",
    "set tool unknown_mine 10",
    "level mine depths 10",
    "set tool depths 10",
    "free pass depths",
    "level mine depths 10",
    "free block DIRT",
    "set warehouse 11 10",
    "ah formula NaN 1",
    "quest set x monthly earth DIRT 10 5",
    "blocks ../../plugins config 1",
]
for command in invalid_commands:
    if MODULE.validate_terramine_command(command) is not None:
        raise SystemExit(f"Unsafe/invalid TerraMine command was accepted: {command}")
# Route decorators must remain attached to the intended handlers.
route_map = {rule.endpoint: rule.rule for rule in APP.url_map.iter_rules()}
if route_map.get("api_command") != "/api/servers/<server_id>/command":
    raise SystemExit("The standard console command route is not registered.")
if route_map.get("api_terramine_command") != "/api/servers/<server_id>/terramine/command":
    raise SystemExit("The TerraMine allowlisted command route is not registered.")
if route_map.get("api_terramine_status") != "/api/servers/<server_id>/terramine/status":
    raise SystemExit("The TerraMine status route is not registered.")
print("D.Mine Flask routes/static assets and TerraMine command allowlist OK.")
