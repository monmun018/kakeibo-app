from __future__ import annotations

from pathlib import Path

from ..config import AppConfig
from .templates import render_template

DEFAULT_HOST_IP = "34.84.213.34"


def render_env_prod(config: AppConfig, host_ip: str) -> str:
    template_path = config.templates_dir / "env.prod.example"
    return render_template(template_path, {"__HOST_IP__": host_ip})


def ensure_env_prod(config: AppConfig, host_ip: str = DEFAULT_HOST_IP, overwrite: bool = False) -> tuple[Path, bool]:
    if config.env_file.exists() and not overwrite:
        return config.env_file, False

    config.env_file.write_text(render_env_prod(config, host_ip))
    return config.env_file, True


def render_deploy_env_prod(config: AppConfig, host_ip: str) -> str:
    if not config.env_file.exists():
        lines = render_env_prod(config, host_ip).splitlines()
    else:
        lines = config.env_file.read_text().splitlines()
    rendered_lines: list[str] = []
    saw_host_ip = False
    saw_cors_origins = False
    for line in lines:
        stripped = line.strip()
        if stripped.startswith("HOST_IP="):
            rendered_lines.append(f"HOST_IP={host_ip}")
            saw_host_ip = True
            continue
        if stripped.startswith("CORS_ALLOWED_ORIGINS="):
            rendered_lines.append(f"CORS_ALLOWED_ORIGINS=http://localhost:3000,http://{host_ip}:3000")
            saw_cors_origins = True
            continue
        rendered_lines.append(line)

    if not saw_host_ip:
        rendered_lines.append(f"HOST_IP={host_ip}")
    if not saw_cors_origins:
        rendered_lines.append(f"CORS_ALLOWED_ORIGINS=http://localhost:3000,http://{host_ip}:3000")

    return "\n".join(rendered_lines) + "\n"


def parse_env_file(path: Path) -> dict[str, str]:
    if not path.exists():
        return {}

    parsed: dict[str, str] = {}
    for raw_line in path.read_text().splitlines():
        line = raw_line.strip()
        if not line or line.startswith("#") or "=" not in line:
            continue
        key, value = line.split("=", 1)
        parsed[key.strip()] = value.strip()
    return parsed
