from __future__ import annotations

from argparse import ArgumentParser, Namespace, _SubParsersAction

from ..config import AppConfig
from ..output import step, success
from ..ops.compose import down, logs, rebuild, restart, status, up


def register(subparsers: _SubParsersAction[ArgumentParser]) -> None:
    parser = subparsers.add_parser("compose", help="Run Docker Compose operations")
    compose_subparsers = parser.add_subparsers(dest="compose_command", required=True)

    up_parser = compose_subparsers.add_parser("up", help="Bring services up")
    up_parser.set_defaults(handler=handle_up)

    down_parser = compose_subparsers.add_parser("down", help="Bring services down")
    down_parser.set_defaults(handler=handle_down)

    restart_parser = compose_subparsers.add_parser("restart", help="Restart all services")
    restart_parser.set_defaults(handler=handle_restart)

    rebuild_parser = compose_subparsers.add_parser("rebuild", help="Rebuild services and recreate containers")
    rebuild_parser.add_argument("--no-cache", action="store_true")
    rebuild_parser.add_argument("services", nargs="*")
    rebuild_parser.set_defaults(handler=handle_rebuild)

    status_parser = compose_subparsers.add_parser("status", help="Show compose service status")
    status_parser.set_defaults(handler=handle_status)

    logs_parser = compose_subparsers.add_parser("logs", help="Tail compose logs")
    logs_parser.add_argument("--tail", type=int, default=200)
    logs_parser.add_argument("--no-follow", action="store_true")
    logs_parser.add_argument("services", nargs="*")
    logs_parser.set_defaults(handler=handle_logs)


def _config(args: Namespace) -> AppConfig:
    return AppConfig.discover(getattr(args, "repo_root", None))


def handle_up(args: Namespace) -> int:
    step("Starting local compose stack")
    up(_config(args))
    success("Services are up.")
    return 0


def handle_down(args: Namespace) -> int:
    step("Stopping local compose stack")
    down(_config(args))
    success("Services are down.")
    return 0


def handle_restart(args: Namespace) -> int:
    step("Restarting local compose stack")
    restart(_config(args))
    success("Services restarted.")
    return 0


def handle_rebuild(args: Namespace) -> int:
    step("Rebuilding compose services")
    rebuild(_config(args), no_cache=args.no_cache, services=args.services)
    if args.services:
        success(f"Services rebuilt and up: {' '.join(args.services)}")
    else:
        success("All services rebuilt and up.")
    return 0


def handle_status(args: Namespace) -> int:
    step("Inspecting compose service status")
    status(_config(args))
    return 0


def handle_logs(args: Namespace) -> int:
    step("Streaming compose logs")
    logs(_config(args), tail=args.tail, follow=not args.no_follow, services=args.services)
    return 0
