from __future__ import annotations

from argparse import ArgumentParser, Namespace, _SubParsersAction

from ..config import AppConfig
from ..ops.systemd import install_service
from ..output import step


def register(subparsers: _SubParsersAction[ArgumentParser]) -> None:
    parser = subparsers.add_parser("service", help="Manage host-level service integration")
    service_subparsers = parser.add_subparsers(dest="service_command", required=True)

    install_parser = service_subparsers.add_parser("install-systemd", help="Install a systemd unit for docker compose")
    install_parser.add_argument("--service-file", default="/etc/systemd/system/kakeibo.service")
    install_parser.add_argument("--no-enable", action="store_true")
    install_parser.add_argument("--no-start", action="store_true")
    install_parser.add_argument("--print-only", action="store_true")
    install_parser.set_defaults(handler=handle_install_systemd)


def handle_install_systemd(args: Namespace) -> int:
    step("Rendering systemd unit")
    config = AppConfig.discover(getattr(args, "repo_root", None))
    rendered = install_service(
        config,
        service_file=args.service_file,
        enable=not args.no_enable,
        start=not args.no_start,
        print_only=args.print_only,
    )
    if args.print_only:
        print(rendered)
    return 0
