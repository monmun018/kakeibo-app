from __future__ import annotations

import argparse
from typing import Sequence

from .commands import compose, deploy, env, health, image, ocr, release, service
from .output import format_error
from .repo import RepoRootError


def build_parser() -> argparse.ArgumentParser:
    parser = argparse.ArgumentParser(prog="kakeiboctl", description="Kakeibo repository-local operations CLI")
    parser.add_argument("--repo-root", help="Override repository root discovery")
    subparsers = parser.add_subparsers(dest="command", required=True)

    env.register(subparsers)
    compose.register(subparsers)
    deploy.register(subparsers)
    image.register(subparsers)
    release.register(subparsers)
    service.register(subparsers)
    health.register(subparsers)
    ocr.register(subparsers)
    return parser


def main(argv: Sequence[str] | None = None) -> int:
    parser = build_parser()
    args = parser.parse_args(list(argv) if argv is not None else None)
    handler = getattr(args, "handler", None)
    if handler is None:
        parser.print_help()
        return 1
    try:
        return int(handler(args) or 0)
    except RepoRootError as exc:
        parser.exit(status=2, message=f"{format_error(str(exc))}\n")
    except Exception as exc:
        parser.exit(status=1, message=f"{format_error(str(exc))}\n")


def app() -> int:
    return main()
