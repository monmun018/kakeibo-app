"""Create and operate isolated Compose previews on server9."""

from __future__ import annotations

import argparse
import base64
import io
import ipaddress
import os
from pathlib import Path
import re
import secrets
import shutil
import subprocess
import sys
import tarfile

SKILL = Path(__file__).resolve().parent
RUN_ROOT = Path("/tmp").resolve()


def client_env() -> dict[str, str]:
    # Exported variables take precedence over --env-file in Compose.
    keys = ("PATH", "HOME", "USER", "SSH_AUTH_SOCK", "DOCKER_CONFIG", "TMPDIR", "LANG")
    return {key: os.environ[key] for key in keys if key in os.environ}


def initialize(pr: int, port: int, bind: str, https: bool, mail_port: int | None) -> Path:
    """Resolve the target from cwd and snapshot the trusted templates separately."""
    if pr < 1 or any(not 1 <= p <= 65535 for p in (port, mail_port) if p is not None):
        raise ValueError("Expected a positive PR number and valid TCP ports")
    if port == mail_port:
        raise ValueError("Mailpit must use a different port")
    address = ipaddress.IPv4Address(bind)
    if not address.is_private or address.is_unspecified:
        raise ValueError("Use a loopback or private LAN address")
    target = Path(subprocess.check_output(
        ["git", "rev-parse", "--show-toplevel"], env=client_env(), text=True
    ).rstrip("\n"))
    if not all((target / name / "Dockerfile").is_file() for name in ("backend", "frontend")):
        raise ValueError("Run init from the target Kakeibo checkout")
    if any(c in str(target) for c in "'\n\r"):
        raise ValueError("Unsupported character in checkout path")

    run = RUN_ROOT / f"kakeibo-preview-{pr}-{secrets.token_hex(12)}"
    run.mkdir(mode=0o700)
    try:
        settings = {
            "REPO_WORKTREE": str(target),
            "PREVIEW_BIND_IP": bind,
            "PREVIEW_PORT": str(port),
            "APP_ORIGIN": f"{'https' if https else 'http'}://{bind}:{port}",
            "DB_PASSWORD": secrets.token_hex(16),
            "MONGO_INITDB_ROOT_PASSWORD": secrets.token_hex(16),
            "RABBITMQ_PASSWORD": secrets.token_hex(16),
            "JWT_SECRET": secrets.token_hex(32),
            "BFF_SHARED_SECRET": secrets.token_hex(32),
            "AUTH_TOKEN_ENCRYPTION_KEY": base64.b64encode(secrets.token_bytes(32)).decode(),
        }
        shutil.copyfile(SKILL / "references/compose-preview.yml", run / "compose.yml")
        if mail_port:
            settings.update(COMPOSE_PROFILES="mail", MAILPIT_UI_PORT=str(mail_port), AUTH_MAIL_ENABLED="true")
        if https:
            settings.update(PUBLIC_HOST=bind, AUTH_REQUIRE_HTTPS="true", AUTH_COOKIE_SECURE="true")
            shutil.copyfile(SKILL / "references/compose-https.override.yml", run / "https.yml")
            tls = run / "tls"
            subprocess.run(
                [SKILL.parents[2] / "deploy/nginx/generate-ip-cert.sh", bind, tls],
                env=client_env(), stdout=sys.stderr, check=True,
            )
            (tls / "ca.key").unlink()
            shutil.copyfile(target / "deploy/nginx/default.conf.template", tls / "default.conf.template")
        with (run / ".env").open("x") as out:
            os.fchmod(out.fileno(), 0o600)
            for key, value in settings.items():
                out.write(f"{key}='{value}'\n")
        return run
    except BaseException:
        shutil.rmtree(run)
        raise


def gateway_archive(run: Path) -> bytes:
    """Send only the leaf key, certificate and Nginx template over Docker stdin."""
    data = io.BytesIO()
    with tarfile.open(fileobj=data, mode="w", format=tarfile.USTAR_FORMAT) as archive:
        for name in ("server.key", "server.crt", "default.conf.template"):
            archive.add(run / "tls" / name, arcname=name, recursive=False)
    return data.getvalue()


def compose(run: Path, *args: str, **kwargs) -> subprocess.CompletedProcess:
    command = ["docker", "--context", "server9", "compose", "-p", run.name,
               "--env-file", ".env", "-f", "compose.yml"]
    if (run / "https.yml").exists():
        command.extend(["-f", "https.yml"])
    return subprocess.run([*command, *args], cwd=run, env=client_env(), check=True, **kwargs)


def operate(directory: Path, action: str) -> None:
    run = directory.resolve()
    if (
        run.parent != RUN_ROOT
        or not re.fullmatch(r"kakeibo-preview-[0-9]+-[a-f0-9]{24}", run.name)
        or run.stat().st_uid != os.getuid()
        or not (run / ".env").is_file()
    ):
        raise ValueError("Expected the private directory printed by init")
    started = run / ".started"
    if started.exists() and started.read_text() != run.name:
        raise ValueError("Preview directory does not match its original project")
    if action == "up":
        compose(run, "config", "-q")
        # Record ownership before the first remote mutation, including a partial startup.
        started.write_text(run.name)
        if (run / "https.yml").exists():
            compose(run, "run", "--rm", "-T", "--no-deps", "gateway-init", input=gateway_archive(run))
        compose(run, "up", "-d", "--build")
    elif action == "down":
        if (run / "ssh").is_socket():
            raise ValueError("Close the preview SSH control socket before teardown")
        if started.exists():
            compose(run, "down", "--volumes", "--rmi", "local")
        shutil.rmtree(run)
    elif action == "logs":
        compose(run, "logs", "--tail=80")
    elif action == "config":
        compose(run, "config", "-q")
    elif action == "ps":
        compose(run, "ps", "-a")


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    commands = parser.add_subparsers(dest="action", required=True)
    init = commands.add_parser("init")
    init.add_argument("pr", type=int)
    init.add_argument("--port", type=int, required=True)
    init.add_argument("--bind", default="127.0.0.1")
    init.add_argument("--https", action="store_true")
    init.add_argument("--mail-port", type=int)
    for name in ("config", "up", "ps", "logs", "down"):
        commands.add_parser(name).add_argument("directory", type=Path)
    args = parser.parse_args()
    if args.action == "init":
        print(initialize(args.pr, args.port, args.bind, args.https, args.mail_port))
    else:
        operate(args.directory, args.action)


if __name__ == "__main__":
    main()
