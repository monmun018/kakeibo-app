from __future__ import annotations

import os
import shutil
import subprocess
from pathlib import Path

from ..config import AppConfig
from .envfile import DEFAULT_HOST_IP, ensure_env_prod, parse_env_file


class ComposeError(RuntimeError):
    """Raised when docker compose is unavailable or invocation fails."""


def detect_compose_command() -> list[str]:
    docker_bin = shutil.which("docker")
    if docker_bin:
        probe = subprocess.run(
            [docker_bin, "compose", "version"],
            stdout=subprocess.DEVNULL,
            stderr=subprocess.DEVNULL,
            check=False,
        )
        if probe.returncode == 0:
            return [docker_bin, "compose"]

    docker_compose_bin = shutil.which("docker-compose")
    if docker_compose_bin:
        return [docker_compose_bin]

    raise ComposeError("Neither 'docker compose' nor 'docker-compose' is available.")


def compose_env(config: AppConfig) -> dict[str, str]:
    env = os.environ.copy()
    env.update(parse_env_file(config.env_file))
    return env


def run_compose(
    config: AppConfig,
    args: list[str],
    *,
    capture_output: bool = False,
) -> subprocess.CompletedProcess[str]:
    command = [*detect_compose_command(), "-f", str(config.compose_file), *args]
    return subprocess.run(
        command,
        cwd=config.root_dir,
        env=compose_env(config),
        check=True,
        text=True,
        capture_output=capture_output,
    )


def ensure_env_for_compose(config: AppConfig) -> tuple[Path, bool]:
    host_ip = os.environ.get("HOST_IP", DEFAULT_HOST_IP)
    return ensure_env_prod(config, host_ip=host_ip, overwrite=False)


def up(config: AppConfig) -> None:
    ensure_env_for_compose(config)
    run_compose(config, ["up", "-d", "--force-recreate", "--remove-orphans"])


def down(config: AppConfig) -> None:
    run_compose(config, ["down", "--remove-orphans"])


def restart(config: AppConfig) -> None:
    ensure_env_for_compose(config)
    down(config)
    up(config)


def rebuild(config: AppConfig, *, no_cache: bool = False, services: list[str] | None = None) -> None:
    ensure_env_for_compose(config)
    build_args = ["build"]
    if no_cache:
        build_args.append("--no-cache")
    if services:
        build_args.extend(services)

    run_compose(config, build_args)

    up_args = ["up", "-d", "--force-recreate"]
    if not services:
        up_args.append("--remove-orphans")
    if services:
        up_args.extend(services)
    run_compose(config, up_args)


def status(config: AppConfig) -> None:
    run_compose(config, ["ps"])


def logs(config: AppConfig, *, tail: int = 200, follow: bool = True, services: list[str] | None = None) -> None:
    args = ["logs"]
    if follow:
        args.append("-f")
    args.extend(["--tail", str(tail)])
    if services:
        args.extend(services)
    run_compose(config, args)
