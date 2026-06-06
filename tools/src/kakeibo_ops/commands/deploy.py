from __future__ import annotations

from argparse import ArgumentParser, Namespace, _SubParsersAction

from ..config import AppConfig
from ..deploy_ui import serve_deploy_ui
from ..ops.bootstrap import build_bootstrap_vm_command
from ..ops.sshsync import build_remote_compose_command, build_remote_prepare_dir_command, run_remote_command
from ..output import detail, step, success


def register(subparsers: _SubParsersAction[ArgumentParser]) -> None:
    parser = subparsers.add_parser("deploy", help="VM update and bootstrap helpers")
    deploy_subparsers = parser.add_subparsers(dest="deploy_command", required=True)

    bootstrap_parser = deploy_subparsers.add_parser(
        "bootstrap-vm",
        help="Install missing rsync, Docker Engine, and Compose on Ubuntu/Debian VMs",
        description="Install missing rsync, Docker Engine, and Compose on Ubuntu/Debian VMs",
    )
    bootstrap_parser.add_argument("--remote-user")
    bootstrap_parser.add_argument("--remote-host")
    bootstrap_parser.add_argument("--ssh-key")
    bootstrap_parser.add_argument("--dry-run", action="store_true")
    bootstrap_parser.set_defaults(handler=handle_bootstrap_vm)

    ui_parser = deploy_subparsers.add_parser(
        "ui",
        help="Run a localhost web UI for VM update operations",
        description="Run a localhost web UI for VM update operations",
    )
    ui_parser.add_argument("--host", default="127.0.0.1", help="Bind host (default: 127.0.0.1)")
    ui_parser.add_argument("--port", type=int, default=8765, help="Bind port (default: 8765)")
    ui_parser.set_defaults(handler=handle_ui)

    update_parser = deploy_subparsers.add_parser(
        "update-vm",
        help="Pull already-built images and restart a VM compose stack",
        description="Pull already-built images and restart a VM compose stack",
    )
    update_parser.add_argument(
        "--scope",
        choices=("all", "ocr-only"),
        default="all",
        help="Update scope (default: all)",
    )
    update_parser.add_argument(
        "--remote-dir",
        help="VM deploy directory; defaults to /opt/kakeibo or /opt/kakeibo-ocr by scope",
    )
    update_parser.add_argument(
        "--env-file-name",
        help="Release env filename in remote dir; default depends on scope",
    )
    update_parser.add_argument(
        "--secrets-env-name",
        help="Stable secrets env filename in remote dir; default depends on scope",
    )
    update_parser.add_argument("--remote-user")
    update_parser.add_argument("--remote-host")
    update_parser.add_argument("--ssh-key")
    update_parser.add_argument("--sudo", action="store_true", help="Use sudo to prepare the remote dir before restart")
    update_parser.add_argument("--dry-run", action="store_true")
    update_parser.set_defaults(handler=handle_update_vm)


def _app_config(args: Namespace) -> AppConfig:
    return AppConfig.discover(getattr(args, "repo_root", None))


def handle_bootstrap_vm(args: Namespace) -> int:
    quiet = getattr(args, "quiet", False)
    if not quiet:
        step("Bootstrapping remote VM")
        detail(f"host={args.remote_host or '<env REMOTE_HOST>'}")
    run_remote_command(
        remote_command=build_bootstrap_vm_command(),
        remote_user=args.remote_user,
        remote_host=args.remote_host,
        ssh_key=args.ssh_key,
        dry_run=args.dry_run,
        show_progress=not quiet,
        show_command=not quiet,
    )
    if not quiet:
        success("VM bootstrap command completed.")
    return 0


def handle_ui(args: Namespace) -> int:
    config = _app_config(args)
    return serve_deploy_ui(
        repo_root=config.root_dir,
        host=args.host,
        port=args.port,
    )


def handle_update_vm(args: Namespace) -> int:
    quiet = getattr(args, "quiet", False)
    scope = args.scope
    is_ocr = scope == "ocr-only"
    remote_dir = args.remote_dir or ("/opt/kakeibo-ocr" if is_ocr else "/opt/kakeibo")
    env_file_name = args.env_file_name or ("ocr.release.env" if is_ocr else "prod.env")
    secrets_env_name = args.secrets_env_name or ("ocr.env" if is_ocr else ".env.prod")
    compose_file_name = "docker-compose.vm.yml" if is_ocr else "docker-compose.prod.yml"
    bootstrap_example = "ocr.env.example" if is_ocr else "env.prod.example"
    if not quiet:
        step("Updating VM")
        detail(f"scope={scope}")
        detail(f"remote_dir={remote_dir}")
    if args.sudo:
        run_remote_command(
            remote_command=build_remote_prepare_dir_command(remote_dir, use_sudo=True),
            remote_user=args.remote_user,
            remote_host=args.remote_host,
            ssh_key=args.ssh_key,
            dry_run=args.dry_run,
            show_progress=not quiet,
            show_command=not quiet,
        )
    remote_command = build_remote_compose_command(
        remote_dir,
        env_file_name,
        secrets_env_name,
        compose_file_name,
        ensure_remote_dir=is_ocr,
        bootstrap_secrets_from_example_name=bootstrap_example,
    )
    run_remote_command(
        remote_command=remote_command,
        remote_user=args.remote_user,
        remote_host=args.remote_host,
        ssh_key=args.ssh_key,
        dry_run=args.dry_run,
        show_progress=not quiet,
        show_command=not quiet,
    )
    if not quiet:
        success("VM update command completed.")
    return 0
