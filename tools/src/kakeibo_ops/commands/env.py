from __future__ import annotations

import os
from argparse import ArgumentParser, Namespace, _SubParsersAction

from ..config import AppConfig
from ..ops.envfile import DEFAULT_HOST_IP, ensure_env_prod
from ..output import step, success


def register(subparsers: _SubParsersAction[ArgumentParser]) -> None:
    parser = subparsers.add_parser("env", help="Manage .env.prod")
    env_subparsers = parser.add_subparsers(dest="env_command", required=True)

    init_parser = env_subparsers.add_parser("init", help="Create .env.prod from template if missing")
    init_parser.add_argument("--host-ip", default=os.environ.get("HOST_IP", DEFAULT_HOST_IP))
    init_parser.add_argument("--overwrite", action="store_true")
    init_parser.set_defaults(handler=handle_init)


def handle_init(args: Namespace) -> int:
    step("Preparing .env.prod")
    config = AppConfig.discover(getattr(args, "repo_root", None))
    path, created = ensure_env_prod(config, host_ip=args.host_ip, overwrite=args.overwrite)
    if created:
        success(f"Created {path}")
    else:
        success(f"Using existing {path}")
    return 0
