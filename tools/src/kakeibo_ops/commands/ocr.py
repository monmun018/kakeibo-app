from __future__ import annotations

import json
from argparse import ArgumentParser, Namespace, _SubParsersAction

from ..config import AppConfig
from ..ops.health import check_ocr_health


def register(subparsers: _SubParsersAction[ArgumentParser]) -> None:
    parser = subparsers.add_parser("ocr", help="Check OCR service health")
    ocr_subparsers = parser.add_subparsers(dest="ocr_command", required=True)

    ping_parser = ocr_subparsers.add_parser("ping", help="Ping receipt OCR health endpoint")
    ping_parser.add_argument("--url")
    ping_parser.add_argument("--timeout", type=int, default=5)
    ping_parser.set_defaults(handler=handle_ping)


def handle_ping(args: Namespace) -> int:
    config = AppConfig.discover(getattr(args, "repo_root", None))
    payload = check_ocr_health(args.url or config.ocr_health_url, timeout=args.timeout)
    print(json.dumps(payload, indent=2, sort_keys=True))
    return 0
