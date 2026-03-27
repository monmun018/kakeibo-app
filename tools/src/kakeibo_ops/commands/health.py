from __future__ import annotations

import json
from argparse import ArgumentParser, Namespace, _SubParsersAction

from ..config import AppConfig
from ..ops.health import check_backend_health


def register(subparsers: _SubParsersAction[ArgumentParser]) -> None:
    parser = subparsers.add_parser("health", help="Check backend health endpoints")
    health_subparsers = parser.add_subparsers(dest="health_command", required=True)

    check_parser = health_subparsers.add_parser("check", help="Check backend actuator health")
    check_parser.add_argument("--url")
    check_parser.add_argument("--timeout", type=int, default=5)
    check_parser.set_defaults(handler=handle_check)


def handle_check(args: Namespace) -> int:
    config = AppConfig.discover(getattr(args, "repo_root", None))
    payload = check_backend_health(args.url or config.backend_health_url, timeout=args.timeout)
    print(json.dumps(payload, indent=2, sort_keys=True))
    return 0
