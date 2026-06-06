from __future__ import annotations

from dataclasses import dataclass, field
from datetime import datetime
import html
import json
import os
from pathlib import Path
import shlex
import subprocess
import sys
import tempfile
import threading
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from typing import Any
from urllib.parse import parse_qs, unquote, urlparse
from uuid import uuid4

from .output import info, success
from .secure_config import (
    delete_env_setting,
    delete_github_access_token,
    github_token_status,
    import_env_settings,
    list_env_setting_versions,
    list_env_settings,
    load_env_setting,
    rollback_env_settings_version,
    render_env_settings_file,
    save_github_access_token,
    save_env_settings,
)


DEPLOY_UI_JS = Path(__file__).with_name("deploy_ui.js")
DEPLOY_UI_CSS = Path(__file__).with_name("deploy_ui.css")
DEPLOY_CONFIG_UI_JS = Path(__file__).with_name("deploy_config_ui.js")
BOOTSTRAP_CSS_URL = "https://cdn.jsdelivr.net/npm/bootstrap@5.3.8/dist/css/bootstrap.min.css"
BOOTSTRAP_CSS_INTEGRITY = "sha384-sRIl4kxILFvY47J16cr9ZwB07vP4J8+LH7qKQnuqkuIAvNWLzeN8tE5YBujZqJLB"


@dataclass
class DeployJob:
    id: str
    command: list[str]
    created_at: str
    operation: str
    operation_label: str
    target: str
    dry_run: bool
    status: str = "queued"
    return_code: int | None = None
    started_at: str | None = None
    finished_at: str | None = None
    pre_commands: list[list[str]] = field(default_factory=list)
    log_lines: list[str] = field(default_factory=list)
    cleanup_paths: list[Path] = field(default_factory=list)


class DeployJobStore:
    def __init__(self, repo_root: Path) -> None:
        self.repo_root = repo_root
        self._lock = threading.Lock()
        self._jobs: dict[str, DeployJob] = {}

    def start_job(
        self,
        *,
        operation: str,
        payload: dict[str, Any],
    ) -> DeployJob:
        prepared_payload = dict(payload)
        cleanup_paths: list[Path] = []
        try:
            uploaded_key_path = materialize_uploaded_ssh_key(prepared_payload)
            if uploaded_key_path is not None:
                cleanup_paths.append(uploaded_key_path)
                prepared_payload["sshKey"] = str(uploaded_key_path)
            pre_commands, env_cleanup_paths = build_attached_env_sync_commands(
                repo_root=self.repo_root,
                operation=operation,
                payload=prepared_payload,
            )
            cleanup_paths.extend(env_cleanup_paths)
            command = build_deploy_command(
                repo_root=self.repo_root,
                operation=operation,
                payload=prepared_payload,
            )
        except Exception:
            cleanup_job_paths(cleanup_paths)
            raise
        job = DeployJob(
            id=uuid4().hex[:12],
            command=command,
            created_at=datetime.now().isoformat(timespec="seconds"),
            operation=operation,
            operation_label=operation_label(operation, prepared_payload),
            target=format_job_target(prepared_payload),
            dry_run=_flag(prepared_payload, "dryRun"),
            pre_commands=pre_commands,
            cleanup_paths=cleanup_paths,
        )
        with self._lock:
            self._jobs[job.id] = job
        thread = threading.Thread(target=self._run_job, args=(job.id,), daemon=True)
        thread.start()
        return job

    def list_jobs(self) -> list[DeployJob]:
        with self._lock:
            return list(self._jobs.values())[::-1]

    def get_job(self, job_id: str) -> DeployJob | None:
        with self._lock:
            return self._jobs.get(job_id)

    def _append_line(self, job_id: str, line: str) -> None:
        with self._lock:
            job = self._jobs[job_id]
            job.log_lines.append(line.rstrip("\n"))
            if len(job.log_lines) > 1200:
                job.log_lines = job.log_lines[-1200:]

    def _set_status(self, job_id: str, status: str, return_code: int | None = None) -> None:
        with self._lock:
            job = self._jobs[job_id]
            job.status = status
            job.return_code = return_code
            if status == "running" and job.started_at is None:
                job.started_at = datetime.now().isoformat(timespec="seconds")
            if status in {"succeeded", "failed"}:
                job.finished_at = datetime.now().isoformat(timespec="seconds")

    def _run_job(self, job_id: str) -> None:
        job = self.get_job(job_id)
        if job is None:
            return
        self._set_status(job_id, "running")
        for command in job.pre_commands:
            return_code = self._run_command(job_id, command)
            if return_code != 0:
                self._set_status(job_id, "failed", return_code)
                cleanup_job_paths(job.cleanup_paths)
                return
        return_code = self._run_command(job_id, job.command)
        self._set_status(job_id, "succeeded" if return_code == 0 else "failed", return_code)
        cleanup_job_paths(job.cleanup_paths)

    def _run_command(self, job_id: str, command: list[str]) -> int:
        job = self.get_job(job_id)
        if job is None:
            return 127
        env = os.environ.copy()
        env["PYTHONUNBUFFERED"] = "1"
        try:
            process = subprocess.Popen(
                command,
                cwd=self.repo_root,
                env=env,
                stdout=subprocess.PIPE,
                stderr=subprocess.STDOUT,
                text=True,
                bufsize=1,
            )
        except OSError as exc:
            self._append_line(job_id, f"Failed to start deploy: {exc}")
            return 127

        assert process.stdout is not None
        for line in process.stdout:
            self._append_line(job_id, line)
        return process.wait()


def _base_command(repo_root: Path, deploy_command: str) -> list[str]:
    return [sys.executable, "-m", "kakeibo_ops", "--repo-root", str(repo_root), "deploy", deploy_command]


def _value(payload: dict[str, Any], key: str, default: str = "") -> str:
    value = payload.get(key)
    if value is None:
        return default
    return str(value).strip()


def _flag(payload: dict[str, Any], key: str) -> bool:
    return payload.get(key) is True


def operation_label(operation: str, payload: dict[str, Any] | None = None) -> str:
    if operation == "bootstrap-vm":
        return "Bootstrap VM"
    if operation == "update-vm":
        scope = _value(payload or {}, "scope", "all")
        return "Update VM (OCR only)" if scope == "ocr-only" else "Update VM (ALL)"
    return operation


def format_job_target(payload: dict[str, Any]) -> str:
    user = _value(payload, "remoteUser") or os.environ.get("REMOTE_USER", "")
    host = _value(payload, "remoteHost") or os.environ.get("REMOTE_HOST", "")
    if user and host:
        return f"{user}@{host}"
    return host or "Target not set"


def format_duration(started_at: str | None, finished_at: str | None) -> str | None:
    if not started_at:
        return None
    try:
        start = datetime.fromisoformat(started_at)
        end = datetime.fromisoformat(finished_at) if finished_at else datetime.now()
    except ValueError:
        return None
    seconds = max(0, int((end - start).total_seconds()))
    if seconds < 60:
        return f"{seconds}s"
    minutes, rest = divmod(seconds, 60)
    return f"{minutes}m {rest}s"


def _append_option(command: list[str], option: str, value: str) -> None:
    if value:
        command.extend([option, value])


def _append_common_remote_options(command: list[str], payload: dict[str, Any]) -> None:
    _append_option(command, "--remote-user", _value(payload, "remoteUser"))
    _append_option(command, "--remote-host", _value(payload, "remoteHost"))
    _append_option(command, "--ssh-key", _value(payload, "sshKey"))


def materialize_uploaded_ssh_key(payload: dict[str, Any]) -> Path | None:
    content = payload.get("sshKeyFileContent")
    if not isinstance(content, str) or not content.strip():
        return None
    safe_name = Path(_value(payload, "sshKeyFileName", "ssh-key")).name or "ssh-key"
    with tempfile.NamedTemporaryFile(
        mode="w",
        encoding="utf-8",
        prefix="kakeibo-deploy-key-",
        suffix=f"-{safe_name}",
        delete=False,
    ) as key_file:
        key_file.write(content)
        if not content.endswith("\n"):
            key_file.write("\n")
        key_path = Path(key_file.name)
    os.chmod(key_path, 0o600)
    return key_path


def materialize_uploaded_text_file(
    payload: dict[str, Any],
    *,
    content_key: str,
    filename_key: str,
    default_name: str,
) -> Path | None:
    content = payload.get(content_key)
    if not isinstance(content, str) or not content.strip():
        return None
    safe_name = Path(_value(payload, filename_key, default_name)).name or default_name
    with tempfile.NamedTemporaryFile(
        mode="w",
        encoding="utf-8",
        prefix="kakeibo-deploy-upload-",
        suffix=f"-{safe_name}",
        delete=False,
    ) as upload_file:
        upload_file.write(content)
        if not content.endswith("\n"):
            upload_file.write("\n")
        return Path(upload_file.name)


def build_attached_env_sync_commands(
    *,
    repo_root: Path,
    operation: str,
    payload: dict[str, Any],
) -> tuple[list[list[str]], list[Path]]:
    if operation != "update-vm":
        return [], []
    remote_dir = _value(payload, "remoteDir")
    remote_user = _value(payload, "remoteUser") or os.environ.get("REMOTE_USER", "")
    remote_host = _value(payload, "remoteHost") or os.environ.get("REMOTE_HOST", "")
    if not remote_dir:
        return [], []

    cleanup_paths: list[Path] = []
    commands: list[list[str]] = []
    if _flag(payload, "updateEnvFromConfig"):
        payload = dict(payload)
        payload["secretsEnvContent"] = render_env_settings_file()
    uploaded_files = [
        ("envFileContent", "envFileName", "prod.env"),
        ("secretsEnvContent", "secretsEnvName", ".env.prod"),
    ]
    for content_key, filename_key, default_name in uploaded_files:
        uploaded_path = materialize_uploaded_text_file(
            payload,
            content_key=content_key,
            filename_key=filename_key,
            default_name=default_name,
        )
        if uploaded_path is None:
            continue
        if not remote_user or not remote_host:
            cleanup_job_paths([uploaded_path])
            raise ValueError("Remote user and host are required when attaching env files.")
        cleanup_paths.append(uploaded_path)
        if not commands:
            commands.append(
                build_prepare_remote_dir_command(
                    remote_dir=remote_dir,
                    remote_user=remote_user,
                    remote_host=remote_host,
                    ssh_key=_value(payload, "sshKey"),
                    use_sudo=_flag(payload, "sudo"),
                    dry_run=_flag(payload, "dryRun"),
                )
            )
        remote_name = Path(_value(payload, filename_key, default_name)).name or default_name
        commands.append(
            build_sync_file_command(
                local_file=uploaded_path,
                remote_dir=remote_dir,
                remote_name=remote_name,
                remote_user=remote_user,
                remote_host=remote_host,
                ssh_key=_value(payload, "sshKey"),
                dry_run=_flag(payload, "dryRun"),
            )
        )
    return commands, cleanup_paths


def build_prepare_remote_dir_command(
    *,
    remote_dir: str,
    remote_user: str,
    remote_host: str,
    ssh_key: str,
    use_sudo: bool,
    dry_run: bool,
) -> list[str]:
    remote_dir_quoted = shlex.quote(remote_dir.rstrip("/"))
    remote_command = f"mkdir -p {remote_dir_quoted}"
    if use_sudo:
        remote_command = (
            f"sudo mkdir -p {remote_dir_quoted} && "
            f"sudo chown -R \"$(id -un):$(id -gn)\" {remote_dir_quoted}"
        )
    command = ["ssh", "-o", "StrictHostKeyChecking=accept-new"]
    if ssh_key:
        command.extend(["-i", ssh_key])
    command.extend([f"{remote_user}@{remote_host}", remote_command])
    if dry_run:
        return [sys.executable, "-c", f"print({json.dumps('[dry-run] ' + ' '.join(command))})"]
    return command


def build_sync_file_command(
    *,
    local_file: Path,
    remote_dir: str,
    remote_name: str,
    remote_user: str,
    remote_host: str,
    ssh_key: str,
    dry_run: bool,
) -> list[str]:
    ssh_command = "ssh -o StrictHostKeyChecking=accept-new"
    if ssh_key:
        ssh_command += f" -i {shlex.quote(ssh_key)}"
    command = ["rsync", "-az", "-e", ssh_command]
    if dry_run:
        command.extend(["--dry-run", "--itemize-changes"])
    remote_target = f"{remote_user}@{remote_host}:{shlex.quote(remote_dir.rstrip('/') + '/' + remote_name)}"
    command.extend([str(local_file), remote_target])
    return command


def cleanup_job_paths(paths: list[Path]) -> None:
    for path in paths:
        try:
            path.unlink(missing_ok=True)
        except OSError:
            pass


def build_deploy_command(*, repo_root: Path, operation: str, payload: dict[str, Any]) -> list[str]:
    if operation == "bootstrap-vm":
        command = _base_command(repo_root, "bootstrap-vm")
        _append_common_remote_options(command, payload)
        if _flag(payload, "dryRun"):
            command.append("--dry-run")
        return command
    if operation == "update-vm":
        command = _base_command(repo_root, "update-vm")
        _append_option(command, "--scope", _value(payload, "scope", "all"))
        _append_option(command, "--remote-dir", _value(payload, "remoteDir"))
        _append_option(command, "--env-file-name", _value(payload, "envFileName"))
        _append_option(command, "--secrets-env-name", _value(payload, "secretsEnvName"))
        _append_common_remote_options(command, payload)
        if _flag(payload, "sudo"):
            command.append("--sudo")
        if _flag(payload, "dryRun"):
            command.append("--dry-run")
        return command
    raise ValueError(f"Unsupported deploy operation: {operation}")


def serve_deploy_ui(*, repo_root: Path, host: str, port: int) -> int:
    store = DeployJobStore(repo_root=repo_root)
    handler = _make_handler(store=store, repo_root=repo_root)
    server = ThreadingHTTPServer((host, port), handler)
    url = f"http://{host}:{port}"
    info(f"Deploy UI listening on {url}")
    info("Press Ctrl+C to stop.")
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        print()
    finally:
        server.server_close()
    success("Deploy UI stopped.")
    return 0


def _make_handler(*, store: DeployJobStore, repo_root: Path):
    class DeployUiHandler(BaseHTTPRequestHandler):
        def do_GET(self) -> None:
            parsed = urlparse(self.path)
            if parsed.path in {"/", "/home"}:
                self._send_html(render_page(repo_root=repo_root))
                return
            if parsed.path == "/manual":
                self._send_html(render_manual_page(repo_root=repo_root))
                return
            if parsed.path == "/config":
                self._send_html(render_config_page(repo_root=repo_root))
                return
            if parsed.path == "/static/deploy-ui.js":
                self._send_js(DEPLOY_UI_JS.read_text(encoding="utf-8"))
                return
            if parsed.path == "/static/deploy-config-ui.js":
                self._send_js(DEPLOY_CONFIG_UI_JS.read_text(encoding="utf-8"))
                return
            if parsed.path == "/static/deploy-ui.css":
                self._send_css(DEPLOY_UI_CSS.read_text(encoding="utf-8"))
                return
            if parsed.path == "/api/config":
                self._send_json(
                    {
                        "githubToken": serialize_github_token_status(),
                        "envSettings": serialize_env_settings(),
                        "envVersions": serialize_env_versions(),
                    }
                )
                return
            if parsed.path == "/api/config/env-setting-versions":
                self._send_json({"envVersions": serialize_env_versions()})
                return
            if parsed.path.startswith("/api/config/env-settings/"):
                key = unquote(parsed.path.rsplit("/", maxsplit=1)[-1])
                try:
                    value = load_env_setting(key)
                except Exception as exc:
                    self._send_json({"error": str(exc)}, status=400)
                    return
                if value is None:
                    self._send_json({"error": "Setting not found."}, status=404)
                    return
                self._send_json({"key": key, "value": value})
                return
            if parsed.path == "/api/jobs":
                self._send_json({"jobs": [serialize_job(job, include_logs=False) for job in store.list_jobs()]})
                return
            if parsed.path.startswith("/api/jobs/"):
                job_id = parsed.path.rsplit("/", maxsplit=1)[-1]
                job = store.get_job(job_id)
                if job is None:
                    self._send_json({"error": "Job not found."}, status=404)
                    return
                self._send_json(serialize_job(job, include_logs=True))
                return
            self.send_error(404)

        def do_POST(self) -> None:
            parsed = urlparse(self.path)
            if parsed.path == "/api/config/github-token":
                payload = self._read_payload()
                try:
                    status = save_github_access_token(str(payload.get("token") or ""))
                except Exception as exc:
                    self._send_json({"error": str(exc)}, status=400)
                    return
                self._send_json({"githubToken": serialize_github_token_status(status)}, status=201)
                return
            if parsed.path == "/api/config/env-settings":
                payload = self._read_payload()
                try:
                    imported = import_env_settings(
                        str(payload.get("content") or ""),
                        source=str(payload.get("filename") or ".env"),
                    )
                except Exception as exc:
                    self._send_json({"error": str(exc)}, status=400)
                    return
                self._send_json(
                    {
                        "imported": len(imported),
                        "envSettings": serialize_env_settings(),
                        "envVersions": serialize_env_versions(),
                    },
                    status=201,
                )
                return
            if parsed.path == "/api/config/env-setting-versions/rollback":
                payload = self._read_payload()
                try:
                    rollback_env_settings_version(int(payload.get("versionId") or 0))
                except Exception as exc:
                    self._send_json({"error": str(exc)}, status=400)
                    return
                self._send_json(
                    {
                        "envSettings": serialize_env_settings(),
                        "envVersions": serialize_env_versions(),
                    }
                )
                return
            if parsed.path != "/api/deploy":
                self.send_error(404)
                return
            payload = self._read_payload()
            try:
                job = store.start_job(
                    operation=str(payload.get("operation") or "update-vm"),
                    payload=payload,
                )
            except Exception as exc:
                self._send_json({"error": str(exc)}, status=400)
                return
            self._send_json(serialize_job(job, include_logs=True), status=201)

        def do_PUT(self) -> None:
            parsed = urlparse(self.path)
            if not parsed.path.startswith("/api/config/env-settings/"):
                self.send_error(404)
                return
            key = unquote(parsed.path.rsplit("/", maxsplit=1)[-1])
            payload = self._read_payload()
            try:
                save_env_settings({key: str(payload.get("value") or "")}, source="manual")
            except Exception as exc:
                self._send_json({"error": str(exc)}, status=400)
                return
            self._send_json({"envSettings": serialize_env_settings(), "envVersions": serialize_env_versions()})

        def do_DELETE(self) -> None:
            parsed = urlparse(self.path)
            if parsed.path == "/api/config/github-token":
                delete_github_access_token()
                self._send_json({"githubToken": serialize_github_token_status()})
                return
            if parsed.path.startswith("/api/config/env-settings/"):
                key = unquote(parsed.path.rsplit("/", maxsplit=1)[-1])
                try:
                    delete_env_setting(key)
                except Exception as exc:
                    self._send_json({"error": str(exc)}, status=400)
                    return
                self._send_json({"envSettings": serialize_env_settings(), "envVersions": serialize_env_versions()})
                return
            self.send_error(404)

        def log_message(self, format: str, *args: Any) -> None:
            return

        def _read_payload(self) -> dict[str, Any]:
            length = int(self.headers.get("Content-Length", "0"))
            raw = self.rfile.read(length).decode("utf-8") if length else ""
            content_type = self.headers.get("Content-Type", "")
            if "application/json" in content_type:
                return json.loads(raw or "{}")
            parsed = parse_qs(raw)
            return {key: values[-1] if values else "" for key, values in parsed.items()}

        def _send_html(self, content: str, status: int = 200) -> None:
            body = content.encode("utf-8")
            self.send_response(status)
            self.send_header("Content-Type", "text/html; charset=utf-8")
            self.send_header("Content-Length", str(len(body)))
            self.end_headers()
            self.wfile.write(body)

        def _send_json(self, payload: dict[str, Any], status: int = 200) -> None:
            body = json.dumps(payload).encode("utf-8")
            self.send_response(status)
            self.send_header("Content-Type", "application/json")
            self.send_header("Content-Length", str(len(body)))
            self.end_headers()
            self.wfile.write(body)

        def _send_js(self, content: str, status: int = 200) -> None:
            body = content.encode("utf-8")
            self.send_response(status)
            self.send_header("Content-Type", "text/javascript; charset=utf-8")
            self.send_header("Content-Length", str(len(body)))
            self.end_headers()
            self.wfile.write(body)

        def _send_css(self, content: str, status: int = 200) -> None:
            body = content.encode("utf-8")
            self.send_response(status)
            self.send_header("Content-Type", "text/css; charset=utf-8")
            self.send_header("Content-Length", str(len(body)))
            self.end_headers()
            self.wfile.write(body)

    return DeployUiHandler


def serialize_job(job: DeployJob, *, include_logs: bool) -> dict[str, Any]:
    payload: dict[str, Any] = {
        "id": job.id,
        "createdAt": job.created_at,
        "startedAt": job.started_at,
        "finishedAt": job.finished_at,
        "duration": format_duration(job.started_at, job.finished_at),
        "operation": job.operation,
        "operationLabel": job.operation_label,
        "target": job.target,
        "dryRun": job.dry_run,
        "status": job.status,
        "returnCode": job.return_code,
        "command": job.command,
        "commands": [*job.pre_commands, job.command],
    }
    if include_logs:
        payload["logs"] = "\n".join(job.log_lines)
    return payload


def serialize_github_token_status(status: Any | None = None) -> dict[str, Any]:
    token_status = status or github_token_status()
    return {
        "configured": token_status.configured,
        "last4": token_status.last4,
        "updatedAt": token_status.updated_at,
    }


def serialize_env_settings() -> list[dict[str, Any]]:
    return [
        {
            "key": setting.key,
            "configured": setting.configured,
            "value": load_env_setting(setting.key) or "",
            "updatedAt": setting.updated_at,
        }
        for setting in list_env_settings()
    ]


def serialize_env_versions() -> list[dict[str, Any]]:
    return [
        {
            "id": version.id,
            "name": version.name,
            "createdAt": version.created_at,
        }
        for version in list_env_setting_versions()
    ]


def render_nav(*, active: str) -> str:
    home_class = "side-link active" if active == "home" else "side-link"
    manual_class = "side-link active" if active == "manual" else "side-link"
    config_class = "side-link active" if active == "config" else "side-link"
    return f"""
        <nav class="side-nav" aria-label="Deploy UI navigation">
          <a href="/home" class="{home_class}"><span class="side-icon">⌂</span> Home</a>
          <a href="/manual" class="{manual_class}"><span class="side-icon">?</span> Manual</a>
          <a href="/config" class="{config_class}"><span class="side-icon">*</span> Config</a>
        </nav>"""


def render_stylesheets() -> str:
    return f"""
  <link href="{BOOTSTRAP_CSS_URL}" rel="stylesheet" integrity="{BOOTSTRAP_CSS_INTEGRITY}" crossorigin="anonymous">
  <link rel="stylesheet" href="/static/deploy-ui.css">"""


def render_app_header(*, repo_root: Path) -> str:
    safe_repo = html.escape(str(repo_root))
    return f"""
  <header class="app-header">
    <a class="brand" href="/home" aria-label="Kakeibo Deploy Home">
      <span class="brand-mark">K</span>
      <span class="brand-text">Kakeibo Deploy</span>
    </a>
    <div class="header-search" aria-label="Repo root">
      <span class="search-icon">⌕</span>
      <code>{safe_repo}</code>
    </div>
    <div class="header-user">Operator</div>
  </header>"""


def render_breadcrumb(*, current: str) -> str:
    safe_current = html.escape(current)
    return f"""
  <div class="breadcrumb-bar" aria-label="Breadcrumb">
    <a href="/home">Dashboard</a>
    <span>›</span>
    <span>Kakeibo Deploy</span>
    <span>›</span>
    <strong>{safe_current}</strong>
  </div>"""


def render_sidebar(*, active: str, include_jobs: bool) -> str:
    jobs = ""
    if include_jobs:
        jobs = """
      <section class="sidebar-section">
        <div class="sidebar-heading">
          <h2>Job History</h2>
          <button class="history-refresh" type="button" id="refresh">refresh</button>
        </div>
        <div id="jobs" class="jobs"><div class="empty">No deploy jobs yet.</div></div>
      </section>"""
    return f"""
    <aside class="sidebar">
{render_nav(active=active)}
{jobs}
    </aside>"""


def render_page(*, repo_root: Path) -> str:
    return f"""<!doctype html>
<html lang="en">
<head>
  <meta charset="utf-8">
  <meta name="viewport" content="width=device-width, initial-scale=1">
  <title>Kakeibo Deploy</title>
{render_stylesheets()}
</head>
<body>
{render_app_header(repo_root=repo_root)}
{render_breadcrumb(current="Home")}
  <div class="app-shell">
{render_sidebar(active="home", include_jobs=True)}
    <main class="content">
      <header class="page-header">
        <h1>Deploy Console</h1>
        <p>Pull GHCR images already published by GitHub Actions and restart VM stacks. The CLI remains available for basic fallback.</p>
      </header>
      <form id="deploy-form">
        <div class="deploy-grid">
          <section class="panel card card-body" aria-labelledby="operation-heading">
            <h2 id="operation-heading"><span class="step-number">1</span> Update VM</h2>
          <input id="operation" name="operation" type="hidden" value="update-vm">
          <p class="field-hint">Choose which stack to update. The tool pulls already-built GHCR images and restarts compose services.</p>
          <div class="scope-options" aria-label="Update scope">
            <label class="scope-option selected">
              <input class="form-check-input" id="scopeAll" name="scopeAll" type="checkbox" checked>
              <span>
                <strong>ALL</strong>
                <small>Update the main VM stack</small>
              </span>
            </label>
            <label class="scope-option">
              <input class="form-check-input" id="scopeOcrOnly" name="scopeOcrOnly" type="checkbox">
              <span>
                <strong>OCR only</strong>
                <small>Update only the OCR stack</small>
              </span>
            </label>
          </div>
          </section>
          <section class="panel card card-body" aria-labelledby="remote-vm-heading">
            <h2 id="remote-vm-heading"><span class="step-number">2</span> Remote VM</h2>
            <label for="remoteUser">SSH user</label>
            <input class="form-control" id="remoteUser" name="remoteUser" type="text" placeholder="ubuntu, opc, or deploy" autocomplete="username">
            <label for="remoteHost">Host</label>
            <input class="form-control" id="remoteHost" name="remoteHost" type="text" placeholder="VM host or IP" autocomplete="off">
            <label class="field" data-field="remoteDir" for="remoteDir">Deploy directory</label>
            <input class="field form-control" data-field="remoteDir" id="remoteDir" name="remoteDir" type="text" placeholder="/opt/kakeibo">
            <div class="attachment-field">
              <div class="attachment-label-row">
                <label for="sshKeyFile">SSH key</label>
                <span class="required-marker" aria-label="Usually required">*</span>
                <button class="help-inline" type="button" title="Attach a private key file, or leave empty to use SSH agent/env from the terminal.">?</button>
              </div>
              <p class="field-hint">Attach a private key for this run, or leave empty to use SSH agent/env from the terminal.</p>
              <div class="file-picker compact">
              <label class="file-button btn btn-outline-primary" for="sshKeyFile">Attach file</label>
              <input id="sshKeyFile" name="sshKeyFile" type="file" accept=".pem,.key,.pub,.txt">
              </div>
              <div id="sshKeyFileName" class="file-state" aria-live="polite"></div>
            </div>
          </section>
          <section class="panel card card-body field" data-field="envFiles" aria-labelledby="environment-files-heading">
            <h2 id="environment-files-heading"><span class="step-number">3</span> Environment config</h2>
            <label class="check env-config-check"><input class="form-check-input" id="updateEnvFromConfig" name="updateEnvFromConfig" type="checkbox"> <span>Update .env from Config page settings</span></label>
            <p class="field-hint">When enabled, deploy generates the remote secrets env file from SQLite settings imported on the Config page.</p>
          </section>
          <div class="run-bar panel card card-body">
            <div class="run-summary" aria-live="polite">
              <h2><span class="step-number">4</span> Review and run</h2>
              <dl>
                <div><dt>Target</dt><dd id="summary-target">Not set</dd></div>
                <div><dt>Directory</dt><dd id="summary-dir">Not set</dd></div>
                <div><dt>Operation</dt><dd id="summary-operation">Update VM - ALL</dd></div>
                <div><dt>Mode</dt><dd id="summary-mode">Dry run</dd></div>
              </dl>
              <p id="run-warning" class="run-warning" hidden>This will restart services on the selected VM.</p>
            </div>
            <div class="run-options">
              <label class="check dry-run-check"><input class="form-check-input" id="dryRun" name="dryRun" type="checkbox" checked> <span>Dry run - preview commands only, no changes</span></label>
              <label class="check field" data-field="sudo"><input class="form-check-input" id="sudo" name="sudo" type="checkbox"> Run with sudo</label>
            </div>
            <div class="actions">
              <button class="btn btn-primary" id="run-button" type="submit">Preview commands</button>
              <button class="btn btn-outline-secondary" type="button" id="refresh-log">Refresh</button>
            </div>
          </div>
        </div>
      </form>
      <section class="panel card card-body log-section">
        <div class="log-header">
          <div>
            <h2>Log</h2>
            <div class="log-meta">
              <span>Status: <strong id="log-status">Idle</strong></span>
              <span>Started: <strong id="log-started">-</strong></span>
              <span>Duration: <strong id="log-duration">-</strong></span>
            </div>
          </div>
          <button class="btn btn-outline-secondary btn-sm" type="button" id="copy-log">Copy log</button>
        </div>
        <pre id="log">Select or start a deploy job.</pre>
      </section>
    </main>
  </div>
  <script src="/static/deploy-ui.js"></script>
</body>
</html>"""


def render_manual_page(*, repo_root: Path) -> str:
    return f"""<!doctype html>
<html lang="vi">
<head>
  <meta charset="utf-8">
  <meta name="viewport" content="width=device-width, initial-scale=1">
  <title>Kakeibo Deploy Manual</title>
{render_stylesheets()}
</head>
<body>
{render_app_header(repo_root=repo_root)}
{render_breadcrumb(current="Manual")}
  <div class="app-shell">
{render_sidebar(active="manual", include_jobs=False)}
    <main class="content">
      <header class="page-header">
        <h1>Deploy Manual</h1>
        <p>Tổng hợp nghiệp vụ deploy tool và quản lý VM cho operator.</p>
      </header>

    <div class="stack">
      <section class="panel card card-body">
        <h2>Mục tiêu nghiệp vụ</h2>
        <p>GitHub Actions chịu trách nhiệm build và publish container images lên GitHub Packages/GHCR. Deploy UI chỉ còn phục vụ phần vận hành VM: bootstrap khi cần, pull image đã publish về VM, và restart stack. CLI/TUI cơ bản vẫn giữ nguyên để chạy nhanh, script hóa hoặc fallback khi browser không tiện dùng.</p>
      </section>

      <div class="manual-grid">
        <section class="panel card card-body">
          <h2>Các đối tượng quản lý</h2>
          <ul class="list">
            <li><strong>Main VM</strong>: chạy backend, frontend, database-adjacent compose assets và file môi trường <code>.env.prod</code>.</li>
            <li><strong>OCR VM</strong>: chạy OCR service riêng, dùng <code>ocr.release.env</code> và secret env ổn định <code>ocr.env</code>.</li>
            <li><strong>GHCR/GitHub Packages</strong>: nơi lưu image đã được GitHub Actions build và publish.</li>
            <li><strong>Remote VM</strong>: SSH user, host, SSH key attachment, deploy directory, và sudo mode được nhập trực tiếp trong UI hoặc CLI.</li>
          </ul>
        </section>

        <section class="panel card card-body">
          <h2>File nguồn quan trọng</h2>
          <ul class="list">
            <li><code>.env.prod</code>: secret và runtime env ổn định của main app.</li>
            <li><code>ocr-service/deploy/ocr.env</code>: secret/runtime env ổn định của OCR.</li>
            <li><code>prod.env</code> và <code>ocr.release.env</code> trên VM: file release env đang được remote compose dùng để chọn image tag.</li>
            <li><code>docker-compose.prod.yml</code> và <code>ocr-service/deploy/docker-compose.vm.yml</code>: compose assets đã được chuẩn bị trên VM.</li>
          </ul>
        </section>
      </div>

      <section class="panel card card-body">
        <h2>Luồng deploy hiện tại</h2>
        <ol class="list">
          <li>GitHub Actions publish image lên GHCR khi push/tag/workflow dispatch chạy thành công.</li>
          <li>Operator chọn scope <strong>ALL</strong> hoặc <strong>OCR only</strong> trong Web UI.</li>
          <li>Deploy tool SSH vào VM và chạy remote compose pull/up theo release env hiện có trên VM.</li>
          <li>Bootstrap VM chỉ còn là CLI fallback khi VM mới hoặc thiếu Docker/Compose/runtime dependency.</li>
        </ol>
      </section>

      <div class="manual-grid">
        <section class="panel card card-body">
          <h2>Quy trình thao tác trên UI</h2>
          <ol class="list">
            <li>Mở UI bằng <code>PYTHONPATH=tools/src python3 -m kakeibo_ops deploy ui</code>.</li>
            <li>Ở Home, chọn scope update: <strong>ALL</strong> hoặc <strong>OCR only</strong>.</li>
            <li>Giữ <strong>Dry run</strong> bật để kiểm tra command/preflight trước khi chạy thật.</li>
            <li>Nhập remote dir và remote host; attach env files hoặc SSH key khi cần refresh file trên VM.</li>
            <li>Khi dry-run ổn, bỏ chọn <strong>Dry run</strong> và chạy deploy thật.</li>
            <li>Theo dõi panel Job và Log cho đến khi status là <code>succeeded</code> hoặc <code>failed</code>.</li>
          </ol>
        </section>

        <section class="panel card card-body">
          <h2>Quản lý VM</h2>
          <ul class="list">
            <li>Dùng <code>deploy bootstrap-vm</code> để chuẩn hóa VM Ubuntu/Debian trước hoặc khi VM mới được tạo.</li>
            <li>Nếu SSH user không ghi được vào <code>/opt</code>, bật <strong>Run with sudo</strong> trong UI hoặc dùng flag <code>--sudo</code> ở CLI fallback.</li>
            <li>Nếu không attach SSH key, terminal đang chạy UI cần có SSH agent hoặc biến môi trường <code>SSH_KEY</code>.</li>
            <li>Remote dir mặc định: main <code>/opt/kakeibo</code>, OCR <code>/opt/kakeibo-ocr</code>.</li>
            <li>Tool chỉ cập nhật env file đính kèm khi operator cần refresh; không build lại source trên VM.</li>
          </ul>
        </section>
      </div>

      <div class="manual-grid">
        <section class="panel card card-body">
          <h2>Checklist trước deploy thật</h2>
          <ul class="list">
            <li>GitHub Actions publish workflow đã chạy thành công và GHCR có tag cần deploy.</li>
            <li>Remote release env trên VM đang trỏ tới tag/image mong muốn.</li>
            <li><code>.env.prod</code> và <code>ocr.env</code> trên VM không thiếu secret bắt buộc.</li>
            <li>Remote VM có quyền pull từ GHCR nếu package là private.</li>
            <li>SSH từ máy operator vào cả Main VM và OCR VM thành công.</li>
            <li>Dry-run không báo lỗi trước khi bỏ chọn Dry run.</li>
          </ul>
        </section>

        <section class="panel card card-body">
          <h2>Fallback CLI</h2>
          <ul class="list">
            <li>Main update: <code>deploy update-vm --scope all --remote-dir /opt/kakeibo</code>.</li>
            <li>OCR update: <code>deploy update-vm --scope ocr-only --remote-dir /opt/kakeibo-ocr</code>.</li>
            <li>Bootstrap VM: <code>deploy bootstrap-vm --remote-user ubuntu --remote-host &lt;ip&gt;</code>.</li>
            <li>Build/publish image không còn nằm trong deploy tool; GitHub Actions và GHCR chịu trách nhiệm phần đó.</li>
          </ul>
        </section>
      </div>

      <section class="callout">
        <strong>Lưu ý an toàn:</strong> UI bind mặc định ở <code>127.0.0.1</code> vì deploy có quyền truy cập SSH key, registry auth và secret env cục bộ. Không bind ra public network nếu chưa có lớp bảo vệ riêng.
      </section>
    </div>
    </main>
  </div>
</body>
</html>"""


def render_config_page(*, repo_root: Path) -> str:
    return f"""<!doctype html>
<html lang="en">
<head>
  <meta charset="utf-8">
  <meta name="viewport" content="width=device-width, initial-scale=1">
  <title>Kakeibo Deploy Config</title>
{render_stylesheets()}
</head>
<body>
{render_app_header(repo_root=repo_root)}
{render_breadcrumb(current="Config")}
  <div class="app-shell">
{render_sidebar(active="config", include_jobs=False)}
    <main class="content config-content">
      <header class="page-header">
        <h1>Deploy Config</h1>
        <p>Store local operator settings used by deploy workflows.</p>
      </header>

      <section class="panel card card-body config-panel">
        <h2>GitHub access token</h2>
        <p class="field-hint">Stored in local SQLite and encrypted with a local Fernet key. The token value is never rendered back to the browser.</p>
        <div class="config-status" id="github-token-status">Loading token status...</div>
        <form id="github-token-form">
          <label for="githubToken">Access token</label>
          <input class="form-control" id="githubToken" name="githubToken" type="password" autocomplete="off" placeholder="github_pat_...">
          <div class="actions config-actions">
            <button class="btn btn-primary" type="submit">Save token</button>
            <button class="btn btn-outline-danger" type="button" id="delete-github-token">Delete token</button>
          </div>
        </form>
        <div id="config-message" class="config-message" aria-live="polite"></div>
      </section>

      <section class="panel card card-body config-panel">
        <h2>VM .env settings</h2>
        <p class="field-hint">Import a VM .env file. Each key:value pair is stored in local SQLite with encrypted values; docker-compose files are intentionally not remembered here.</p>
        <form id="env-settings-form">
          <div class="file-picker compact">
            <label class="file-button btn btn-outline-primary" for="envSettingsFile">Import .env</label>
            <input id="envSettingsFile" name="envSettingsFile" type="file" accept=".env,.txt">
          </div>
          <div id="env-settings-file-name" class="file-state" aria-live="polite"></div>
          <div class="actions config-actions">
            <button class="btn btn-primary" type="submit">Save imported settings</button>
          </div>
        </form>
        <label for="env-settings-filter">Filter param</label>
        <input class="form-control" id="env-settings-filter" name="env-settings-filter" type="search" placeholder="DB_URL, JWT_SECRET, RECEIPT_OCR_...">
        <div class="config-version-row">
          <label for="env-version-select">Rollback version</label>
          <div class="config-version-controls">
            <select class="form-control" id="env-version-select" name="env-version-select"></select>
            <button class="btn btn-outline-secondary" type="button" id="env-version-rollback">Rollback</button>
          </div>
          <p class="field-hint">The latest 20 config versions are kept locally. Version names use YYYY_MM_DD_HH_MM_SS.</p>
        </div>
        <div class="config-table-wrap">
          <table class="config-table" aria-label="Stored VM env settings">
            <thead>
              <tr>
                <th>Key</th>
                <th>Value</th>
                <th>Updated</th>
                <th></th>
              </tr>
            </thead>
            <tbody id="env-settings"></tbody>
          </table>
        </div>
      </section>
    </main>
  </div>
  <div class="config-modal" id="env-setting-modal" hidden>
    <div class="config-modal-backdrop" data-modal-close></div>
    <section class="config-modal-panel" role="dialog" aria-modal="true" aria-labelledby="env-setting-modal-title">
      <header class="config-modal-header">
        <div>
          <h2 id="env-setting-modal-title">Setting</h2>
          <p id="env-setting-modal-mode" class="field-hint"></p>
        </div>
        <button class="btn btn-outline-secondary btn-sm" type="button" id="env-setting-modal-close">Close</button>
      </header>
      <label for="env-setting-modal-value">Value</label>
      <textarea class="form-control config-value-editor" id="env-setting-modal-value" rows="8" spellcheck="false"></textarea>
      <div class="actions config-actions" id="env-setting-modal-actions">
        <button class="btn btn-primary" type="button" id="env-setting-modal-save">Save</button>
      </div>
    </section>
  </div>
  <script src="/static/deploy-config-ui.js"></script>
</body>
</html>"""
