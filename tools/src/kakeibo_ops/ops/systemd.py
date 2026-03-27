from __future__ import annotations

import os
import subprocess
from pathlib import Path

from ..config import AppConfig
from .templates import render_template


DEFAULT_SERVICE_FILE = "/etc/systemd/system/kakeibo.service"


def render_service_unit(config: AppConfig) -> str:
    template_path = config.templates_dir / "kakeibo.service.j2"
    return render_template(
        template_path,
        {
            "__ROOT_DIR__": str(config.root_dir),
            "__ENV_FILE__": str(config.env_file),
            "__COMPOSE_FILE__": str(config.compose_file),
        },
    )


def install_service(
    config: AppConfig,
    *,
    service_file: str = DEFAULT_SERVICE_FILE,
    enable: bool = True,
    start: bool = True,
    print_only: bool = False,
) -> str:
    rendered = render_service_unit(config)
    if print_only:
        return rendered

    if os.geteuid() != 0:
        raise PermissionError("Run as root or use --print-only.")

    service_path = Path(service_file)
    service_path.write_text(rendered)
    subprocess.run(["systemctl", "daemon-reload"], check=True)
    if enable and start:
        subprocess.run(["systemctl", "enable", "--now", service_path.stem], check=True)
    elif enable:
        subprocess.run(["systemctl", "enable", service_path.stem], check=True)
    elif start:
        subprocess.run(["systemctl", "start", service_path.stem], check=True)
    subprocess.run(["systemctl", "status", service_path.stem, "--no-pager"], check=True)
    return rendered
