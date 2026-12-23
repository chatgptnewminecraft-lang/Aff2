from __future__ import annotations

import io
import atexit
import hashlib
import html
import ipaddress
import socket
import urllib.error
import urllib.parse
import urllib.request
import webbrowser
import json
import os
import re
import secrets
import shutil
import smtplib
import sqlite3
import subprocess
import sys
import threading
import time
import zipfile
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import urlsplit
from collections import deque
from datetime import datetime
from email.message import EmailMessage
from functools import wraps
from html.parser import HTMLParser
from pathlib import Path
from typing import Any
from uuid import uuid4

import psutil
from cryptography.fernet import Fernet, InvalidToken
from flask import (Flask, abort, flash, jsonify, redirect, render_template,
                   request, send_file, session, url_for)
from werkzeug.security import check_password_hash, generate_password_hash
from werkzeug.utils import secure_filename

APP_DIR = Path(__file__).resolve().parent
WEBSITES_ROOT = APP_DIR / "websites"
WEBSITES_ROOT.mkdir(parents=True, exist_ok=True)
INSTANCE_DIR = APP_DIR / "instance"
INSTANCE_DIR.mkdir(exist_ok=True)
DB_PATH = INSTANCE_DIR / "dmine.sqlite3"
KEY_PATH = INSTANCE_DIR / "mail.key"

if os.name == "nt":
    DEFAULT_SERVERS_ROOT = Path(r"C:\MinecraftHosting\Servers")
    DEFAULT_BACKUPS_ROOT = Path(r"C:\MinecraftHosting\Backups")
    DEFAULT_JAVA = os.environ.get("DMINE_JAVA_PATH", r"C:\Program Files\Amazon Corretto\jdk21.0.13_1\bin\java.exe")
    DEFAULT_CONSOLE_LOG_DIR = Path(r"C:\Users\I-Denchik\Desktop\TerraMine-Test\Consol logs")
else:
    DEFAULT_SERVERS_ROOT = APP_DIR / "runtime" / "Servers"
    DEFAULT_BACKUPS_ROOT = APP_DIR / "runtime" / "Backups"
    DEFAULT_JAVA = "java"
    DEFAULT_CONSOLE_LOG_DIR = APP_DIR / "Consol logs"
DEFAULT_CONSOLE_LOG_DIR = Path(os.environ.get("DMINE_CONSOLE_LOG_DIR", str(DEFAULT_CONSOLE_LOG_DIR))).expanduser()

SERVERS_ROOT = Path(os.environ.get("DMINE_SERVERS_DIR", str(DEFAULT_SERVERS_ROOT))).expanduser().resolve()
BACKUPS_ROOT = Path(os.environ.get("DMINE_BACKUPS_DIR", str(DEFAULT_BACKUPS_ROOT))).expanduser().resolve()
SERVERS_ROOT.mkdir(parents=True, exist_ok=True)
BACKUPS_ROOT.mkdir(parents=True, exist_ok=True)

app = Flask(__name__, template_folder=str(APP_DIR), static_folder=str(APP_DIR / "static"), static_url_path="/static")
app.config.update(
    SECRET_KEY=os.environ.get("DMINE_SECRET_KEY") or secrets.token_urlsafe(48),
    SESSION_COOKIE_HTTPONLY=True,
    SESSION_COOKIE_SAMESITE="Lax",
    SESSION_COOKIE_SECURE=False,  # Localhost HTTP only; do not expose this app to the Internet.
    MAX_CONTENT_LENGTH=256 * 1024 * 1024,
    PERMANENT_SESSION_LIFETIME=60 * 60 * 12,
)

# Persist the session secret so sessions survive a normal restart.
SECRET_PATH = INSTANCE_DIR / "session.key"
if not os.environ.get("DMINE_SECRET_KEY"):
    if SECRET_PATH.exists():
        app.secret_key = SECRET_PATH.read_text(encoding="utf-8").strip()
    else:
        SECRET_PATH.write_text(app.secret_key, encoding="utf-8")

DEFAULT_SETTINGS = {
    "accent": "#35c98b", "accent2": "#1d8d72", "bg": "#10151d",
    "panel": "#171f2a", "radius": "18", "theme": "dark",
    "backup_interval_hours": "24", "max_backups": "10",
    "notify_email": "", "smtp_host": "smtp.gmail.com", "smtp_port": "465",
    "smtp_user": "", "smtp_password_enc": "", "backup_email_enabled": "0",
    "console_log_dir": str(DEFAULT_CONSOLE_LOG_DIR),
}


def db() -> sqlite3.Connection:
    con = sqlite3.connect(DB_PATH, timeout=15)
    con.row_factory = sqlite3.Row
    con.execute("PRAGMA foreign_keys = ON")
    return con


def init_db() -> None:
    with db() as con:
        con.executescript("""
        CREATE TABLE IF NOT EXISTS users (
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            email TEXT NOT NULL UNIQUE,
            password_hash TEXT NOT NULL,
            created_at TEXT NOT NULL
        );
        CREATE TABLE IF NOT EXISTS settings (
            key TEXT PRIMARY KEY,
            value TEXT NOT NULL
        );
        CREATE TABLE IF NOT EXISTS servers (
            id TEXT PRIMARY KEY,
            name TEXT NOT NULL,
            software TEXT NOT NULL DEFAULT 'Paper',
            version TEXT NOT NULL DEFAULT '',
            rel_dir TEXT NOT NULL,
            jar_name TEXT NOT NULL DEFAULT 'server.jar',
            java_path TEXT NOT NULL DEFAULT 'java',
            min_ram INTEGER NOT NULL DEFAULT 2,
            max_ram INTEGER NOT NULL DEFAULT 4,
            created_at TEXT NOT NULL
        );
        CREATE TABLE IF NOT EXISTS backups (
            id TEXT PRIMARY KEY,
            server_id TEXT NOT NULL,
            filename TEXT NOT NULL,
            size INTEGER NOT NULL,
            created_at TEXT NOT NULL,
            auto INTEGER NOT NULL DEFAULT 0,
            FOREIGN KEY(server_id) REFERENCES servers(id) ON DELETE CASCADE
        );
        CREATE TABLE IF NOT EXISTS scheduler_state (
            server_id TEXT PRIMARY KEY,
            last_backup REAL NOT NULL DEFAULT 0,
            FOREIGN KEY(server_id) REFERENCES servers(id) ON DELETE CASCADE
        );
        CREATE TABLE IF NOT EXISTS server_locations (
            id TEXT PRIMARY KEY,
            server_id TEXT NOT NULL,
            name TEXT NOT NULL,
            dimension TEXT NOT NULL,
            x REAL NOT NULL, y REAL NOT NULL, z REAL NOT NULL,
            created_at TEXT NOT NULL,
            FOREIGN KEY(server_id) REFERENCES servers(id) ON DELETE CASCADE
        );
        """)
        # Forward-only migrations keep existing D.Mine databases intact.
        columns = {r[1] for r in con.execute("PRAGMA table_info(servers)").fetchall()}
        migrations = {
            "public_address": "TEXT NOT NULL DEFAULT ''",
            "pack_url": "TEXT NOT NULL DEFAULT ''",
            "pack_prompt": "TEXT NOT NULL DEFAULT 'Для игры на TerraMine необходимо принять ресурспак.'",
            "pack_required": "INTEGER NOT NULL DEFAULT 1",
            "pack_sha1": "TEXT NOT NULL DEFAULT ''",
            "pack_file": "TEXT NOT NULL DEFAULT ''",
            "pack_token": "TEXT NOT NULL DEFAULT ''",
        }
        for column, definition in migrations.items():
            if column not in columns:
                con.execute(f"ALTER TABLE servers ADD COLUMN {column} {definition}")
        # A previous build prefilled a placeholder domain that was not actually registered.
        con.execute("UPDATE servers SET public_address='' WHERE lower(public_address) IN ('play.terramine.org','terramine.org')")
        for k, v in DEFAULT_SETTINGS.items():
            con.execute("INSERT OR IGNORE INTO settings(key,value) VALUES(?,?)", (k, v))
        count = con.execute("SELECT COUNT(*) FROM servers").fetchone()[0]
        if count == 0:
            sid = str(uuid4())
            con.execute("""INSERT INTO servers
                (id,name,software,version,rel_dir,jar_name,java_path,min_ram,max_ram,created_at)
                VALUES(?,?,?,?,?,?,?,?,?,?)""",
                (sid, "Мой сервер", "Paper", "", "server-main", "server.jar", DEFAULT_JAVA, 2, 4, now_text()))
            con.execute("INSERT OR IGNORE INTO scheduler_state(server_id,last_backup) VALUES(?,?)", (sid, time.time()))
        # Optional binding to the existing TerraMine server; no copying or moving worlds.
        configured_server = os.environ.get("DMINE_SERVER_PATH", "").strip().strip('"')
        if configured_server:
            target = Path(configured_server).expanduser()
            if target.is_dir():
                first = con.execute("SELECT id,rel_dir FROM servers ORDER BY created_at LIMIT 1").fetchone()
                if first and first["rel_dir"] == "server-main":
                    con.execute("UPDATE servers SET rel_dir=?,jar_name='paper.jar',software='Paper',version='1.20.1',java_path=? WHERE id=?",
                                (str(target.resolve()), os.environ.get("DMINE_JAVA_PATH", DEFAULT_JAVA), first["id"]))


def now_text() -> str:
    return datetime.now().astimezone().strftime("%d.%m.%Y %H:%M:%S %Z")


def settings_all() -> dict[str, str]:
    with db() as con:
        result = {row["key"]: row["value"] for row in con.execute("SELECT key,value FROM settings")}
    for key, value in DEFAULT_SETTINGS.items():
        result.setdefault(key, value)
    return result


def set_settings(values: dict[str, Any]) -> None:
    with db() as con:
        for key, value in values.items():
            con.execute("INSERT INTO settings(key,value) VALUES(?,?) ON CONFLICT(key) DO UPDATE SET value=excluded.value",
                        (key, str(value)))


def user_count() -> int:
    with db() as con:
        return int(con.execute("SELECT COUNT(*) FROM users").fetchone()[0])


def csrf_token() -> str:
    token = session.get("csrf_token")
    if not token:
        token = secrets.token_urlsafe(32)
        session["csrf_token"] = token
    return token


@app.before_request
def security_checks():
    csrf_token()
    if request.method in {"POST", "PUT", "PATCH", "DELETE"}:
        supplied = request.headers.get("X-CSRF-Token") or request.form.get("_csrf", "")
        if not secrets.compare_digest(str(supplied), str(session.get("csrf_token", ""))):
            if request.path.startswith("/api/"):
                return jsonify(error="Сессия устарела. Обнови страницу и попробуй снова."), 400
            abort(400)


def login_required(fn):
    @wraps(fn)
    def wrapped(*args, **kwargs):
        if not session.get("user_id"):
            if request.path.startswith("/api/"):
                return jsonify(error="Нужно войти в D.Mine заново."), 401
            return redirect(url_for("login"))
        return fn(*args, **kwargs)
    return wrapped


def json_error(message: str, code: int = 400):
    return jsonify(error=message), code


def get_server(server_id: str | None):
    with db() as con:
        if server_id:
            row = con.execute("SELECT * FROM servers WHERE id=?", (server_id,)).fetchone()
        else:
            row = con.execute("SELECT * FROM servers ORDER BY created_at LIMIT 1").fetchone()
    return row


def server_dir(server_row) -> Path:
    if not server_row:
        raise ValueError("Сервер не найден")
    configured = Path(str(server_row["rel_dir"])).expanduser()
    # Absolute paths are allowed only when explicitly saved in this local owner panel.
    # This lets D.Mine control an existing server without moving its world folder.
    candidate = configured.resolve() if configured.is_absolute() else (SERVERS_ROOT / configured).resolve()
    if not configured.is_absolute() and candidate != SERVERS_ROOT and SERVERS_ROOT not in candidate.parents:
        raise ValueError("Недопустимый путь папки сервера")
    if configured.is_absolute() and not candidate.is_dir():
        raise ValueError("Указанная папка существующего сервера не найдена")
    candidate.mkdir(parents=True, exist_ok=True)
    return candidate


def safe_child(base: Path, relative: str) -> Path:
    relative = (relative or "").replace("\\", "/")
    p = Path(relative)
    if p.is_absolute() or any(part in {"..", ""} for part in p.parts if part != "."):
        raise ValueError("Недопустимый путь")
    candidate = (base / relative).resolve()
    if candidate != base.resolve() and base.resolve() not in candidate.parents:
        raise ValueError("Путь выходит за пределы папки сервера")
    # Do not follow symlinks outside of the server folder.
    current = base.resolve()
    for part in p.parts:
        if part in {"", "."}:
            continue
        current = current / part
        if current.is_symlink():
            raise ValueError("Символические ссылки запрещены")
    return candidate


def configured_server_port(server_row) -> int:
    """Read Paper's configured TCP port without changing server.properties."""
    port = 25565
    try:
        props = server_dir(server_row) / "server.properties"
        if props.is_file():
            for line in props.read_text(encoding="utf-8", errors="replace").splitlines():
                stripped = line.strip()
                if stripped.startswith("server-port="):
                    try:
                        candidate = int(stripped.split("=", 1)[1].strip())
                        if 1 <= candidate <= 65535:
                            port = candidate
                    except ValueError:
                        pass
                    break
    except (OSError, ValueError, TypeError):
        pass
    return port


def server_port_is_open(server_row, timeout: float = 0.35) -> bool:
    """Detect an already-listening local Paper port; never kill an unknown process."""
    port = configured_server_port(server_row)
    try:
        with socket.create_connection(("127.0.0.1", port), timeout=timeout):
            return True
    except OSError:
        return False


class ServerProcess:
    def __init__(self):
        self.process: subprocess.Popen | None = None
        self.logs = deque(maxlen=10000)
        self.lock = threading.RLock()
        self.started_at: float | None = None
        self.cpu: float = 0.0
        self.state: str = "stopped"
        self.last_error: str = ""
        self.run_log_lines: list[str] = []
        self.run_started_at: datetime | None = None
        self.run_archive_saved: bool = False
        self.console_archive_dir: Path | None = None
        self.server_label: str = "TerraMine"

    def _append_log(self, line: str, logfile: Path | None = None):
        line = line.rstrip("\r\n")
        if not line:
            return
        timestamp = datetime.now().strftime("%H:%M:%S")
        with self.lock:
            self.logs.append({"time": timestamp, "line": line})
            if self.process is not None and not self.run_archive_saved:
                self.run_log_lines.append(line)
        if logfile:
            try:
                logfile.parent.mkdir(parents=True, exist_ok=True)
                with logfile.open("a", encoding="utf-8", errors="replace") as f:
                    f.write(f"[{timestamp}] {line}\n")
            except OSError:
                pass

    def _archive_run(self):
        """Write a plain UTF-8 console transcript after every process shutdown."""
        with self.lock:
            if self.run_archive_saved or not self.run_log_lines:
                return
            self.run_archive_saved = True
            lines = list(self.run_log_lines)
            started = self.run_started_at or datetime.now().astimezone()
            archive_dir = self.console_archive_dir or (APP_DIR / "Consol logs")
            label = re.sub(r"[^A-Za-z0-9._-]+", "_", self.server_label).strip("._-") or "TerraMine"
            stamp = started.strftime("%Y%m%d-%H%M%S")
        try:
            archive_dir.mkdir(parents=True, exist_ok=True)
            target = archive_dir / f"{label}_{stamp}.txt"
            # Keep raw console lines readable: no hashes, encoding, or binary wrapping.
            target.write_text("\n".join(lines) + "\n", encoding="utf-8", errors="replace")
            with self.lock:
                self.logs.append({"time": datetime.now().strftime("%H:%M:%S"), "line": f"[D.Mine] Консоль сохранена: {target}"})
        except OSError as exc:
            self._append_log(f"[D.Mine] Не удалось сохранить архив консоли: {exc}")

    def _reader(self, proc: subprocess.Popen, logfile: Path):
        try:
            assert proc.stdout is not None
            for line in iter(proc.stdout.readline, ""):
                self._append_log(line, logfile)
                if "Done (" in line or "For help, type" in line:
                    with self.lock:
                        if self.process is proc and proc.poll() is None and self.state == "starting":
                            self.state = "running"
        except Exception as exc:
            self._append_log(f"[D.Mine] Ошибка чтения консоли: {exc}")
        finally:
            with self.lock:
                if self.process is proc:
                    code = proc.poll()
                    self.state = "stopped" if code == 0 else "error"
                    self.started_at = None
                    if code not in (0, None):
                        self.last_error = f"Процесс завершился с кодом {code}"
            self._append_log(f"[D.Mine] Завершение процесса Java (код {proc.poll()}).")
            self._archive_run()

    def running(self) -> bool:
        with self.lock:
            return self.process is not None and self.process.poll() is None

    def start(self, row) -> tuple[bool, str]:
        with self.lock:
            if self.running():
                return False, "Сервер уже запущен под управлением D.Mine."
            if server_port_is_open(row):
                port = configured_server_port(row)
                return False, f"Порт {port} уже занят. Вероятно, Paper запущен вне этой копии D.Mine. Второй сервер не запускаю."
            folder = server_dir(row)
            # Restore recent console history from disk so the panel does not start blank.
            if not self.logs:
                for history_file in (folder / "logs" / "latest.log", folder / "logs" / "dmine-console.log"):
                    try:
                        if history_file.is_file():
                            lines = history_file.read_text(encoding="utf-8", errors="replace").splitlines()[-4000:]
                            for old_line in lines:
                                self.logs.append({"time": "история", "line": old_line})
                    except OSError:
                        pass
            jar = row["jar_name"]
            if not jar.lower().endswith(".jar") or Path(jar).name != jar:
                return False, "Укажи корректное имя JAR-файла в настройках сервера."
            jar_path = folder / jar
            if jar_path.is_symlink():
                return False, "Файл ядра не должен быть символической ссылкой. Загрузи обычный JAR-файл в папку сервера."
            if not jar_path.is_file():
                return False, f"Не найден {jar}. Сначала загрузи файл ядра сервера в разделе «Серверы»."
            eula = folder / "eula.txt"
            if eula.exists() and not re.search(r"(?m)^\s*eula\s*=\s*true\s*$", eula.read_text(encoding="utf-8", errors="ignore")):
                return False, "В eula.txt пока нет eula=true. Ознакомься с лицензией Minecraft и только после собственного решения измени значение вручную. Если файл ещё не создан, первый запуск ядра создаст его автоматически."
            java = row["java_path"].strip() or "java"
            if Path(java).is_absolute() and not Path(java).is_file():
                return False, "Не найден java.exe по указанному пути. Проверь путь в настройках сервера."
            min_ram, max_ram = int(row["min_ram"]), int(row["max_ram"])
            if min_ram < 1 or max_ram < min_ram or max_ram > 24:
                return False, "Проверь лимиты RAM: минимум от 1 ГБ, максимум не меньше минимума и не больше 24 ГБ."
            cmd = [java, f"-Xms{min_ram}G", f"-Xmx{max_ram}G", "-jar", jar, "nogui"]
            flags = subprocess.CREATE_NO_WINDOW if os.name == "nt" else 0
            try:
                proc = subprocess.Popen(
                    cmd, cwd=str(folder), stdin=subprocess.PIPE, stdout=subprocess.PIPE,
                    stderr=subprocess.STDOUT, text=True, encoding="utf-8", errors="replace",
                    bufsize=1, creationflags=flags,
                )
            except FileNotFoundError:
                return False, "Java не найдена. Укажи путь к java.exe в настройках сервера."
            except OSError as exc:
                return False, f"Не удалось запустить сервер: {exc}"
            self.process = proc
            self.started_at = time.time()
            self.run_started_at = datetime.now().astimezone()
            self.run_log_lines = []
            self.run_archive_saved = False
            self.console_archive_dir = Path(settings_all().get("console_log_dir", str(DEFAULT_CONSOLE_LOG_DIR))).expanduser()
            self.server_label = str(row["name"])
            self.state = "starting"
            self.last_error = ""
            self._append_log("[D.Mine] Запускаем Minecraft-сервер…")
            logfile = folder / "logs" / "dmine-console.log"
            threading.Thread(target=self._reader, args=(proc, logfile), daemon=True).start()
            return True, "Команда запуска отправлена. Подожди, пока сервер завершит загрузку."

    def stop(self) -> tuple[bool, str]:
        with self.lock:
            proc = self.process
            if not proc or proc.poll() is not None:
                row = get_server(getattr(self, "server_id", None)) if getattr(self, "server_id", None) else None
                if row and server_port_is_open(row):
                    port = configured_server_port(row)
                    return False, f"Порт {port} занят: сервер работает вне D.Mine. Эта панель не может безопасно отправить stop чужому процессу. Останови его из исходного окна сервера."
                self.state = "stopped"
                return False, "Сервер уже остановлен."
            if self.state == "stopping":
                return True, "Сервер уже останавливается…"
            self.state = "stopping"
            self._append_log("[D.Mine] Останавливаем сервер…")
            try:
                if proc.stdin:
                    proc.stdin.write("stop\n")
                    proc.stdin.flush()
            except (BrokenPipeError, OSError):
                pass

        def finish_stop():
            try:
                proc.wait(timeout=45)
            except subprocess.TimeoutExpired:
                self._append_log("[D.Mine] Сервер долго не завершался. Отправляем мягкое завершение процесса…")
                proc.terminate()
                try:
                    proc.wait(timeout=10)
                except subprocess.TimeoutExpired:
                    self._append_log("[D.Mine] Процесс не ответил. Принудительно завершаем его.")
                    proc.kill()
                    proc.wait(timeout=5)
            finally:
                with self.lock:
                    if self.process is proc:
                        if self.process is proc and proc.poll() is not None:
                            self.state = "stopped" if proc.returncode == 0 else "error"
                            self.started_at = None
        threading.Thread(target=finish_stop, daemon=True).start()
        return True, "Сервер останавливается. Панель сообщит, когда процесс завершится."

    def send(self, command: str) -> tuple[bool, str]:
        command = command.strip()
        if not command or len(command) > 500 or "\n" in command or "\r" in command:
            return False, "Команда пустая или слишком длинная."
        with self.lock:
            if not self.running() or not self.process or not self.process.stdin:
                row = get_server(getattr(self, "server_id", None)) if getattr(self, "server_id", None) else None
                if row and server_port_is_open(row):
                    return False, "Paper запущен вне D.Mine. Консоль этой панели не подключена к внешнему процессу; настрой RCON или запусти Paper через D.Mine."
                return False, "Сервер сейчас не запущен."
            try:
                self.process.stdin.write(command + "\n")
                self.process.stdin.flush()
                return True, "Команда отправлена в консоль."
            except (BrokenPipeError, OSError):
                return False, "Не удалось отправить команду: процесс уже завершает работу."

    def get_logs(self, limit: int = 250):
        with self.lock:
            return list(self.logs)[-limit:]

    def status(self):
        with self.lock:
            proc = self.process
            owned_alive = bool(proc and proc.poll() is None)
            if not owned_alive and self.state not in {"stopped", "error"}:
                self.state = "stopped"
                self.started_at = None
            pid = proc.pid if owned_alive else None
            uptime = int(time.time() - self.started_at) if owned_alive and self.started_at else 0
            owned_state = self.state

        row = get_server(getattr(self, "server_id", None)) if getattr(self, "server_id", None) else None
        external = bool(row and not owned_alive and server_port_is_open(row))
        if external:
            current_state = "external"
            running = True  # UI must not offer a second start for an already-listening Paper port.
            alive = True
        else:
            current_state = owned_state
            running = owned_alive and current_state == "running"
            alive = owned_alive

        memory_mb = 0
        cpu_percent = 0.0
        if pid:
            try:
                p = psutil.Process(pid)
                memory_mb = round(p.memory_info().rss / 1024 / 1024)
                cpu_percent = round(p.cpu_percent(interval=0.05), 1)
            except (psutil.Error, OSError):
                pass

        online, maximum, player_names, pack_status = 0, None, [], {}
        try:
            if row and (owned_alive or external):
                online_file = server_dir(row) / "plugins" / "TerraMineCore" / "online.json"
                if online_file.is_file():
                    data = json.loads(online_file.read_text(encoding="utf-8"))
                    player_names = [str(n) for n in data.get("players", []) if re.fullmatch(r"[A-Za-z0-9_]{3,16}", str(n))]
                    online = len(player_names)
                    maximum = int(data.get("max", 20))
                    pack_status = {str(k): str(v) for k, v in data.get("packStatus", {}).items() if re.fullmatch(r"[A-Za-z0-9_]{3,16}", str(k))}
        except (OSError, ValueError, TypeError, json.JSONDecodeError):
            player_names, pack_status = [], {}

        if current_state in {"running", "external"} and maximum is None:
            for item in reversed(self.get_logs(400)):
                match = re.search(r"There are\s+(\d+)\s+of a max of\s+(\d+)\s+players online", item["line"], re.I)
                if match:
                    online, maximum = int(match.group(1)), int(match.group(2))
                    break

        labels = {
            "starting": "Запускаем…", "running": "Работает",
            "stopping": "Останавливаем…", "stopped": "Остановлен",
            "error": "Ошибка запуска",
            "external": f"Порт {configured_server_port(row)} занят — Paper запущен вне D.Mine" if row else "Запущен вне D.Mine",
        }
        return {
            "running": running, "alive": alive, "managed": owned_alive,
            "external": external, "state": current_state,
            "state_label": labels.get(current_state, current_state),
            "last_error": self.last_error, "pid": pid, "uptime": uptime,
            "memory_mb": memory_mb, "cpu_percent": cpu_percent,
            "players": online, "max_players": maximum,
            "player_names": player_names, "player_pack_status": pack_status,
        }


PROCESS: dict[str, ServerProcess] = {}
PROCESS_LOCK = threading.Lock()
PACK_TUNNELS: dict[str, dict[str, Any]] = {}
PACK_TUNNEL_LOCK = threading.Lock()


def manager(server_id: str) -> ServerProcess:
    with PROCESS_LOCK:
        item = PROCESS.setdefault(server_id, ServerProcess())
        item.server_id = server_id
        return item


def pack_public_url(row) -> str:
    """Return a saved HTTPS tunnel URL or build a direct public-IP download URL."""
    if not row or not row["pack_file"] or not row["pack_token"]:
        return ""
    saved_url = str(row["pack_url"] or "").strip()
    if saved_url.startswith(("https://", "http://")):
        return saved_url
    raw_host = str(row["public_address"] or "").strip()
    if not raw_host:
        return ""
    parsed = urlsplit(raw_host if "://" in raw_host else "//" + raw_host)
    host = parsed.hostname or raw_host.split(":", 1)[0]
    if not host:
        return ""
    return f"http://{host}:8001/resource-pack/{row['id']}/{row['pack_token']}.zip"


def update_plugin_pack_config(folder: Path, url: str, sha1: str, prompt: str, required: bool, site_url: str = "") -> None:
    plugin_cfg = folder / "plugins" / "TerraMineCore" / "config.yml"
    plugin_cfg.parent.mkdir(parents=True, exist_ok=True)
    old = plugin_cfg.read_text(encoding="utf-8", errors="replace") if plugin_cfg.exists() else "language: ru\n"
    # The section is deliberately written as simple YAML; JSON string quoting is valid YAML quoting.
    section = (
        "resource-pack:\n"
        "  enabled: true\n"
        f"  url: {json.dumps(url, ensure_ascii=False)}\n"
        f"  sha1: {json.dumps(sha1.lower())}\n"
        f"  required: {'true' if required else 'false'}\n"
        f"  prompt: {json.dumps(prompt, ensure_ascii=False)}\n"
        f"  site-url: {json.dumps(site_url, ensure_ascii=False)}\n"
    )
    pattern = re.compile(r"(?ms)^resource-pack:\s*\n(?:^[ \t].*(?:\n|$))*")
    if pattern.search(old):
        old = pattern.sub(section, old)
    else:
        old = old.rstrip() + "\n\n" + section
    plugin_cfg.write_text(old, encoding="utf-8")


class ResourcePackHandler(BaseHTTPRequestHandler):
    server_version = "D.Mine-PackHost/1.0"

    def log_message(self, fmt, *args):
        # Avoid noisy request logs; failures are exposed in the D.Mine status panel.
        return

    def do_HEAD(self):
        site_match = re.fullmatch(r"/site/([a-fA-F0-9-]{36})/([A-Za-z0-9_-]{20,80})", urlsplit(self.path).path)
        if site_match:
            self._serve_pack_site(*site_match.groups(), head_only=True)
            return
        if self.path == "/health":
            body = b"D.Mine resource-pack host OK\n"
            self.send_response(200)
            self.send_header("Content-Type", "text/plain; charset=utf-8")
            self.send_header("Content-Length", str(len(body)))
            self.end_headers()
            return
        self._serve_pack(head_only=True)

    def do_GET(self):
        if self.path == "/health":
            body = b"D.Mine resource-pack host OK\n"
            self.send_response(200)
            self.send_header("Content-Type", "text/plain; charset=utf-8")
            self.send_header("Content-Length", str(len(body)))
            self.end_headers()
            self.wfile.write(body)
            return
        site_match = re.fullmatch(r"/site/([a-fA-F0-9-]{36})/([A-Za-z0-9_-]{20,80})", urlsplit(self.path).path)
        if site_match:
            self._serve_pack_site(*site_match.groups(), head_only=False)
            return
        self._serve_pack(head_only=False)

    def _serve_pack_site(self, server_id: str, token: str, head_only: bool = False):
        row = get_server(server_id)
        if not row or not row["pack_file"] or not row["pack_token"] or not secrets.compare_digest(str(row["pack_token"]), token):
            self.send_error(404, "Resource pack page not found")
            return
        try:
            path = safe_child(server_dir(row), str(row["pack_file"]))
        except (ValueError, OSError):
            self.send_error(404, "Resource pack page not found")
            return
        if not path.is_file() or path.suffix.lower() != ".zip":
            self.send_error(404, "Resource pack not found")
            return

        download_url = f"/resource-pack/{server_id}/{token}.zip"
        server_name = html.escape(str(row["name"] or "TerraMine"))
        size_mb = path.stat().st_size / (1024 * 1024)
        sha1 = html.escape(str(row["pack_sha1"] or ""))
        page = f"""<!doctype html>
<html lang="ru">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<meta name="theme-color" content="#11100d">
<title>TerraMine — ресурс-пак</title>
<style>
:root{{color-scheme:dark;--gold:#d8b15a;--gold2:#f2d48a;--ink:#11100d;--panel:#1b1914;--muted:#a9a18f;}}
*{{box-sizing:border-box}}
body{{margin:0;min-height:100vh;display:grid;place-items:center;padding:24px;background:radial-gradient(ellipse at 50% 10%,#55401f 0,#211b12 34%,#0d0d0c 78%);font-family:Georgia,'Times New Roman',serif;color:#f5eddb}}
.card{{width:min(720px,100%);padding:clamp(28px,6vw,58px);border:1px solid #8a6a32;border-radius:22px;background:linear-gradient(145deg,rgba(37,32,23,.98),rgba(17,16,13,.98));box-shadow:0 24px 90px #000b;text-align:center;position:relative;overflow:hidden}}
.card:before{{content:"";position:absolute;inset:10px;border:1px solid #574323;border-radius:15px;pointer-events:none}}
.mark{{width:76px;height:76px;margin:0 auto 18px;border:2px solid var(--gold);border-radius:50%;display:grid;place-items:center;color:var(--gold2);font-weight:bold;font-size:26px;letter-spacing:-2px;box-shadow:0 0 34px #d8b15a33,inset 0 0 18px #d8b15a22}}
.eyebrow{{font:600 11px/1.5 Arial,sans-serif;letter-spacing:.28em;text-transform:uppercase;color:var(--gold)}}
h1{{margin:12px 0 10px;font-size:clamp(34px,7vw,54px);font-weight:600;letter-spacing:.03em}}
p{{color:var(--muted);font:15px/1.7 Arial,sans-serif;margin:12px auto;max-width:520px}}
.btn{{display:inline-flex;align-items:center;justify-content:center;margin:26px 0 12px;padding:17px 30px;border-radius:9px;background:linear-gradient(180deg,#f1d58f,#bd8d36);color:#1a1409;text-decoration:none;font:700 14px Arial,sans-serif;letter-spacing:.08em;text-transform:uppercase;box-shadow:0 7px 24px #d8b15a33;border:1px solid #fae7ad}}
.btn:hover{{filter:brightness(1.08);transform:translateY(-1px)}}
.meta{{margin-top:22px;padding-top:18px;border-top:1px solid #5b492b;display:flex;gap:12px;justify-content:center;flex-wrap:wrap;font:12px Arial,sans-serif;color:#c5b99f}}
.meta span{{padding:7px 11px;border:1px solid #51432b;border-radius:999px;background:#ffffff08}}
.note{{font-size:12px;color:#8f8779;margin-top:24px}}
</style>
</head>
<body>
<main class="card">
<div class="mark">TM</div>
<div class="eyebrow">Добро пожаловать в мир</div>
<h1>TerraMine</h1>
<p>Фирменный ресурс-пак сервера {server_name}. Он оформляет меню, предметы и визуальный стиль TerraMine.</p>
<a class="btn" href="{download_url}" download>Скачать ресурс-пак</a>
<div class="meta"><span>Minecraft Java 1.20.1</span><span>{size_mb:.1f} MB</span><span>ZIP проверен</span></div>
<p class="note">На сервере ресурс-пак также может автоматически предложиться клиенту при подключении. SHA-1: {sha1}</p>
</main>
</body>
</html>"""
        body = page.encode("utf-8")
        self.send_response(200)
        self.send_header("Content-Type", "text/html; charset=utf-8")
        self.send_header("Content-Length", str(len(body)))
        self.send_header("Cache-Control", "no-store")
        self.send_header("X-Content-Type-Options", "nosniff")
        self.send_header("Content-Security-Policy", "default-src 'none'; style-src 'unsafe-inline';")
        self.end_headers()
        if head_only:
            return
        try:
            self.wfile.write(body)
        except (BrokenPipeError, ConnectionResetError):
            pass

    def _serve_pack(self, head_only=False):
        match = re.fullmatch(r"/resource-pack/([a-fA-F0-9-]{36})/([A-Za-z0-9_-]{20,80})\.zip", urlsplit(self.path).path)
        if not match:
            self.send_error(404, "Resource pack not found")
            return
        server_id, token = match.groups()
        row = get_server(server_id)
        if not row or not row["pack_file"] or not row["pack_token"] or not secrets.compare_digest(str(row["pack_token"]), token):
            self.send_error(404, "Resource pack not found")
            return
        try:
            path = safe_child(server_dir(row), str(row["pack_file"]))
        except (ValueError, OSError):
            self.send_error(404, "Resource pack not found")
            return
        if not path.is_file() or path.suffix.lower() != ".zip":
            self.send_error(404, "Resource pack not found")
            return
        size = path.stat().st_size
        self.send_response(200)
        self.send_header("Content-Type", "application/zip")
        self.send_header("Content-Length", str(size))
        self.send_header("Content-Disposition", 'attachment; filename="TerraMine-ResourcePack.zip"')
        self.send_header("Cache-Control", "no-store")
        self.send_header("X-Content-Type-Options", "nosniff")
        self.end_headers()
        if head_only:
            return
        try:
            with path.open("rb") as stream:
                shutil.copyfileobj(stream, self.wfile, length=1024 * 1024)
        except (BrokenPipeError, ConnectionResetError):
            pass


def start_resource_pack_host() -> None:
    """Start the private resource-pack origin and fail startup if binding fails."""
    global PACK_RESOURCE_HOST

    existing = globals().get("PACK_RESOURCE_HOST")
    if existing is not None:
        return

    bind_host = os.environ.get("DMINE_PACK_BIND", "127.0.0.1").strip() or "127.0.0.1"
    if bind_host not in {"127.0.0.1", "0.0.0.0"}:
        raise ValueError("DMINE_PACK_BIND must be 127.0.0.1 or 0.0.0.0")

    # Bind synchronously: if port 8001 is unavailable, do not pretend
    # that the resource-pack origin has started successfully.
    host = ThreadingHTTPServer((bind_host, 8001), ResourcePackHandler)
    host.daemon_threads = True
    PACK_RESOURCE_HOST = host

    def run_host():
        try:
            host.serve_forever(poll_interval=0.5)
        except Exception as exc:
            print(f"ERROR: resource-pack host stopped: {exc}")

    thread = threading.Thread(
        target=run_host,
        daemon=True,
        name="dmine-resource-pack-host",
    )
    thread.start()

    print(
        f"D.Mine resource-pack origin started: "
        f"http://{bind_host}:8001"
    )


def find_cloudflared() -> str:
    """Find cloudflared installed by winget or copied into D.Mine/tools."""
    found = shutil.which("cloudflared")
    if found:
        return found
    candidates = [APP_DIR / "tools" / "cloudflared.exe"]
    if os.name == "nt":
        local = os.environ.get("LOCALAPPDATA", "")
        program_files = os.environ.get("ProgramFiles", r"C:\Program Files")
        candidates.extend([
            Path(local) / "Microsoft" / "WinGet" / "Links" / "cloudflared.exe" if local else APP_DIR / "_none",
            Path(program_files) / "Cloudflare" / "cloudflared.exe",
            Path(program_files) / "cloudflared.exe",
            Path(os.environ.get("ProgramFiles(x86)", r"C:\Program Files (x86)")) / "cloudflared" / "cloudflared.exe",
            Path(r"C:\Program Files (x86)\cloudflared\cloudflared.exe"),
        ])
    for candidate in candidates:
        try:
            if candidate.is_file():
                return str(candidate)
        except OSError:
            pass
    return ""


def start_pack_tunnel(server_id: str) -> tuple[bool, str, str]:
    """Start or reuse a temporary HTTPS Quick Tunnel to the resource-pack site and ZIP endpoint."""
    row = get_server(server_id)
    if not row or not row["pack_file"] or not row["pack_token"]:
        return False, "Сначала загрузи ZIP ресурспака и дождись проверки.", ""
    pack_path = safe_child(server_dir(row), str(row["pack_file"]))
    if not pack_path.is_file():
        return False, "ZIP ресурспака не найден. Загрузи его повторно.", ""

    created = False
    existing_url = ""
    with PACK_TUNNEL_LOCK:
        existing = PACK_TUNNELS.get(server_id)
        if existing and existing.get("process") and existing["process"].poll() is None:
            existing_url = str(existing.get("url") or "")
    if existing_url:
        existing_ok, _ = _head_check(existing_url, "application/zip", attempts=2)
        if existing_ok:
            return True, "HTTPS-ссылка уже проверена и работает.", existing_url
        # A stale-but-running Quick Tunnel must not keep the profile stuck on an expired URL.
        stop_pack_tunnel(server_id)

    with PACK_TUNNEL_LOCK:
        state = PACK_TUNNELS.get(server_id)
        if state and state.get("process") and state["process"].poll() is None:
            # A process without a URL is still starting; wait for its current startup event below.
            created = False
        else:
            binary = find_cloudflared()
            if not binary:
                return False, "Не найден cloudflared. Запусти INSTALL-CLOUDFLARED.bat в папке D.Mine, затем нажми кнопку ещё раз.", ""
            flags = getattr(subprocess, "CREATE_NO_WINDOW", 0) if os.name == "nt" else 0
            try:
                proc = subprocess.Popen(
                    [binary, "tunnel", "--url", "http://127.0.0.1:8001", "--no-autoupdate"],
                    cwd=str(APP_DIR), stdin=subprocess.DEVNULL, stdout=subprocess.PIPE,
                    stderr=subprocess.STDOUT, text=True, encoding="utf-8", errors="replace",
                    bufsize=1, creationflags=flags,
                )
            except OSError as exc:
                return False, f"Не удалось запустить cloudflared: {exc}", ""
            state = {"process": proc, "url": "", "error": "", "ready": threading.Event()}
            PACK_TUNNELS[server_id] = state
            created = True

    if created:
        def read_tunnel_output():
            try:
                stream = state["process"].stdout
                if stream is None:
                    state["error"] = "Cloudflared не вернул журнал запуска."
                    state["ready"].set()
                    return
                for line in stream:
                    match = re.search(r"https://[a-z0-9-]+\.trycloudflare\.com", line, re.I)
                    if match and not state.get("url"):
                        base = match.group(0).rstrip("/")
                        current = get_server(server_id)
                        if not current:
                            state["error"] = "Серверная запись больше не существует."
                            state["ready"].set()
                            return
                        url = f"{base}/resource-pack/{server_id}/{current['pack_token']}.zip"
                        state["url"] = url
                        with db() as con:
                            con.execute("UPDATE servers SET pack_url=? WHERE id=?", (url, server_id))
                        state["ready"].set()
                    if state["process"].poll() is not None:
                        break
                if not state.get("url") and not state.get("error"):
                    state["error"] = "Cloudflared завершился до создания HTTPS-ссылки. Проверь подключение к Интернету."
            except Exception as exc:
                state["error"] = str(exc)[:240]
            finally:
                state["ready"].set()
        threading.Thread(target=read_tunnel_output, daemon=True, name=f"pack-tunnel-{server_id[:8]}").start()

    state["ready"].wait(timeout=25)
    if state.get("url") and state["process"].poll() is None:
        return True, "Временная HTTPS-ссылка создана. Не закрывай D.Mine, пока сервер должен раздавать ресурспак.", state["url"]
    if state["process"].poll() is not None:
        return False, state.get("error") or "Cloudflared завершился с ошибкой.", ""
    return False, "Туннель запускается дольше обычного. Нажми «Проверить загрузку» через несколько секунд.", ""


def stop_pack_tunnel(server_id: str) -> None:
    with PACK_TUNNEL_LOCK:
        state = PACK_TUNNELS.pop(server_id, None)
    if not state:
        return
    proc = state.get("process")
    if proc and proc.poll() is None:
        try:
            proc.terminate()
            proc.wait(timeout=4)
        except Exception:
            try: proc.kill()
            except Exception: pass


def stop_all_pack_tunnels() -> None:
    with PACK_TUNNEL_LOCK:
        ids = list(PACK_TUNNELS)
    for server_id in ids:
        stop_pack_tunnel(server_id)


def server_payload(row):
    folder = server_dir(row)
    jar_exists = (folder / row["jar_name"]).is_file()
    eula_path = folder / "eula.txt"
    eula_ok = eula_path.exists() and bool(re.search(r"(?m)^\s*eula\s*=\s*true\s*$", eula_path.read_text(encoding="utf-8", errors="ignore")))
    return {"id": row["id"], "name": row["name"], "software": row["software"],
            "version": row["version"], "rel_dir": row["rel_dir"], "jar_name": row["jar_name"],
            "java_path": row["java_path"], "min_ram": row["min_ram"], "max_ram": row["max_ram"],
            "public_address": row["public_address"], "pack_url": row["pack_url"],
            "pack_prompt": row["pack_prompt"], "pack_required": bool(row["pack_required"]),
            "pack_sha1": row["pack_sha1"], "pack_uploaded": bool(row["pack_file"] and (folder / row["pack_file"]).is_file()),
            "pack_download_url": (row["pack_url"] or pack_public_url(row)), "pack_host_port": 8001, "pack_token": row["pack_token"],
            "jar_exists": jar_exists, "eula_ok": eula_ok, "folder": str(folder)}


def fernet() -> Fernet:
    if not KEY_PATH.exists():
        KEY_PATH.write_bytes(Fernet.generate_key())
    return Fernet(KEY_PATH.read_bytes())


def decrypt_secret(value: str) -> str:
    if not value:
        return ""
    try:
        return fernet().decrypt(value.encode("ascii")).decode("utf-8")
    except (InvalidToken, ValueError):
        return ""


def send_backup_email(backup_path: Path, server_name: str) -> tuple[bool, str]:
    cfg = settings_all()
    if cfg.get("backup_email_enabled") != "1":
        return True, ""
    recipient = cfg.get("notify_email", "").strip()
    username = cfg.get("smtp_user", "").strip()
    password = decrypt_secret(cfg.get("smtp_password_enc", ""))
    host = cfg.get("smtp_host", "smtp.gmail.com").strip()
    port = int(cfg.get("smtp_port", "465"))
    if not all([recipient, username, password, host]):
        return False, "Почта не отправлена: заполни адрес получателя, SMTP-логин и пароль приложения."
    msg = EmailMessage()
    msg["Subject"] = f"D.Mine — резервная копия: {server_name}"
    msg["From"] = username
    msg["To"] = recipient
    size = backup_path.stat().st_size
    if size <= 20 * 1024 * 1024:
        msg.set_content(f"Резервная копия сервера «{server_name}» создана {now_text()}. Архив прикреплён к письму.")
        msg.add_attachment(backup_path.read_bytes(), maintype="application", subtype="zip",
                           filename=backup_path.name)
    else:
        msg.set_content(f"Резервная копия сервера «{server_name}» создана {now_text()}, но архив слишком большой для вложения. Он сохранён локально: {backup_path}")
    try:
        with smtplib.SMTP_SSL(host, port, timeout=25) as smtp:
            smtp.login(username, password)
            smtp.send_message(msg)
        return True, "Письмо отправлено."
    except Exception as exc:
        return False, f"Ошибка отправки почты: {exc}"


def create_backup(row, automatic: bool = False, protect_backup_id: str | None = None) -> dict:
    folder = server_dir(row)
    # Ask a running Minecraft process to flush world data before archiving it.
    proc_manager = manager(row["id"])
    if proc_manager.running():
        proc_manager.send("save-all flush")
        time.sleep(2)
    BACKUPS_ROOT.mkdir(parents=True, exist_ok=True)
    stamp = datetime.now().strftime("%Y%m%d-%H%M%S") + "-" + uuid4().hex[:4]
    filename = f"dmine_{secure_filename(row['name']) or 'server'}_{stamp}.zip"
    target = BACKUPS_ROOT / filename
    skip_dir_names = {
        ".git", "cache", ".cache", "crash-reports", ".venv", "venv",
        "node_modules", "__pycache__", "temp", "tmp"
    }
    skipped_files = 0
    skipped_dirs = 0
    backups_root_resolved = BACKUPS_ROOT.resolve()
    target_resolved = target.resolve()

    def walk_error(exc):
        nonlocal skipped_dirs
        skipped_dirs += 1
        app.logger.warning("Backup skipped unreadable directory: %s", exc)

    with zipfile.ZipFile(target, "w", compression=zipfile.ZIP_DEFLATED,
                         compresslevel=5, allowZip64=True) as archive:
        for current, dirs, filenames in os.walk(folder, topdown=True, onerror=walk_error, followlinks=False):
            current_path = Path(current)
            kept_dirs = []
            for dirname in dirs:
                if dirname.lower() in skip_dir_names:
                    skipped_dirs += 1
                    continue
                candidate = current_path / dirname
                try:
                    resolved_dir = candidate.resolve()
                    if resolved_dir == backups_root_resolved or backups_root_resolved in resolved_dir.parents:
                        skipped_dirs += 1
                        continue
                except OSError:
                    skipped_dirs += 1
                    continue
                kept_dirs.append(dirname)
            dirs[:] = kept_dirs

            for filename_part in filenames:
                path = current_path / filename_part
                try:
                    if path.is_symlink():
                        continue
                    resolved = path.resolve()
                    # Never archive the backup folder or the ZIP currently being written.
                    if resolved == target_resolved or resolved == backups_root_resolved or backups_root_resolved in resolved.parents:
                        continue
                    rel = path.relative_to(folder)
                    if any(part.lower() in skip_dir_names for part in rel.parts):
                        continue
                    if not path.is_file():
                        continue
                    archive.write(path, rel.as_posix())
                except (PermissionError, OSError) as exc:
                    skipped_files += 1
                    app.logger.warning("Backup skipped unreadable file %s: %s", path, exc)
                    continue

    size = target.stat().st_size
    backup_id = str(uuid4())
    with db() as con:
        con.execute("INSERT INTO backups(id,server_id,filename,size,created_at,auto) VALUES(?,?,?,?,?,?)",
                    (backup_id, row["id"], filename, size, now_text(), int(automatic)))
        if automatic:
            con.execute("INSERT INTO scheduler_state(server_id,last_backup) VALUES(?,?) ON CONFLICT(server_id) DO UPDATE SET last_backup=excluded.last_backup",
                        (row["id"], time.time()))
    cleanup_backups(protect_ids={backup_id, protect_backup_id} - {None})
    mail_ok, mail_msg = send_backup_email(target, row["name"])
    return {"id": backup_id, "filename": filename, "size": size, "mail_ok": mail_ok,
            "mail_message": mail_msg, "skipped_files": skipped_files, "skipped_dirs": skipped_dirs}


def cleanup_backups(protect_ids: set[str] | None = None):
    cfg = settings_all()
    protected = protect_ids or set()
    keep = max(1, min(100, int(cfg.get("max_backups", "10"))))
    with db() as con:
        server_ids = [r[0] for r in con.execute("SELECT DISTINCT server_id FROM backups")]
        for server_id in server_ids:
            rows = con.execute("SELECT id,filename FROM backups WHERE server_id=? ORDER BY created_at DESC", (server_id,)).fetchall()
            kept = 0
            for row in rows:
                if row["id"] in protected or kept < keep:
                    kept += 1
                    continue
                path = BACKUPS_ROOT / row["filename"]
                try:
                    if path.parent.resolve() == BACKUPS_ROOT.resolve() and path.is_file():
                        path.unlink()
                except OSError:
                    pass
                con.execute("DELETE FROM backups WHERE id=?", (row["id"],))


def scheduler_loop():
    while True:
        try:
            cfg = settings_all()
            interval = max(1, min(720, int(cfg.get("backup_interval_hours", "24")))) * 3600
            with db() as con:
                rows = con.execute("SELECT * FROM servers").fetchall()
            for row in rows:
                with db() as con:
                    state = con.execute("SELECT last_backup FROM scheduler_state WHERE server_id=?", (row["id"],)).fetchone()
                last = float(state["last_backup"]) if state else 0
                if time.time() - last >= interval and server_dir(row).exists():
                    try:
                        create_backup(row, automatic=True)
                    except Exception as exc:
                        print(f"[D.Mine scheduler] Backup failed: {exc}", file=sys.stderr)
        except Exception as exc:
            print(f"[D.Mine scheduler] {exc}", file=sys.stderr)
        time.sleep(60)


@app.context_processor
def inject_globals():
    return {"csrf": csrf_token(), "current_email": session.get("email", "")}


@app.route("/")
def home():
    if user_count() == 0:
        return redirect(url_for("register"))
    if not session.get("user_id"):
        return redirect(url_for("login"))
    cfg = settings_all()
    return render_template("app.html", settings=cfg)


@app.route("/register", methods=["GET", "POST"])
def register():
    if user_count() > 0:
        return redirect(url_for("login"))
    if request.method == "POST":
        email = request.form.get("email", "").strip().lower()
        password = request.form.get("password", "")
        confirm = request.form.get("confirm", "")
        if not re.fullmatch(r"[^\s@]+@[^\s@]+\.[^\s@]+", email):
            flash("Укажи корректный адрес электронной почты.", "error")
        elif len(password) < 10:
            flash("Пароль должен содержать не менее 10 символов.", "error")
        elif password != confirm:
            flash("Пароли не совпадают.", "error")
        else:
            try:
                with db() as con:
                    con.execute("INSERT INTO users(email,password_hash,created_at) VALUES(?,?,?)",
                                (email, generate_password_hash(password), now_text()))
                session.clear()
                session["user_id"] = 1
                session["email"] = email
                session["csrf_token"] = secrets.token_urlsafe(32)
                session.permanent = True
                return redirect(url_for("home"))
            except sqlite3.IntegrityError:
                flash("Этот адрес уже зарегистрирован.", "error")
    return render_template("auth.html", mode="register")


@app.route("/login", methods=["GET", "POST"])
def login():
    if user_count() == 0:
        return redirect(url_for("register"))
    if request.method == "POST":
        tries = int(session.get("login_tries", 0))
        if tries >= 8:
            flash("Слишком много попыток. Перезапусти локальную панель и попробуй снова позже.", "error")
        else:
            email = request.form.get("email", "").strip().lower()
            password = request.form.get("password", "")
            with db() as con:
                user = con.execute("SELECT * FROM users WHERE email=?", (email,)).fetchone()
            if user and check_password_hash(user["password_hash"], password):
                session.clear()
                session["user_id"] = user["id"]
                session["email"] = user["email"]
                session["csrf_token"] = secrets.token_urlsafe(32)
                session.permanent = True
                return redirect(url_for("home"))
            session["login_tries"] = tries + 1
            flash("Неверная почта или пароль.", "error")
    return render_template("auth.html", mode="login")


@app.post("/logout")
@login_required
def logout():
    session.clear()
    return redirect(url_for("login"))


@app.get("/api/overview")
@login_required
def api_overview():
    with db() as con:
        rows = con.execute("SELECT * FROM servers ORDER BY created_at").fetchall()
        backup_count = con.execute("SELECT COUNT(*) FROM backups").fetchone()[0]
    servers = []
    for row in rows:
        item = server_payload(row)
        item["status"] = manager(row["id"]).status()
        servers.append(item)
    return jsonify(servers=servers, backup_count=backup_count,
                   java_available=bool(shutil.which("java") or Path(DEFAULT_JAVA).is_file()),
                   servers_root=str(SERVERS_ROOT), backups_root=str(BACKUPS_ROOT))


@app.get("/api/servers")
@login_required
def api_servers():
    with db() as con:
        rows = con.execute("SELECT * FROM servers ORDER BY created_at").fetchall()
    return jsonify(servers=[server_payload(r) for r in rows])


@app.post("/api/servers")
@login_required
def api_add_server():
    data = request.get_json(silent=True) or {}
    name = str(data.get("name", "")).strip()[:40]
    software = str(data.get("software", "Paper"))
    if not name:
        return json_error("Введи название сервера.")
    if software not in {"Paper", "Purpur", "Vanilla", "Fabric", "Forge", "Quilt"}:
        return json_error("Неизвестный тип сервера.")
    sid = str(uuid4())
    rel = "server-" + sid[:8]
    (SERVERS_ROOT / rel).mkdir(parents=True, exist_ok=True)
    with db() as con:
        con.execute("INSERT INTO servers(id,name,software,rel_dir,jar_name,java_path,min_ram,max_ram,created_at) VALUES(?,?,?,?,?,?,?,?,?)",
                    (sid, name, software, rel, "server.jar", DEFAULT_JAVA, 2, 4, now_text()))
        con.execute("INSERT INTO scheduler_state(server_id,last_backup) VALUES(?,?)", (sid, time.time()))
    return jsonify(ok=True, server=server_payload(get_server(sid)))


@app.patch("/api/servers/<server_id>")
@login_required
def api_update_server(server_id):
    row = get_server(server_id)
    if not row:
        return json_error("Сервер не найден.", 404)
    if manager(server_id).running():
        return json_error("Сначала останови сервер, затем меняй параметры запуска.")
    data = request.get_json(silent=True) or {}
    name = str(data.get("name", row["name"])).strip()[:40]
    software = str(data.get("software", row["software"]))
    version = str(data.get("version", row["version"]))[:30]
    jar = str(data.get("jar_name", row["jar_name"])).strip()
    java = str(data.get("java_path", row["java_path"])).strip()[:260]
    folder_value = str(data.get("folder", row["rel_dir"])).strip().strip('"')
    public_address = str(data.get("public_address", row["public_address"])).strip()[:253]
    if public_address and not re.fullmatch(r"[A-Za-z0-9.-]+(?::[0-9]{1,5})?", public_address):
        return json_error("Адрес должен быть доменом или IP, при необходимости с портом.")
    folder_path = Path(folder_value).expanduser()
    if folder_path.is_absolute():
        folder_path = folder_path.resolve()
        if not folder_path.is_dir():
            return json_error("Папка сервера не существует. Укажи уже созданную папку.")
        rel_dir = str(folder_path)
    else:
        rel_dir = row["rel_dir"]
    try:
        min_ram = int(data.get("min_ram", row["min_ram"]))
        max_ram = int(data.get("max_ram", row["max_ram"]))
    except (TypeError, ValueError):
        return json_error("Значения RAM должны быть числами.")
    if not name or software not in {"Paper", "Purpur", "Vanilla", "Fabric", "Forge", "Quilt"}:
        return json_error("Проверь название и тип сервера.")
    if Path(jar).name != jar or not jar.lower().endswith(".jar"):
        return json_error("Имя JAR должно быть простым именем файла, например server.jar.")
    if min_ram < 1 or max_ram < min_ram or max_ram > 24:
        return json_error("RAM: минимум от 1 ГБ, максимум не меньше минимума и не больше 24 ГБ.")
    with db() as con:
        con.execute("UPDATE servers SET name=?,software=?,version=?,rel_dir=?,jar_name=?,java_path=?,min_ram=?,max_ram=?,public_address=? WHERE id=?",
                    (name, software, version, rel_dir, jar, java, min_ram, max_ram, public_address, server_id))
    return jsonify(ok=True, server=server_payload(get_server(server_id)))


@app.delete("/api/servers/<server_id>")
@login_required
def api_delete_server(server_id):
    row = get_server(server_id)
    if not row:
        return json_error("Сервер не найден.", 404)
    with db() as con:
        count = con.execute("SELECT COUNT(*) FROM servers").fetchone()[0]
    if count <= 1:
        return json_error("Нельзя удалить последний сервер из панели.")
    if manager(server_id).running():
        return json_error("Сначала останови сервер.")
    # Profile deletion does not delete the user's Minecraft files.
    with db() as con:
        con.execute("DELETE FROM servers WHERE id=?", (server_id,))
    return jsonify(ok=True, message="Профиль удалён. Файлы сервера сохранены на диске.")


def _local_pack_host_check(attempts: int = 6) -> tuple[bool, str]:
    """Confirm that D.Mine's private file host is actually listening before opening a tunnel."""
    last_error = "Локальный файловый сайт не отвечает на 127.0.0.1:8001."
    for attempt in range(max(1, attempts)):
        try:
            req = urllib.request.Request("http://127.0.0.1:8001/health", headers={"User-Agent": "D.Mine/2.1"})
            with urllib.request.urlopen(req, timeout=2) as response:
                body = response.read(128).decode("utf-8", "replace")
                if response.status == 200 and "resource-pack host OK" in body:
                    return True, "OK"
                last_error = f"HTTP {response.status}: {body[:80]}"
        except Exception as exc:
            last_error = str(exc)[:180]
        if attempt + 1 < attempts:
            time.sleep(0.5)
    return False, last_error


def _head_check(url: str, expected_content_type: str, attempts: int = 8) -> tuple[bool, str]:
    """Verify a public HTTPS endpoint before writing it into server.properties."""
    last_error = "Публичный адрес ещё не отвечает."
    for attempt in range(max(1, attempts)):
        try:
            parsed = urlsplit(url)
            if parsed.scheme != "https" or not parsed.hostname:
                return False, "Публичная ссылка должна быть HTTPS."
            req = urllib.request.Request(url, method="HEAD", headers={"User-Agent": "D.Mine/2.1"})
            with urllib.request.urlopen(req, timeout=6) as response:
                content_type = response.headers.get("Content-Type", "").lower()
                if response.status == 200 and content_type.startswith(expected_content_type.lower()):
                    return True, "OK"
                last_error = f"HTTP {response.status}; Content-Type: {content_type or 'не указан'}"
        except Exception as exc:
            last_error = str(exc)[:180]
        if attempt + 1 < attempts:
            time.sleep(1.25)
    return False, last_error


def _atomic_write_server_properties(path: Path, updates: dict[str, str]) -> None:
    """Update selected properties while retaining comments and unrelated settings."""
    existing = path.read_text(encoding="utf-8", errors="replace").splitlines() if path.exists() else []
    wanted = set(updates)
    written: set[str] = set()
    output: list[str] = []
    for line in existing:
        stripped = line.strip()
        if stripped and not stripped.startswith("#") and "=" in line:
            key = line.split("=", 1)[0].strip()
            if key in wanted:
                if key not in written:
                    output.append(f"{key}={updates[key]}")
                    written.add(key)
                continue
        output.append(line)
    for key, value in updates.items():
        if key not in written:
            output.append(f"{key}={value}")
    temp = path.with_name(path.name + ".terramine.tmp")
    temp.write_text("\n".join(output) + "\n", encoding="utf-8", newline="\n")
    os.replace(temp, path)


@app.post("/api/servers/<server_id>/start")
@login_required
def api_start(server_id):
    row = get_server(server_id)
    if not row:
        return json_error("Сервер не найден.", 404)
    process_manager = manager(server_id)
    if process_manager.running():
        return json_error("Сервер уже запущен под управлением D.Mine.", 409)
    if server_port_is_open(row):
        port = configured_server_port(row)
        return json_error(f"Порт {port} уже занят. Paper, вероятно, запущен вне этой копии D.Mine. Второй сервер не запускаю.", 409)

    pack_message = ""
    website_url = ""
    has_pack = bool(row["pack_file"] and row["pack_token"])
    required = bool(row["pack_required"])
    if required and not has_pack:
        return json_error("Обязательный ресурспак не настроен. Сначала загрузи ZIP и проверь его в разделе «Ресурспак».", 409)

    if has_pack:
        current = get_server(server_id)
        try:
            pack_path = safe_child(server_dir(current), str(current["pack_file"]))
        except (ValueError, OSError) as exc:
            return json_error(f"Недопустимый путь к ресурспаку: {exc}", 409)
        if not pack_path.is_file() or pack_path.suffix.lower() != ".zip":
            return json_error("ZIP ресурспака не найден. Загрузка сервера отменена.", 409)
        try:
            with pack_path.open("rb") as stream:
                actual_sha1 = hashlib.file_digest(stream, "sha1").hexdigest()
        except OSError as exc:
            return json_error(f"Не удалось прочитать ZIP ресурспака: {exc}", 409)
        expected_sha1 = str(current["pack_sha1"] or "").lower()
        if not expected_sha1 or not secrets.compare_digest(actual_sha1, expected_sha1):
            return json_error("SHA-1 ресурспака не совпадает с базой D.Mine. Загрузка Paper отменена; загрузи и проверь ZIP заново.", 409)

        local_ok, local_error = _local_pack_host_check()
        if not local_ok:
            return json_error("Paper не запущен: локальный сайт ресурспака D.Mine не работает на 127.0.0.1:8001. " + local_error, 503)

        tunnel_ok, tunnel_message, pack_url = start_pack_tunnel(server_id)
        pack_message = tunnel_message
        if not tunnel_ok or not pack_url:
            return json_error("Paper не запущен: обязательная публичная ссылка на ресурспак недоступна. " + tunnel_message, 409)

        public_ok, public_error = _head_check(pack_url, "application/zip")
        if not public_ok:
            return json_error("Paper не запущен: HTTPS-ссылка на ZIP не прошла внешнюю проверку. " + public_error + ". Проверь D.Mine/Cloudflare и повтори запуск.", 409)

        parts = urlsplit(pack_url)
        website_url = f"{parts.scheme}://{parts.netloc}/site/{server_id}/{current['pack_token']}"
        site_ok, site_error = _head_check(website_url, "text/html", attempts=4)
        if not site_ok:
            return json_error("Paper не запущен: публичная страница ресурспака не прошла проверку. " + site_error, 409)

        prompt = str(current["pack_prompt"] or "Для игры на TerraMine необходимо принять ресурспак.").strip()[:240]
        required = bool(current["pack_required"])
        folder = server_dir(current)
        props = folder / "server.properties"
        if not props.is_file():
            return json_error("Paper не запущен: в папке сервера отсутствует server.properties.", 409)
        plugin_cfg = folder / "plugins" / "TerraMineCore" / "config.yml"
        old_props = props.read_text(encoding="utf-8", errors="replace")
        old_plugin_cfg = plugin_cfg.read_text(encoding="utf-8", errors="replace") if plugin_cfg.exists() else None
        try:
            _atomic_write_server_properties(props, {
                "resource-pack": pack_url,
                "resource-pack-sha1": actual_sha1,
                "resource-pack-prompt": json.dumps({"text": prompt}, ensure_ascii=False, separators=(",", ":")),
                "require-resource-pack": "true" if required else "false",
            })
            update_plugin_pack_config(folder, pack_url, actual_sha1, prompt, required, website_url)
            with db() as con:
                con.execute("UPDATE servers SET pack_url=? WHERE id=?", (pack_url, server_id))
        except Exception as exc:
            # Keep server.properties and plugin configuration in sync on any write failure.
            try:
                props.write_text(old_props, encoding="utf-8")
                if old_plugin_cfg is not None:
                    plugin_cfg.write_text(old_plugin_cfg, encoding="utf-8")
                elif plugin_cfg.exists():
                    plugin_cfg.unlink()
            except OSError:
                pass
            return json_error(f"Не удалось применить ссылку ресурспака; Paper не запущен: {exc}", 500)

    ok, message = manager(server_id).start(row)
    if not ok:
        return json_error(message, 409)

    if website_url:
        try:
            webbrowser.open_new_tab(website_url)
            message += " Открыта публичная страница ресурспака TerraMine."
        except Exception as exc:
            message += f" Не удалось автоматически открыть браузер: {exc}"
    return jsonify(ok=True, message=message, resource_pack_site=website_url,
                   resource_pack_status=pack_message, resource_pack_verified=bool(website_url))


@app.post("/api/servers/<server_id>/stop")
@login_required
def api_stop(server_id):
    row = get_server(server_id)
    if not row:
        return json_error("Сервер не найден.", 404)
    ok, message = manager(server_id).stop()
    return (jsonify(ok=ok, message=message) if ok else json_error(message, 409))


@app.get("/api/servers/<server_id>/status")
@login_required
def api_status(server_id):
    row = get_server(server_id)
    if not row:
        return json_error("Сервер не найден.", 404)
    return jsonify(server=server_payload(row), status=manager(server_id).status())


@app.get("/api/servers/<server_id>/logs")
@login_required
def api_logs(server_id):
    if not get_server(server_id):
        return json_error("Сервер не найден.", 404)
    return jsonify(lines=manager(server_id).get_logs(400))


def validate_terramine_command(raw: Any) -> str | None:
    """Return a normalized safe /tmeconomy command; reject every unrelated console command."""
    value = str(raw or "").strip()
    if not value or len(value) > 220 or "\n" in value or "\r" in value or ";" in value:
        return None
    value = re.sub(r"^/?tmeconomy(?:\s+|$)", "", value, flags=re.IGNORECASE).strip()
    parts = value.split()
    if not parts:
        return None

    mines = {"earth", "stone", "depths", "logging", "wool", "hoe", "fishing"}
    tool_mines = mines - {"depths"}
    upgrades = {"magnet": 4, "bur": 3, "power": 4, "exp_flow": 7,
                "miner_luck": 5, "finder": 7, "speed": 5, "efficiency": 7}
    material_re = re.compile(r"^[A-Z][A-Z0-9_]{1,63}$")
    id_re = re.compile(r"^[a-z0-9_-]{1,32}$")

    def integer(token: str, minimum: int, maximum: int) -> bool:
        if not re.fullmatch(r"\d{1,16}", token):
            return False
        number = int(token)
        return minimum <= number <= maximum

    def decimal(token: str, minimum: float, maximum: float) -> bool:
        if not re.fullmatch(r"(?:\d+(?:\.\d{1,6})?|\.\d{1,6})", token):
            return False
        number = float(token)
        return minimum <= number <= maximum

    action = parts[0].lower()
    valid = False

    if action == "status":
        valid = len(parts) == 1
    elif action in {"set", "free", "disable"}:
        if len(parts) >= 3:
            category = parts[1].lower()
            if action == "set":
                if category == "block" and len(parts) == 4:
                    valid = bool(material_re.fullmatch(parts[2])) and integer(parts[3], 1, 9_000_000_000_000_000)
                elif category in {"tool", "pass"} and len(parts) == 4:
                    valid = parts[2].lower() in tool_mines and integer(parts[3], 1, 9_000_000_000_000_000)
                elif category == "warehouse" and len(parts) == 4:
                    valid = integer(parts[2], 2, 10) and integer(parts[3], 1, 9_000_000_000_000_000)
                elif category == "upgrade" and len(parts) == 5:
                    key = parts[2].lower()
                    valid = key in upgrades and integer(parts[3], 1, upgrades.get(key, 0)) and integer(parts[4], 1, 9_000_000_000_000_000)
            elif action == "free":
                if category in {"tool", "pass"} and len(parts) == 3:
                    valid = parts[2].lower() in tool_mines
                elif category == "warehouse" and len(parts) == 3:
                    valid = integer(parts[2], 2, 10)
                elif category == "upgrade" and len(parts) == 4:
                    key = parts[2].lower()
                    valid = key in upgrades and integer(parts[3], 1, upgrades.get(key, 0))
            else:
                if category == "block" and len(parts) == 3:
                    valid = bool(material_re.fullmatch(parts[2]))
                elif category in {"tool", "pass"} and len(parts) == 3:
                    valid = parts[2].lower() in tool_mines
                elif category == "warehouse" and len(parts) == 3:
                    valid = integer(parts[2], 2, 10)
                elif category == "upgrade" and len(parts) == 4:
                    key = parts[2].lower()
                    valid = key in upgrades and integer(parts[3], 1, upgrades.get(key, 0))
    elif action == "level":
        if len(parts) == 4 and parts[1].lower() == "mine":
            valid = parts[2].lower() in tool_mines and integer(parts[3], 0, 10000)
        elif len(parts) == 5 and parts[1].lower() == "upgrade":
            key = parts[2].lower()
            valid = key in upgrades and integer(parts[3], 1, upgrades.get(key, 0)) and integer(parts[4], 0, 10000)
    elif action == "regen":
        if len(parts) == 3 and parts[1].lower() == "reset":
            valid = parts[2].lower() in mines
        elif len(parts) == 3:
            target = parts[1].lower()
            valid = (target == "default" or target in mines) and integer(parts[2], 1, 86400)
    elif action == "ah":
        if len(parts) == 2 and parts[1].lower() == "status":
            valid = True
        elif len(parts) == 4 and parts[1].lower() == "formula":
            valid = decimal(parts[2], 0.01, 1000.0) and decimal(parts[3], 0.0, 1000.0)
    elif action == "luck":
        valid = len(parts) == 3 and integer(parts[1], 1, 5) and decimal(parts[2], 0.0, 100.0)
    elif action == "blocks":
        if len(parts) == 2 and parts[1].lower() == "list":
            valid = True
        elif len(parts) == 3 and parts[1].lower() == "list":
            valid = parts[2].lower() in mines
        elif len(parts) == 3 and parts[1].lower() == "reset":
            valid = parts[2].lower() in mines
        elif len(parts) == 4:
            mine = parts[1].lower()
            valid = mine in mines and bool(material_re.fullmatch(parts[2])) and integer(parts[3], 0, 1_000_000)
    elif action == "quest":
        if len(parts) == 2 and parts[1].lower() == "list":
            valid = True
        elif len(parts) == 3 and parts[1].lower() == "disable":
            valid = bool(id_re.fullmatch(parts[2].lower()))
        elif len(parts) == 8 and parts[1].lower() == "set":
            quest_id = parts[2].lower()
            period = parts[3].lower()
            mine = parts[4].lower()
            material = parts[5].upper()
            valid = bool(id_re.fullmatch(quest_id)) and period in {"daily", "weekly"} and mine in mines \
                and (material == "*" or bool(material_re.fullmatch(material))) \
                and integer(parts[6], 1, 1_000_000) and integer(parts[7], 1, 1_000_000)

    if not valid:
        return None
    return "tmeconomy " + " ".join(parts)


@app.get("/api/servers/<server_id>/terramine/status")
@login_required
def api_terramine_status(server_id):
    row = get_server(server_id)
    if not row:
        return json_error("Сервер не найден.", 404)
    try:
        folder = server_dir(row)
        plugin_dir = safe_child(folder, "plugins/TerraMineCore")
        plugins_dir = safe_child(folder, "plugins")
        jar_found = False
        if plugins_dir.is_dir():
            jar_found = any(p.is_file() and not p.is_symlink() and p.name.lower().startswith("terraminecore") and p.suffix.lower() == ".jar" for p in plugins_dir.iterdir())
        status = manager(server_id).status()
        return jsonify(
            server_status=status,
            plugin_installed=jar_found,
            plugin_data_exists=plugin_dir.is_dir(),
            plugin_config=(plugin_dir / "config.yml").is_file() if plugin_dir.is_dir() else False,
            game_config=(plugin_dir / "game.yml").is_file() if plugin_dir.is_dir() else False,
            history_config=(plugin_dir / "transactions.yml").is_file() if plugin_dir.is_dir() else False,
            control_mode="dmine-local-process" if status.get("managed") else ("external-process" if status.get("external") else "start-via-dmine"),
        )
    except (ValueError, OSError) as exc:
        return json_error(str(exc))


@app.post("/api/servers/<server_id>/terramine/command")
@login_required
def api_terramine_command(server_id):
    if not get_server(server_id):
        return json_error("Сервер не найден.", 404)
    data = request.get_json(silent=True) or {}
    command = validate_terramine_command(data.get("command", ""))
    if not command:
        return json_error("Команда не входит в безопасный список TerraMine Economy. Проверь синтаксис в подсказках.")
    ok, message = manager(server_id).send(command)
    return jsonify(ok=ok, message=message, command=command) if ok else json_error(message, 409)



@app.post("/api/servers/<server_id>/command")
@login_required
def api_command(server_id):
    if not get_server(server_id):
        return json_error("Сервер не найден.", 404)
    data = request.get_json(silent=True) or {}
    ok, message = manager(server_id).send(str(data.get("command", "")))
    return jsonify(ok=ok, message=message) if ok else json_error(message, 409)


@app.post("/api/servers/<server_id>/player-action")
@login_required
def api_player_action(server_id):
    if not get_server(server_id):
        return json_error("Сервер не найден.", 404)
    data = request.get_json(silent=True) or {}
    name = str(data.get("player", "")).strip()
    action = str(data.get("action", ""))
    if not re.fullmatch(r"[A-Za-z0-9_]{3,16}", name):
        return json_error("Ник должен содержать 3–16 латинских букв, цифр или _.")
    commands = {"whitelist_add": "whitelist add", "whitelist_remove": "whitelist remove",
                "op": "op", "deop": "deop", "ban": "ban", "pardon": "pardon", "kick": "kick"}
    if action not in commands:
        return json_error("Неизвестное действие.")
    ok, message = manager(server_id).send(f"{commands[action]} {name}")
    return jsonify(ok=ok, message=message) if ok else json_error(message, 409)


@app.post("/api/servers/<server_id>/broadcast")
@login_required
def api_broadcast(server_id):
    if not get_server(server_id):
        return json_error("Сервер не найден.", 404)
    data = request.get_json(silent=True) or {}
    message = str(data.get("message", "")).strip()
    message = re.sub(r"[\r\n\x00-\x1f]", " ", message)[:240]
    if not message:
        return json_error("Напиши текст объявления.")
    ok, result = manager(server_id).send("broadcast " + message)
    return jsonify(ok=ok, message="Объявление отправлено.") if ok else json_error(result, 409)


@app.get("/api/servers/<server_id>/locations")
@login_required
def api_locations(server_id):
    if not get_server(server_id):
        return json_error("Сервер не найден.", 404)
    with db() as con:
        rows = con.execute("SELECT id,name,dimension,x,y,z FROM server_locations WHERE server_id=? ORDER BY name COLLATE NOCASE", (server_id,)).fetchall()
    return jsonify(locations=[dict(r) for r in rows])


@app.post("/api/servers/<server_id>/locations")
@login_required
def api_location_create(server_id):
    if not get_server(server_id):
        return json_error("Сервер не найден.", 404)
    data = request.get_json(silent=True) or {}
    name = str(data.get("name", "")).strip()[:32]
    dimension = str(data.get("dimension", "minecraft:overworld"))
    if not name or dimension not in {"minecraft:overworld", "minecraft:the_nether", "minecraft:the_end"}:
        return json_error("Укажи название и корректное измерение.")
    try:
        x, y, z = (float(data.get(k)) for k in ("x", "y", "z"))
    except (TypeError, ValueError):
        return json_error("Координаты должны быть числами.")
    if not (-30_000_000 <= x <= 30_000_000 and -64 <= y <= 320 and -30_000_000 <= z <= 30_000_000):
        return json_error("Координаты выходят за допустимые границы мира.")
    lid = str(uuid4())
    with db() as con:
        con.execute("INSERT INTO server_locations(id,server_id,name,dimension,x,y,z,created_at) VALUES(?,?,?,?,?,?,?,?)",
                    (lid, server_id, name, dimension, x, y, z, now_text()))
    return jsonify(ok=True, message="Точка сохранена.", location={"id": lid, "name": name, "dimension": dimension, "x": x, "y": y, "z": z})


@app.delete("/api/servers/<server_id>/locations/<location_id>")
@login_required
def api_location_delete(server_id, location_id):
    with db() as con:
        cur = con.execute("DELETE FROM server_locations WHERE id=? AND server_id=?", (location_id, server_id))
    if cur.rowcount == 0:
        return json_error("Точка не найдена.", 404)
    return jsonify(ok=True, message="Точка удалена.")


@app.post("/api/servers/<server_id>/players/teleport")
@login_required
def api_player_teleport(server_id):
    if not get_server(server_id):
        return json_error("Сервер не найден.", 404)
    data = request.get_json(silent=True) or {}
    player = str(data.get("player", "")).strip()
    location_id = str(data.get("location_id", ""))
    if not re.fullmatch(r"[A-Za-z0-9_]{3,16}", player):
        return json_error("Выбери игрока из списка онлайн.")
    with db() as con:
        loc = con.execute("SELECT * FROM server_locations WHERE id=? AND server_id=?", (location_id, server_id)).fetchone()
    if not loc:
        return json_error("Сохранённая точка не найдена.", 404)
    xyz = " ".join(format(float(loc[k]), ".3f").rstrip("0").rstrip(".") for k in ("x", "y", "z"))
    command = f"execute in {loc['dimension']} run tp {player} {xyz}"
    ok, message = manager(server_id).send(command)
    return jsonify(ok=ok, message=f"Игрок {player} телепортируется к точке «{loc['name']}».") if ok else json_error(message, 409)


@app.get("/api/network/public-ip")
@login_required
def api_network_public_ip():
    """Ask a public IP echo service from the owner's PC; never expose the panel itself."""
    try:
        req = urllib.request.Request("https://api.ipify.org", headers={"User-Agent": "D.Mine/2.1"})
        with urllib.request.urlopen(req, timeout=5) as response:
            value = response.read(64).decode("ascii", "ignore").strip()
        import ipaddress
        parsed = ipaddress.ip_address(value)
        if parsed.version != 4 or parsed.is_private or parsed.is_loopback or parsed.is_reserved:
            raise ValueError("Сервис вернул не публичный IPv4-адрес.")
        return jsonify(ok=True, ip=str(parsed), note="Это внешний IP роутера/провайдера. Для игроков всё равно нужен проброс TCP 8001 и DNS, если используешь домен.")
    except Exception as exc:
        return json_error(f"Не удалось определить внешний IP: {exc}. Можно вписать IP или зарегистрированный домен вручную.", 503)


@app.post("/api/servers/<server_id>/resource-pack/tunnel/start")
@login_required
def api_resource_pack_tunnel_start(server_id):
    if not get_server(server_id):
        return json_error("Сервер не найден.", 404)
    # The public endpoint serves only the token-protected ZIP on port 8001. The admin panel stays localhost-only.
    local_ok, local_error = _local_pack_host_check()
    if not local_ok:
        return json_error("Локальный сайт ресурспака не запущен: " + local_error, 503)
    ok, message, url = start_pack_tunnel(server_id)
    if not ok:
        return json_error(message, 409)
    public_ok, public_error = _head_check(url, "application/zip")
    if not public_ok:
        return json_error("Cloudflare создал адрес, но ZIP пока не доступен извне: " + public_error, 503)
    row = get_server(server_id)
    from urllib.parse import urlsplit as _urlsplit
    parts = _urlsplit(url)
    site_url = f"{parts.scheme}://{parts.netloc}/site/{server_id}/{row['pack_token']}"
    site_ok, site_error = _head_check(site_url, "text/html", attempts=4)
    if not site_ok:
        return json_error("ZIP доступен, но страница сайта не прошла проверку: " + site_error, 503)
    return jsonify(ok=True, message=message + " ZIP и страница сайта проверены извне.", url=url, site_url=site_url, temporary=True)


@app.post("/api/servers/<server_id>/resource-pack/tunnel/stop")
@login_required
def api_resource_pack_tunnel_stop(server_id):
    if not get_server(server_id):
        return json_error("Сервер не найден.", 404)
    stop_pack_tunnel(server_id)
    with db() as con:
        con.execute("UPDATE servers SET pack_url='' WHERE id=?", (server_id,))
    return jsonify(ok=True, message="HTTPS-туннель остановлен. Ссылка больше не работает.")


@app.post("/api/servers/<server_id>/resource-pack/upload")
@login_required
def api_resource_pack_upload(server_id):
    row = get_server(server_id)
    if not row:
        return json_error("Сервер не найден.", 404)
    uploaded = request.files.get("file")
    if not uploaded or not uploaded.filename or not uploaded.filename.lower().endswith(".zip"):
        return json_error("Выбери ZIP-файл ресурспака.")
    folder = server_dir(row)
    pack_dir = folder / "resource-pack"
    pack_dir.mkdir(parents=True, exist_ok=True)
    # Store every upload under a unique name. This avoids Windows file-lock
    # errors when the previous pack is still being served to a player.
    upload_id = uuid4().hex
    target = pack_dir / ("TerraMine-ResourcePack-" + upload_id + ".zip")
    temp = pack_dir / ("upload-" + upload_id + ".tmp")
    try:
        uploaded.save(temp)
        if temp.stat().st_size <= 0 or temp.stat().st_size > 250 * 1024 * 1024:
            raise ValueError("Размер ZIP должен быть от 1 байта до 250 МБ.")
        with zipfile.ZipFile(temp) as archive:
            bad = archive.testzip()
            if bad:
                raise ValueError(f"Повреждён файл внутри ZIP: {bad}")
            names = set(archive.namelist())
            if "pack.mcmeta" not in names:
                raise ValueError("В корне ZIP не найден pack.mcmeta. Перепакуй именно содержимое ресурспака.")
        # Verify the archive structure and Minecraft 1.20.1 pack metadata.
        with zipfile.ZipFile(temp) as archive:
            meta = json.loads(archive.read("pack.mcmeta").decode("utf-8"))
            pack_format = int(meta.get("pack", {}).get("pack_format", -1))
            if pack_format != 15:
                raise ValueError(f"Для Minecraft 1.20.1 нужен pack_format 15; в архиве найдено: {pack_format}.")
        with temp.open("rb") as pack_stream:
            sha1 = hashlib.file_digest(pack_stream, "sha1").hexdigest()
        os.replace(temp, target)
        relative = target.relative_to(folder).as_posix()
        token = secrets.token_urlsafe(32)
        old_relative = row["pack_file"] if row else ""
        with db() as con:
            con.execute("UPDATE servers SET pack_file=?,pack_sha1=?,pack_token=?,pack_url='' WHERE id=?", (relative, sha1, token, server_id))
        # The DB now points at the new complete archive. Remove the previous
        # one only after the switch; an in-use Windows file may remain safely.
        if old_relative and old_relative != relative:
            try:
                old_path = safe_child(folder, str(old_relative))
                if old_path.is_file() and old_path.parent == pack_dir:
                    old_path.unlink(missing_ok=True)
            except (OSError, ValueError):
                pass
        refreshed = get_server(server_id)
        return jsonify(ok=True, message="ZIP проверен: pack.mcmeta найден, pack_format 15, SHA-1 рассчитан. Адрес скачивания создан.", sha1=sha1, filename=target.name, size=target.stat().st_size, download_url=pack_public_url(refreshed))
    except (OSError, zipfile.BadZipFile, ValueError) as exc:
        try: temp.unlink(missing_ok=True)
        except OSError: pass
        return json_error(str(exc))


@app.post("/api/servers/<server_id>/resource-pack/apply")
@login_required
def api_resource_pack_apply(server_id):
    row = get_server(server_id)
    if not row:
        return json_error("Сервер не найден.", 404)
    if manager(server_id).running():
        return json_error("Останови сервер перед включением нового ресурспака. После применения запусти сервер заново.", 409)
    data = request.get_json(silent=True) or {}
    prompt = str(data.get("prompt", "Для игры на TerraMine необходимо принять ресурспак.")).strip()[:240]
    required = bool(data.get("required", True))
    if not row["pack_file"] or not row["pack_sha1"] or not row["pack_token"]:
        return json_error("Сначала загрузи ZIP ресурспака и дождись статуса «ZIP проверен». ")
    folder = server_dir(row)
    pack_path = safe_child(folder, str(row["pack_file"]))
    if not pack_path.is_file():
        return json_error("Загруженный ZIP не найден на диске. Загрузи его повторно.", 404)
    actual_sha1 = hashlib.sha1(pack_path.read_bytes()).hexdigest()
    if not secrets.compare_digest(actual_sha1, str(row["pack_sha1"]).lower()):
        return json_error("SHA-1 ZIP не совпадает с базой панели. Загрузи архив заново.", 409)
    url = str(data.get("url", "")).strip() or str(row["pack_url"] or "").strip() or pack_public_url(row)
    parsed = urlsplit(url)
    expected_path = f"/resource-pack/{server_id}/{row['pack_token']}.zip"
    if parsed.scheme != "https" or not parsed.hostname or parsed.path != expected_path:
        return json_error("Для обязательного ресурспака нужна проверенная HTTPS-ссылка на ZIP текущего профиля. Создай HTTPS-ссылку Cloudflare.")
    public_ok, public_error = _head_check(url, "application/zip")
    if not public_ok:
        return json_error("HTTPS ZIP не прошёл внешнюю проверку: " + public_error, 503)
    site_url = f"{parsed.scheme}://{parsed.netloc}/site/{server_id}/{row['pack_token']}"
    site_ok, site_error = _head_check(site_url, "text/html", attempts=4)
    if not site_ok:
        return json_error("Страница загрузки не прошла внешнюю проверку: " + site_error, 503)
    props = folder / "server.properties"
    if not props.is_file():
        return json_error("В папке сервера не найден server.properties.")
    old_props = props.read_text(encoding="utf-8", errors="replace")
    plugin_cfg = folder / "plugins" / "TerraMineCore" / "config.yml"
    old_plugin_cfg = plugin_cfg.read_text(encoding="utf-8", errors="replace") if plugin_cfg.exists() else None
    try:
        _atomic_write_server_properties(props, {
            "resource-pack": url,
            "resource-pack-sha1": actual_sha1,
            "resource-pack-prompt": json.dumps({"text": prompt}, ensure_ascii=False, separators=(",", ":")),
            "require-resource-pack": "true" if required else "false",
        })
        update_plugin_pack_config(folder, url, actual_sha1, prompt, required, site_url)
    except Exception as exc:
        try:
            props.write_text(old_props, encoding="utf-8")
            if old_plugin_cfg is not None:
                plugin_cfg.write_text(old_plugin_cfg, encoding="utf-8")
            elif plugin_cfg.exists():
                plugin_cfg.unlink()
        except OSError:
            pass
        return json_error(f"Не удалось применить настройки ресурспака: {exc}", 500)
    with db() as con:
        con.execute("UPDATE servers SET pack_url=?,pack_prompt=?,pack_required=? WHERE id=?", (url, prompt, int(required), server_id))
    return jsonify(ok=True, message="Ресурспак включён. server.properties и TerraMineCore обновлены. Игрок увидит запрос при следующем входе после перезапуска сервера.", url=url, sha1=actual_sha1, required=required)


@app.get("/api/servers/<server_id>/resource-pack/status")
@login_required
def api_resource_pack_status(server_id):
    row = get_server(server_id)
    if not row:
        return json_error("Сервер не найден.", 404)
    folder = server_dir(row)
    uploaded = bool(row["pack_file"] and row["pack_sha1"] and row["pack_token"])
    pack_path = safe_child(folder, str(row["pack_file"])) if uploaded else None
    exists = bool(pack_path and pack_path.is_file())
    actual_sha1 = hashlib.sha1(pack_path.read_bytes()).hexdigest() if exists else ""
    props_path = folder / "server.properties"
    props = {}
    if props_path.is_file():
        for line in props_path.read_text(encoding="utf-8", errors="replace").splitlines():
            line=line.strip()
            if line and not line.startswith("#") and "=" in line:
                k,v=line.split("=",1); props[k.strip()]=v.strip()
    url = row["pack_url"] or pack_public_url(row)
    local_ok = False
    if exists and row["pack_token"]:
        # Test the local ZIP host independently of a public URL/tunnel.
        # This lets the UI distinguish "ZIP hosted locally" from "public link not created yet".
        test_path = f"/resource-pack/{row['id']}/{row['pack_token']}.zip"
        try:
            req = urllib.request.Request(f"http://127.0.0.1:8001{test_path}", method="HEAD")
            with urllib.request.urlopen(req, timeout=3) as response:
                local_ok = response.status == 200 and response.headers.get("Content-Type") == "application/zip"
        except Exception:
            local_ok = False
    active = bool(url and props.get("resource-pack") == url and props.get("resource-pack-sha1", "").lower() == actual_sha1)
    required = props.get("require-resource-pack") == "true"
    public_ok = False
    public_error = ""
    if exists and url:
        try:
            req = urllib.request.Request(url, method="HEAD", headers={"User-Agent": "D.Mine/2.1"})
            with urllib.request.urlopen(req, timeout=4) as response:
                public_ok = response.status == 200 and response.headers.get("Content-Type", "").lower().startswith("application/zip")
        except Exception as exc:
            public_error = str(exc)[:180]
    status_file = folder / "plugins" / "TerraMineCore" / "online.json"
    client_status = {}
    if status_file.is_file():
        try: client_status = json.loads(status_file.read_text(encoding="utf-8")).get("packStatus", {})
        except Exception: client_status = {}
    return jsonify(uploaded=uploaded, exists=exists, size=pack_path.stat().st_size if exists else 0,
                   sha1=actual_sha1, hash_matches=bool(actual_sha1 and actual_sha1 == str(row["pack_sha1"]).lower()),
                   url=url, local_host_ok=local_ok, public_url_ok=public_ok, public_url_error=public_error,
                   applied=active, require=required, running=manager(server_id).running(),
                   client_status=client_status, port=8001)


@app.get("/api/files")
@login_required
def api_files():
    row = get_server(request.args.get("server_id"))
    if not row:
        return json_error("Сервер не найден.", 404)
    try:
        folder = server_dir(row)
        rel = request.args.get("path", "")
        target = safe_child(folder, rel)
        if not target.exists() or not target.is_dir():
            return json_error("Папка не найдена.", 404)
        entries = []
        for item in sorted(target.iterdir(), key=lambda p: (not p.is_dir(), p.name.lower()))[:300]:
            if item.is_symlink():
                continue
            st = item.stat()
            entries.append({"name": item.name, "is_dir": item.is_dir(), "size": st.st_size,
                            "modified": datetime.fromtimestamp(st.st_mtime).strftime("%d.%m.%Y %H:%M")})
        return jsonify(path=rel, entries=entries)
    except ValueError as exc:
        return json_error(str(exc))


@app.get("/api/files/read")
@login_required
def api_read_file():
    row = get_server(request.args.get("server_id"))
    if not row:
        return json_error("Сервер не найден.", 404)
    try:
        path = safe_child(server_dir(row), request.args.get("path", ""))
        allowed = {".txt", ".yml", ".yaml", ".properties", ".json", ".toml", ".cfg", ".conf", ".md"}
        if path.suffix.lower() not in allowed or not path.is_file() or path.stat().st_size > 1_000_000:
            return json_error("Можно открывать только небольшие текстовые конфиги (до 1 МБ).")
        return jsonify(path=request.args.get("path", ""), content=path.read_text(encoding="utf-8", errors="replace"))
    except (ValueError, OSError) as exc:
        return json_error(str(exc))


@app.put("/api/files/write")
@login_required
def api_write_file():
    data = request.get_json(silent=True) or {}
    row = get_server(data.get("server_id"))
    if not row:
        return json_error("Сервер не найден.", 404)
    try:
        path = safe_child(server_dir(row), str(data.get("path", "")))
        allowed = {".txt", ".yml", ".yaml", ".properties", ".json", ".toml", ".cfg", ".conf", ".md"}
        content = str(data.get("content", ""))
        if path.suffix.lower() not in allowed or len(content.encode("utf-8")) > 1_000_000:
            return json_error("Недопустимый формат или размер файла.")
        if manager(row["id"]).running():
            return json_error("Для изменения конфигов сначала останови сервер.")
        path.write_text(content, encoding="utf-8")
        return jsonify(ok=True, message="Файл сохранён.")
    except (ValueError, OSError) as exc:
        return json_error(str(exc))


@app.post("/api/upload/<kind>")
@login_required
def api_upload(kind):
    if kind not in {"server", "plugins", "mods"}:
        return json_error("Неизвестный тип загрузки.")
    row = get_server(request.form.get("server_id"))
    if not row:
        return json_error("Сервер не найден.", 404)
    file = request.files.get("file")
    if not file or not file.filename:
        return json_error("Выбери файл.")
    if kind in {"plugins", "mods"} and manager(row["id"]).status()["state"] in {"starting", "running", "stopping"}:
        return json_error("Сначала полностью останови сервер, затем устанавливай расширения.")
    filename = secure_filename(file.filename)
    if not filename or not filename.lower().endswith(".jar"):
        return json_error("Разрешены только JAR-файлы.")
    if kind == "server":
        if manager(row["id"]).running():
            return json_error("Сначала останови сервер, затем замени ядро.")
        folder = server_dir(row)
    else:
        try:
            folder = safe_child(server_dir(row), kind)
        except ValueError as exc:
            return json_error(str(exc))
        folder.mkdir(parents=True, exist_ok=True)
    target = folder / filename
    file.save(target)
    if kind == "server":
        with db() as con:
            con.execute("UPDATE servers SET jar_name=? WHERE id=?", (filename, row["id"]))
    return jsonify(ok=True, message=f"Файл {filename} загружен.", filename=filename)


class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        raise urllib.error.HTTPError(req.full_url, code, "Redirect is not allowed for safety; use a direct .jar download URL", headers, fp)


def validate_public_https_url(value: str) -> urllib.parse.ParseResult:
    parsed = urllib.parse.urlparse(value.strip())
    if parsed.scheme != "https" or not parsed.hostname or parsed.username or parsed.password:
        raise ValueError("Нужна прямая HTTPS-ссылка на JAR-файл.")
    if not parsed.path.lower().endswith(".jar"):
        raise ValueError("Ссылка должна вести непосредственно на файл .jar (без страницы загрузки).")
    try:
        addresses = socket.getaddrinfo(parsed.hostname, 443, type=socket.SOCK_STREAM)
    except OSError:
        raise ValueError("Не удалось определить адрес сайта.")
    for item in addresses:
        ip = ipaddress.ip_address(item[4][0])
        if not ip.is_global:
            raise ValueError("Ссылки на локальные и приватные адреса запрещены.")
    return parsed


@app.post("/api/extensions/download")
@login_required
def api_download_extension():
    data = request.get_json(silent=True) or {}
    kind = str(data.get("kind", "plugins"))
    if kind not in {"plugins", "mods"}:
        return json_error("Неизвестный тип расширения.")
    row = get_server(data.get("server_id"))
    if not row:
        return json_error("Сервер не найден.", 404)
    if manager(row["id"]).status()["state"] in {"starting", "running", "stopping"}:
        return json_error("Для установки расширения сначала полностью останови сервер.")
    try:
        parsed = validate_public_https_url(str(data.get("url", "")))
        request_obj = urllib.request.Request(data["url"].strip(), headers={"User-Agent": "D.Mine-Panel/2.1", "Accept": "application/java-archive, application/octet-stream, */*"})
        opener = urllib.request.build_opener(NoRedirect())
        with opener.open(request_obj, timeout=25) as response:
            if response.status != 200:
                return json_error(f"Сайт вернул HTTP {response.status}.")
            length = int(response.headers.get("Content-Length", "0") or 0)
            if length > 100 * 1024 * 1024:
                return json_error("Файл больше допустимых 100 МБ.")
            content = response.read(100 * 1024 * 1024 + 1)
        if len(content) > 100 * 1024 * 1024 or not content.startswith(b"PK\x03\x04"):
            return json_error("Ответ сайта не похож на корректный JAR/ZIP-файл.")
        filename = secure_filename(Path(urllib.parse.unquote(parsed.path)).name)
        if not filename.lower().endswith(".jar"):
            return json_error("Не удалось определить имя JAR-файла.")
        folder = safe_child(server_dir(row), kind)
        folder.mkdir(parents=True, exist_ok=True)
        target = safe_child(server_dir(row), f"{kind}/{filename}")
        if target.exists():
            return json_error("Файл с таким именем уже установлен. Удали или переименуй старую версию.", 409)
        target.write_bytes(content)
        return jsonify(ok=True, message=f"{filename} скачан и установлен. Для загрузки сервером нужен перезапуск.", filename=filename)
    except urllib.error.HTTPError as exc:
        return json_error(f"Сайт не отдал прямой файл (HTTP {exc.code}). Используй прямую ссылку на .jar без перенаправлений.")
    except (urllib.error.URLError, TimeoutError, OSError, ValueError) as exc:
        return json_error(str(exc) or "Не удалось скачать файл.")


@app.get("/api/plugins")
@login_required
def api_plugins():
    row = get_server(request.args.get("server_id"))
    if not row:
        return json_error("Сервер не найден.", 404)
    result = {}
    folder = server_dir(row)
    for kind in ("plugins", "mods"):
        try:
            p = safe_child(folder, kind)
        except ValueError as exc:
            return json_error(str(exc))
        p.mkdir(exist_ok=True)
        items = []
        for x in sorted(p.iterdir(), key=lambda x: x.name.lower()):
            if not x.is_file() or x.is_symlink() or not (x.name.lower().endswith(".jar") or x.name.lower().endswith(".jar.disabled")):
                continue
            st = x.stat()
            enabled = x.name.lower().endswith(".jar")
            items.append({"name": x.name, "size": st.st_size, "enabled": enabled,
                          "modified": datetime.fromtimestamp(st.st_mtime).strftime("%d.%m.%Y %H:%M")})
        result[kind] = items
    return jsonify(**result)


@app.post("/api/extensions/<kind>/<filename>/toggle")
@login_required
def api_toggle_extension(kind, filename):
    if kind not in {"plugins", "mods"}:
        return json_error("Неизвестный тип расширения.")
    row = get_server(request.args.get("server_id"))
    if not row:
        return json_error("Сервер не найден.", 404)
    if manager(row["id"]).running() or manager(row["id"]).status()["state"] in {"starting", "stopping"}:
        return json_error("Для включения или отключения расширения сначала полностью останови сервер.")
    safe_name = secure_filename(filename)
    if safe_name != filename or not safe_name.lower().endswith((".jar", ".jar.disabled")):
        return json_error("Недопустимое имя файла.")
    try:
        folder = safe_child(server_dir(row), kind)
        source = safe_child(server_dir(row), f"{kind}/{safe_name}")
        if not source.is_file() or source.is_symlink():
            return json_error("Файл не найден.", 404)
        if safe_name.lower().endswith(".jar.disabled"):
            target_name = safe_name[:-9]
            enabled = True
        else:
            target_name = safe_name + ".disabled"
            enabled = False
        target = folder / target_name
        if target.exists():
            return json_error("Файл с таким именем уже существует.", 409)
        source.rename(target)
        return jsonify(ok=True, enabled=enabled, message=f"{safe_name}: {'включён' if enabled else 'отключён'}. Перезапусти сервер для применения.")
    except (ValueError, OSError) as exc:
        return json_error(str(exc))


@app.delete("/api/extensions/<kind>/<filename>")
@login_required
def api_delete_extension(kind, filename):
    if kind not in {"plugins", "mods"}:
        return json_error("Неизвестный тип расширения.")
    row = get_server(request.args.get("server_id"))
    if not row:
        return json_error("Сервер не найден.", 404)
    if manager(row["id"]).running():
        return json_error("Перед удалением расширения останови сервер.")
    safe_name = secure_filename(filename)
    if safe_name != filename or not safe_name.lower().endswith((".jar", ".jar.disabled")):
        return json_error("Недопустимое имя файла.")
    try:
        target = safe_child(server_dir(row), f"{kind}/{safe_name}")
        if not target.is_file():
            return json_error("Файл не найден.", 404)
        target.unlink()
        return jsonify(ok=True, message=f"{safe_name} удалён.")
    except (ValueError, OSError) as exc:
        return json_error(str(exc))


@app.get("/api/backups")
@login_required
def api_backups():
    server_id = request.args.get("server_id")
    with db() as con:
        if server_id:
            rows = con.execute("SELECT * FROM backups WHERE server_id=? ORDER BY created_at DESC", (server_id,)).fetchall()
        else:
            rows = con.execute("SELECT * FROM backups ORDER BY created_at DESC").fetchall()
    return jsonify(backups=[{"id": r["id"], "server_id": r["server_id"], "filename": r["filename"],
                             "size": r["size"], "created_at": r["created_at"], "auto": bool(r["auto"])} for r in rows])


@app.post("/api/backups")
@login_required
def api_create_backup():
    data = request.get_json(silent=True) or {}
    row = get_server(data.get("server_id"))
    if not row:
        return json_error("Сервер не найден.", 404)
    try:
        result = create_backup(row, automatic=False)
        return jsonify(ok=True, backup=result, message="Резервная копия создана. " + result["mail_message"])
    except Exception as exc:
        return json_error(f"Не удалось создать резервную копию: {exc}", 500)


@app.get("/api/backups/<backup_id>/download")
@login_required
def api_download_backup(backup_id):
    with db() as con:
        row = con.execute("SELECT * FROM backups WHERE id=?", (backup_id,)).fetchone()
    if not row:
        abort(404)
    path = (BACKUPS_ROOT / row["filename"]).resolve()
    if path.parent != BACKUPS_ROOT.resolve() or not path.is_file():
        abort(404)
    return send_file(path, as_attachment=True, download_name=path.name)


@app.post("/api/backups/<backup_id>/restore")
@login_required
def api_restore_backup(backup_id):
    with db() as con:
        backup = con.execute("SELECT * FROM backups WHERE id=?", (backup_id,)).fetchone()
    if not backup:
        return json_error("Резервная копия не найдена.", 404)
    row = get_server(backup["server_id"])
    if not row:
        return json_error("Сервер не найден.", 404)
    if manager(row["id"]).running():
        return json_error("Перед восстановлением останови сервер.")
    archive_path = (BACKUPS_ROOT / backup["filename"]).resolve()
    if archive_path.parent != BACKUPS_ROOT.resolve() or not archive_path.is_file():
        return json_error("Архив не найден на диске.", 404)
    folder = server_dir(row)
    try:
        # Preserve the current server state as a safety copy before restoring another archive.
        create_backup(row, automatic=False, protect_backup_id=backup_id)
        # Merge/overwrite files from this locally generated archive; never extract outside the server directory.
        with zipfile.ZipFile(archive_path, "r") as zf:
            for info in zf.infolist():
                rel = Path(info.filename)
                if rel.is_absolute() or ".." in rel.parts:
                    continue
                mode = info.external_attr >> 16
                if mode & 0o170000 == 0o120000:
                    continue
                target = safe_child(folder, info.filename)
                if info.is_dir():
                    target.mkdir(parents=True, exist_ok=True)
                else:
                    target.parent.mkdir(parents=True, exist_ok=True)
                    with zf.open(info) as src, target.open("wb") as dst:
                        shutil.copyfileobj(src, dst)
        return jsonify(ok=True, message="Файлы восстановлены. Текущее состояние предварительно сохранено отдельной копией; лишние файлы не удалялись.")
    except Exception as exc:
        return json_error(f"Не удалось восстановить архив: {exc}", 500)


@app.delete("/api/backups/<backup_id>")
@login_required
def api_delete_backup(backup_id):
    with db() as con:
        row = con.execute("SELECT * FROM backups WHERE id=?", (backup_id,)).fetchone()
        if not row:
            return json_error("Резервная копия не найдена.", 404)
        path = (BACKUPS_ROOT / row["filename"]).resolve()
        if path.parent == BACKUPS_ROOT.resolve() and path.is_file():
            path.unlink()
        con.execute("DELETE FROM backups WHERE id=?", (backup_id,))
    return jsonify(ok=True, message="Резервная копия удалена.")


@app.get("/api/settings")
@login_required
def api_get_settings():
    cfg = settings_all()
    cfg.pop("smtp_password_enc", None)
    cfg["smtp_password_set"] = bool(settings_all().get("smtp_password_enc"))
    cfg["servers_root"] = str(SERVERS_ROOT)
    cfg["backups_root"] = str(BACKUPS_ROOT)
    cfg["console_log_dir"] = cfg.get("console_log_dir", str(DEFAULT_CONSOLE_LOG_DIR))
    return jsonify(settings=cfg)


@app.put("/api/settings")
@login_required
def api_save_settings():
    data = request.get_json(silent=True) or {}
    allowed = {"accent", "accent2", "bg", "panel"}
    values = {}
    for key in allowed:
        if key in data and re.fullmatch(r"#[0-9a-fA-F]{6}", str(data[key])):
            values[key] = str(data[key])
    if "radius" in data and str(data["radius"]) in {"12", "18", "24", "30"}:
        values["radius"] = data["radius"]
    if "theme" in data and data["theme"] in {"dark", "light"}:
        values["theme"] = data["theme"]
    for key, low, high in (("backup_interval_hours", 1, 720), ("max_backups", 1, 100), ("smtp_port", 1, 65535)):
        if key in data:
            try:
                values[key] = str(max(low, min(high, int(data[key]))))
            except (TypeError, ValueError):
                return json_error(f"Некорректное значение {key}.")
    for key in ("notify_email", "smtp_host", "smtp_user"):
        if key in data:
            values[key] = str(data[key]).strip()[:254]
    if "console_log_dir" in data:
        path_value = str(data["console_log_dir"]).strip().strip('"')
        if not path_value or len(path_value) > 500:
            return json_error("Укажи корректную папку для текстовых логов консоли.")
        values["console_log_dir"] = path_value
    if "backup_email_enabled" in data:
        values["backup_email_enabled"] = "1" if data["backup_email_enabled"] else "0"
    if data.get("smtp_password"):
        password = str(data["smtp_password"])
        if len(password) > 300:
            return json_error("Пароль приложения слишком длинный.")
        values["smtp_password_enc"] = fernet().encrypt(password.encode("utf-8")).decode("ascii")
    set_settings(values)
    return jsonify(ok=True, message="Настройки сохранены.")


@app.post("/api/settings/test-email")
@login_required
def api_test_email():
    cfg = settings_all()
    recipient = cfg.get("notify_email", "").strip()
    username = cfg.get("smtp_user", "").strip()
    password = decrypt_secret(cfg.get("smtp_password_enc", ""))
    if not all([recipient, username, password]):
        return json_error("Сначала сохрани адрес получателя, SMTP-логин и пароль приложения Gmail.")
    try:
        msg = EmailMessage()
        msg["Subject"] = "D.Mine — проверка почты"
        msg["From"] = username
        msg["To"] = recipient
        msg.set_content("Проверка успешна: D.Mine может отправлять уведомления на эту почту.")
        with smtplib.SMTP_SSL(cfg.get("smtp_host", "smtp.gmail.com"), int(cfg.get("smtp_port", "465")), timeout=20) as smtp:
            smtp.login(username, password)
            smtp.send_message(msg)
        return jsonify(ok=True, message="Тестовое письмо отправлено.")
    except Exception as exc:
        return json_error(f"Не удалось отправить письмо: {exc}", 500)


@app.post("/api/account/password")
@login_required
def api_change_password():
    data = request.get_json(silent=True) or {}
    current = str(data.get("current", ""))
    new = str(data.get("new", ""))
    with db() as con:
        user = con.execute("SELECT * FROM users WHERE id=?", (session["user_id"],)).fetchone()
        if not user or not check_password_hash(user["password_hash"], current):
            return json_error("Текущий пароль указан неверно.", 403)
        if len(new) < 10:
            return json_error("Новый пароль должен содержать не менее 10 символов.")
        con.execute("UPDATE users SET password_hash=? WHERE id=?", (generate_password_hash(new), user["id"]))
    return jsonify(ok=True, message="Пароль изменён.")


@app.errorhandler(413)
def too_large(_error):
    if request.path.startswith("/api/"):
        return jsonify(error="Файл слишком большой (максимум 256 МБ)."), 413
    return "Файл слишком большой (максимум 256 МБ).", 413



def clear_stale_quick_tunnel_urls() -> int:
    """Quick Tunnel hostnames die with their cloudflared process; never present an old one as active."""
    with db() as con:
        rows = con.execute(
            "SELECT id FROM servers WHERE lower(pack_url) LIKE '%trycloudflare.com%'"
        ).fetchall()
        if rows:
            con.execute(
                "UPDATE servers SET pack_url='' WHERE lower(pack_url) LIKE '%trycloudflare.com%'"
            )
    return len(rows)


def repair_pack_file_references() -> None:
    """Repair stale ZIP paths only when a file matches the database SHA-1 exactly."""
    with db() as con:
        rows = con.execute(
            "SELECT id,pack_file,pack_sha1 FROM servers WHERE pack_file<>'' AND pack_sha1<>''"
        ).fetchall()
    for row in rows:
        try:
            folder = server_dir(get_server(row["id"]))
            expected = str(row["pack_sha1"]).strip().lower()
            current = safe_child(folder, str(row["pack_file"]))
            if current.is_file():
                with current.open("rb") as stream:
                    digest = hashlib.file_digest(stream, "sha1").hexdigest()
                if secrets.compare_digest(digest, expected):
                    continue
            search_roots = [folder / "resource-pack", APP_DIR.parent / "resource-pack"]
            match_path = None
            seen = set()
            for root in search_roots:
                if not root.is_dir():
                    continue
                for candidate in root.glob("*.zip"):
                    resolved = candidate.resolve()
                    if resolved in seen or not candidate.is_file():
                        continue
                    seen.add(resolved)
                    try:
                        with candidate.open("rb") as stream:
                            digest = hashlib.file_digest(stream, "sha1").hexdigest()
                    except OSError:
                        continue
                    if secrets.compare_digest(digest, expected):
                        match_path = candidate
                        break
                if match_path:
                    break
            if not match_path:
                print(f"[D.Mine] Ресурспак сервера {row['id'][:8]}: ZIP с ожидаемым SHA-1 не найден.")
                continue
            if folder.resolve() not in match_path.resolve().parents:
                target_dir = folder / "resource-pack"
                target_dir.mkdir(parents=True, exist_ok=True)
                target_path = target_dir / match_path.name
                if match_path.resolve() != target_path.resolve():
                    shutil.copy2(match_path, target_path)
                match_path = target_path
            relative = match_path.resolve().relative_to(folder.resolve()).as_posix()
            with db() as con:
                con.execute(
                    "UPDATE servers SET pack_file=?,pack_url='' WHERE id=?",
                    (relative, row["id"])
                )
            print(f"[D.Mine] Исправлен путь ZIP ресурспака для профиля {row['id'][:8]}: {relative}")
        except Exception as exc:
            print(f"[D.Mine] Не удалось проверить ZIP ресурспака профиля {row['id'][:8]}: {exc}")


def auto_start_configured_server() -> None:
    """One-click startup: validate the pack tunnel, then start Paper under D.Mine."""
    if os.environ.get("DMINE_AUTO_START_SERVER", "0") != "1":
        return
    time.sleep(3)
    row = get_server(None)
    if not row:
        print("[D.Mine] Автозапуск Paper пропущен: профиль сервера не найден.")
        return
    sid = str(row["id"])
    process_manager = manager(sid)
    if process_manager.running():
        print("[D.Mine] Paper уже запущен под управлением D.Mine.")
        return

    folder = server_dir(row)
    props = folder / "server.properties"
    port = 25565
    if props.is_file():
        for line in props.read_text(encoding="utf-8", errors="replace").splitlines():
            if line.strip().startswith("server-port="):
                try:
                    port = int(line.split("=", 1)[1].strip())
                except ValueError:
                    pass
                break
    try:
        with socket.create_connection(("127.0.0.1", port), timeout=0.6):
            print(f"[D.Mine] Автозапуск Paper пропущен: порт {port} уже занят. Не запускаю второй сервер.")
            return
    except OSError:
        pass

    has_pack = bool(row["pack_file"] and row["pack_token"])
    required = bool(row["pack_required"])
    if required and not has_pack:
        print("[D.Mine] Paper не запущен: обязательный ресурспак не настроен.")
        return

    website_url = ""
    if has_pack:
        try:
            pack_path = safe_child(folder, str(row["pack_file"]))
            if not pack_path.is_file():
                print("[D.Mine] Paper не запущен: ZIP ресурспака отсутствует.")
                return
            with pack_path.open("rb") as stream:
                actual_sha1 = hashlib.file_digest(stream, "sha1").hexdigest()
            expected_sha1 = str(row["pack_sha1"] or "").lower()
            if not expected_sha1 or not secrets.compare_digest(actual_sha1, expected_sha1):
                print("[D.Mine] Paper не запущен: SHA-1 ресурспака не совпадает.")
                return
            local_ok, local_error = _local_pack_host_check()
            if not local_ok:
                print("[D.Mine] Paper не запущен: локальный хост ZIP не работает: " + local_error)
                return
            tunnel_ok, tunnel_message, pack_url = start_pack_tunnel(sid)
            if not tunnel_ok or not pack_url:
                print("[D.Mine] Paper не запущен: " + tunnel_message)
                return
            public_ok, public_error = _head_check(pack_url, "application/zip")
            if not public_ok:
                print("[D.Mine] Paper не запущен: публичный ZIP не прошёл проверку: " + public_error)
                return
            parts = urlsplit(pack_url)
            website_url = f"{parts.scheme}://{parts.netloc}/site/{sid}/{row['pack_token']}"
            site_ok, site_error = _head_check(website_url, "text/html", attempts=4)
            if not site_ok:
                print("[D.Mine] Paper не запущен: страница ресурспака не прошла проверку: " + site_error)
                return
            prompt = str(row["pack_prompt"] or "Для игры на TerraMine необходимо принять ресурспак.").strip()[:240]
            old_props = props.read_text(encoding="utf-8", errors="replace") if props.exists() else None
            plugin_cfg = folder / "plugins" / "TerraMineCore" / "config.yml"
            old_plugin_cfg = plugin_cfg.read_text(encoding="utf-8", errors="replace") if plugin_cfg.exists() else None
            try:
                if not props.is_file():
                    print("[D.Mine] Paper не запущен: server.properties отсутствует.")
                    return
                _atomic_write_server_properties(props, {
                    "resource-pack": pack_url,
                    "resource-pack-sha1": actual_sha1,
                    "resource-pack-prompt": json.dumps({"text": prompt}, ensure_ascii=False, separators=(",", ":")),
                    "require-resource-pack": "true" if required else "false",
                })
                update_plugin_pack_config(folder, pack_url, actual_sha1, prompt, required, website_url)
                with db() as con:
                    con.execute("UPDATE servers SET pack_url=? WHERE id=?", (pack_url, sid))
            except Exception:
                try:
                    if old_props is not None:
                        props.write_text(old_props, encoding="utf-8")
                    if old_plugin_cfg is not None:
                        plugin_cfg.write_text(old_plugin_cfg, encoding="utf-8")
                except OSError:
                    pass
                raise
            print("[D.Mine] HTTPS-ресурспак проверен; новая ссылка применена к Paper и TerraMineCore.")
        except Exception as exc:
            print(f"[D.Mine] Автозапуск Paper остановлен проверкой ресурспака: {exc}")
            return

    ok, message = process_manager.start(row)
    print("[D.Mine] " + message)
    if ok and website_url:
        try:
            webbrowser.open_new_tab(website_url)
        except Exception:
            pass


init_db()
repair_pack_file_references()
STALE_QUICK_TUNNEL_URLS_CLEARED = clear_stale_quick_tunnel_urls()



# -------------------- Static website manager (TerraMine) --------------------
class _WebsiteAssetParser(HTMLParser):
    def __init__(self):
        super().__init__(convert_charrefs=True)
        self.refs: list[str] = []

    def handle_starttag(self, tag: str, attrs: list[tuple[str, str | None]]) -> None:
        for key, value in attrs:
            if key.lower() in {"src", "href", "poster"} and value:
                self.refs.append(value.strip())


def website_asset_health(site_dir: Path) -> dict[str, Any]:
    """Check local preview references so the D.Mine iframe can explain a blank/broken page."""
    missing: list[str] = []
    checked: set[str] = set()
    queue: list[tuple[Path, str]] = [(site_dir / "index.html", "index.html")]
    css_url = re.compile(r'''url\(\s*(['"]?)(.*?)\1\s*\)''', re.IGNORECASE)
    while queue and len(checked) < 500:
        source_file, rel_source = queue.pop(0)
        if not source_file.is_file():
            if rel_source not in missing:
                missing.append(rel_source)
            continue
        if source_file.suffix.lower() not in {".html", ".htm", ".css"}:
            continue
        try:
            body = source_file.read_text(encoding="utf-8", errors="replace")
        except OSError:
            missing.append(rel_source)
            continue
        if source_file.suffix.lower() in {".html", ".htm"}:
            parser = _WebsiteAssetParser()
            try:
                parser.feed(body)
                refs = parser.refs
            except Exception:
                refs = []
        else:
            refs = css_url.findall(body)
            refs = [item[1] for item in refs]
        for raw in refs:
            value = (raw or "").strip()
            if not value or value.startswith(("#", "//")):
                continue
            parsed = urllib.parse.urlsplit(value)
            if parsed.scheme.lower() in {"http", "https", "data", "mailto", "tel", "javascript"}:
                continue
            relative = urllib.parse.unquote(parsed.path).lstrip("/")
            if not relative:
                continue
            parent = Path(rel_source).parent
            candidate_rel = Path(os.path.normpath((parent / relative).as_posix())).as_posix()
            if candidate_rel in {"..", "."} or candidate_rel.startswith("../") or candidate_rel.startswith("/"):
                if candidate_rel not in missing:
                    missing.append(candidate_rel + " (unsafe path)")
                continue
            try:
                candidate = safe_child(site_dir, candidate_rel)
            except ValueError:
                if candidate_rel not in missing:
                    missing.append(candidate_rel + " (unsafe path)")
                continue
            if candidate_rel in checked:
                continue
            checked.add(candidate_rel)
            if not candidate.is_file():
                if candidate_rel not in missing:
                    missing.append(candidate_rel)
            elif candidate.suffix.lower() == ".css":
                queue.append((candidate, candidate_rel))
    return {
        "preview_ok": not missing,
        "checked_assets": len(checked),
        "missing_assets": missing[:20],
    }


def website_manifest(site_dir: Path) -> dict[str, Any]:
    manifest_path = site_dir / "site.json"
    try:
        data = json.loads(manifest_path.read_text(encoding="utf-8")) if manifest_path.is_file() else {}
    except (OSError, json.JSONDecodeError):
        data = {}
    files = [p for p in site_dir.rglob("*") if p.is_file() and not p.is_symlink()]
    total = sum(p.stat().st_size for p in files)
    slug = site_dir.name
    cfg = settings_all()
    return {
        "slug": slug,
        "name": str(data.get("display_name") or slug),
        "description": str(data.get("description") or ""),
        "payments_enabled": bool(data.get("payments_enabled", False)),
        "enabled": bool(settings_all().get(f"site_enabled_{slug}", False)),
        "files": len(files),
        "size": total,
        "active": cfg.get("active_site_slug", "terramine-store") == slug,
        "preview_url": f"/site-preview/{slug}/",
        "live_enabled": bool(cfg.get(f"site_enabled_{slug}", False)),
        "live_url": f"/site-live/{slug}/" if cfg.get(f"site_enabled_{slug}", False) else "",
        "public_url": cfg.get(f"netlify_url_{slug}", ""),
        **website_asset_health(site_dir),
    }


def website_dir(slug: str) -> Path:
    if not re.fullmatch(r"[a-z0-9-]{1,48}", slug or ""):
        raise ValueError("Недопустимое имя сайта.")
    path = safe_child(WEBSITES_ROOT, slug)
    if not path.is_dir() or not (path / "index.html").is_file():
        raise ValueError("Сайт не найден или в нём отсутствует index.html.")
    return path


@app.get("/api/sites")
@login_required
def api_sites():
    sites = []
    for path in sorted(WEBSITES_ROOT.iterdir()):
        if path.is_dir() and (path / "index.html").is_file():
            try:
                sites.append(website_manifest(path))
            except OSError:
                continue
    cfg = settings_all()
    return jsonify(
        sites=sites,
        active_site_slug=cfg.get("active_site_slug", "terramine-store"),
        netlify_token_configured=bool(cfg.get("netlify_token_enc")),
    )


@app.post("/api/sites/select")
@login_required
def api_sites_select():
    data = request.get_json(silent=True) or {}
    slug = str(data.get("slug", "")).strip()
    try:
        website_dir(slug)
    except ValueError as exc:
        return json_error(str(exc))
    set_settings({"active_site_slug": slug})
    return jsonify(ok=True, message="Сайт выбран активным в D.Mine.", active_site_slug=slug)


@app.post("/api/sites/toggle")
@login_required
def api_sites_toggle():
    data = request.get_json(silent=True) or {}
    slug = str(data.get("slug", "")).strip()
    enabled = data.get("enabled")
    if not isinstance(enabled, bool):
        return json_error("Поле enabled должно быть true или false.")
    try:
        website_dir(slug)
    except ValueError as exc:
        return json_error(str(exc))
    set_settings({f"site_enabled_{slug}": enabled})
    return jsonify(
        ok=True,
        enabled=enabled,
        url=f"/site-live/{slug}/" if enabled else "",
        message=("Локальный сайт включён." if enabled else "Локальный сайт выключен.")
    )


@app.get("/site-live/<slug>/")
def site_live_index(slug):
    try:
        root = website_dir(slug)
    except ValueError:
        abort(404)
    if not settings_all().get(f"site_enabled_{slug}", False):
        abort(404)
    return send_file(root / "index.html", conditional=True)


@app.get("/site-live/<slug>/<path:filename>")
def site_live_file(slug, filename):
    try:
        root = website_dir(slug)
        path = safe_child(root, filename)
    except ValueError:
        abort(404)
    if not settings_all().get(f"site_enabled_{slug}", False) or not path.is_file():
        abort(404)
    return send_file(path, conditional=True)


@app.post("/api/sites/netlify-token")
@login_required
def api_sites_save_netlify_token():
    data = request.get_json(silent=True) or {}
    token = str(data.get("token", "")).strip()
    if not token or len(token) < 20 or len(token) > 512 or any(ch.isspace() for ch in token):
        return json_error("Вставь корректный Netlify Personal Access Token.")
    encrypted = fernet().encrypt(token.encode("utf-8")).decode("ascii")
    set_settings({"netlify_token_enc": encrypted})
    return jsonify(ok=True, message="Netlify-токен сохранён локально в зашифрованном виде.")


@app.get("/api/sites/netlify-status")
@login_required
def api_sites_netlify_status():
    cfg = settings_all()
    active = cfg.get("active_site_slug", "terramine-store")
    return jsonify(
        token_configured=bool(cfg.get("netlify_token_enc")),
        site_id=cfg.get(f"netlify_site_id_{active}", ""),
        site_url=cfg.get(f"netlify_url_{active}", ""),
        active_site_slug=active,
    )


@app.get("/site-preview/<slug>/")
@login_required
def site_preview_index(slug):
    try:
        path = website_dir(slug) / "index.html"
    except ValueError:
        abort(404)
    return send_file(path, conditional=True)


@app.get("/site-preview/<slug>/<path:filename>")
@login_required
def site_preview_file(slug, filename):
    try:
        root = website_dir(slug)
        path = safe_child(root, filename)
    except ValueError:
        abort(404)
    if not path.is_file():
        abort(404)
    return send_file(path, conditional=True)


def netlify_api_call(method: str, url: str, token: str, body: bytes | None = None,
                     content_type: str = "application/json") -> dict[str, Any]:
    headers = {"Authorization": f"Bearer {token}", "Accept": "application/json"}
    if body is not None:
        headers["Content-Type"] = content_type
    req = urllib.request.Request(url, data=body, headers=headers, method=method)
    try:
        with urllib.request.urlopen(req, timeout=90) as response:
            raw = response.read()
    except urllib.error.HTTPError as exc:
        detail = exc.read().decode("utf-8", "replace")[:1200]
        raise RuntimeError(f"Netlify HTTP {exc.code}: {detail}") from exc
    except (urllib.error.URLError, TimeoutError) as exc:
        raise RuntimeError(f"Не удалось связаться с Netlify: {exc}") from exc
    if not raw:
        return {}
    try:
        return json.loads(raw.decode("utf-8"))
    except json.JSONDecodeError:
        return {"message": raw.decode("utf-8", "replace")[:500]}


@app.post("/api/sites/publish")
@login_required
def api_sites_publish():
    data = request.get_json(silent=True) or {}
    slug = str(data.get("slug") or settings_all().get("active_site_slug", "terramine-store")).strip()
    requested_name = str(data.get("site_name") or slug).strip().lower()
    if not re.fullmatch(r"[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?", requested_name):
        return json_error("Имя Netlify-сайта: только латиница, цифры и дефис; длина 2–63.")
    try:
        root = website_dir(slug)
    except ValueError as exc:
        return json_error(str(exc))
    cfg = settings_all()
    token = decrypt_secret(cfg.get("netlify_token_enc", ""))
    if not token:
        return json_error("Сначала сохрани Netlify Personal Access Token в настройках сайта.")
    archive = io.BytesIO()
    total = 0
    try:
        with zipfile.ZipFile(archive, "w", zipfile.ZIP_DEFLATED, compresslevel=6) as zf:
            for file in root.rglob("*"):
                if not file.is_file() or file.is_symlink():
                    continue
                relative = file.relative_to(root)
                if any(part in {".git", "__pycache__", "node_modules"} for part in relative.parts) or relative.name == "site.json":
                    continue
                size = file.stat().st_size
                total += size
                if total > 80 * 1024 * 1024:
                    return json_error("Сайт больше 80 МБ. Удали лишние файлы перед публикацией.")
                zf.write(file, relative.as_posix())
    except OSError as exc:
        return json_error(f"Не удалось собрать сайт: {exc}")
    archive.seek(0)
    site_id = cfg.get(f"netlify_site_id_{slug}", "")
    site_url = cfg.get(f"netlify_url_{slug}", "")
    try:
        if not site_id:
            created = netlify_api_call(
                "POST", "https://api.netlify.com/api/v1/sites", token,
                json.dumps({"name": requested_name}).encode("utf-8")
            )
            site_id = str(created.get("id", ""))
            site_url = str(created.get("ssl_url") or created.get("url") or "")
            if not site_id:
                raise RuntimeError("Netlify не вернул ID созданного сайта.")
            set_settings({f"netlify_site_id_{slug}": site_id, f"netlify_url_{slug}": site_url})
        deploy = netlify_api_call(
            "POST", f"https://api.netlify.com/api/v1/sites/{site_id}/deploys", token,
            archive.getvalue(), "application/zip"
        )
        deploy_url = str(deploy.get("deploy_ssl_url") or deploy.get("ssl_url") or site_url)
        if deploy_url:
            site_url = deploy_url
            set_settings({f"netlify_url_{slug}": site_url})
        return jsonify(ok=True, message="Сайт отправлен в Netlify. Публичный адрес появится после завершения сборки.",
                       site_id=site_id, url=site_url, deploy_id=deploy.get("id", ""))
    except RuntimeError as exc:
        return json_error(str(exc), 502)


if __name__ == "__main__":
    if STALE_QUICK_TUNNEL_URLS_CLEARED:
        print(f"[D.Mine] Удалено устаревших временных Cloudflare-ссылок: {STALE_QUICK_TUNNEL_URLS_CLEARED}")
    atexit.register(stop_all_pack_tunnels)
    threading.Thread(target=scheduler_loop, daemon=True, name="dmine-backup-scheduler").start()
    start_resource_pack_host()
    threading.Thread(target=auto_start_configured_server, daemon=True, name="dmine-one-click-server-start").start()
    print("\nD.Mine запущен локально: http://127.0.0.1:8000")
    print("Не публикуй веб-панель в Интернет и не меняй адрес 127.0.0.1 на 0.0.0.0.\n")
    app.run(host="127.0.0.1", port=8000, debug=False, threaded=True)
