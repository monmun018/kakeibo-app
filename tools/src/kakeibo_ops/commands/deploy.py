from __future__ import annotations

from argparse import ArgumentParser, Namespace, _SubParsersAction
from contextlib import contextmanager
import os
from pathlib import Path
import shlex
import tempfile

from ..config import AppConfig, DeployTargetConfig, DeployTargetsConfig, OciConfig, load_deploy_targets
from ..ops.bootstrap import build_bootstrap_vm_command
from ..ops.envfile import render_deploy_env_prod
from ..ops.images import authenticate_registry_if_needed_with_options, build_images, push_images, resolve_tag
from ..ops.release import write_ocr_release_env, write_release_env
from ..ops.sshsync import build_remote_compose_command, build_remote_prepare_dir_command, check_remote_connection, required_env, run_remote_command, sync_assets, sync_dir
from ..output import detail, item, step, success


def register(subparsers: _SubParsersAction[ArgumentParser]) -> None:
    parser = subparsers.add_parser("deploy", help="Deployment-oriented helpers")
    deploy_subparsers = parser.add_subparsers(dest="deploy_command", required=True)

    bootstrap_parser = deploy_subparsers.add_parser(
        "bootstrap-vm",
        help="Install missing rsync, Docker Engine, buildx, and Compose on Ubuntu/Debian VMs",
        description="Install missing rsync, Docker Engine, buildx, and Compose on Ubuntu/Debian VMs",
    )
    bootstrap_parser.add_argument("--remote-user")
    bootstrap_parser.add_argument("--remote-host")
    bootstrap_parser.add_argument("--ssh-key")
    bootstrap_parser.add_argument("--dry-run", action="store_true")
    bootstrap_parser.set_defaults(handler=handle_bootstrap_vm)

    release_parser = deploy_subparsers.add_parser(
        "release",
        help="Publish images, bootstrap OCR/main VMs, and deploy both stacks from a YAML target config",
        description="Publish images, bootstrap OCR/main VMs, and deploy both stacks from a YAML target config",
    )
    release_parser.add_argument("--config", required=True, help="Path to deploy target YAML file")
    release_parser.add_argument("--tag")
    release_parser.add_argument("--dry-run", action="store_true")
    release_parser.add_argument("--stream-build-logs", action="store_true")
    release_parser.set_defaults(handler=handle_release)

    sync_parser = deploy_subparsers.add_parser("sync-src", help="Sync local source to a remote directory with rsync")
    sync_parser.add_argument("src_dir")
    sync_parser.add_argument("target_dir")
    sync_parser.add_argument("--remote-user")
    sync_parser.add_argument("--remote-host")
    sync_parser.add_argument("--ssh-key")
    sync_parser.add_argument("--dry-run", action="store_true")
    sync_parser.set_defaults(handler=handle_sync_src)

    sync_assets_parser = deploy_subparsers.add_parser("sync-assets", help="Sync release env and production compose only")
    sync_assets_parser.add_argument("--env-file", required=True)
    sync_assets_parser.add_argument("--remote-dir", required=True)
    sync_assets_parser.add_argument("--remote-user")
    sync_assets_parser.add_argument("--remote-host")
    sync_assets_parser.add_argument("--ssh-key")
    sync_assets_parser.add_argument("--sudo", action="store_true", help="Use sudo to prepare the remote dir before sync")
    sync_assets_parser.add_argument("--dry-run", action="store_true")
    sync_assets_parser.set_defaults(handler=handle_sync_assets)

    pull_up_parser = deploy_subparsers.add_parser("pull-up", help="Run remote compose pull and up")
    pull_up_parser.add_argument("--remote-dir", required=True)
    pull_up_parser.add_argument("--env-file-name", default="prod.env")
    pull_up_parser.add_argument("--secrets-env-name", default=".env.prod")
    pull_up_parser.add_argument("--remote-user")
    pull_up_parser.add_argument("--remote-host")
    pull_up_parser.add_argument("--ssh-key")
    pull_up_parser.add_argument("--sudo", action="store_true", help="Use sudo to prepare the remote dir before restart")
    pull_up_parser.add_argument("--dry-run", action="store_true")
    pull_up_parser.set_defaults(handler=handle_pull_up)

    main_release_parser = deploy_subparsers.add_parser(
        "main-release",
        help="Render release env, sync main app assets, and restart the main app VM",
    )
    main_release_parser.add_argument("--tag")
    main_release_parser.add_argument("--remote-dir", default="/opt/kakeibo")
    main_release_parser.add_argument("--env-file-name", default="prod.env")
    main_release_parser.add_argument("--secrets-env-name", default=".env.prod")
    main_release_parser.add_argument("--remote-user")
    main_release_parser.add_argument("--remote-host")
    main_release_parser.add_argument("--ssh-key")
    main_release_parser.add_argument("--sudo", action="store_true", help="Use sudo to prepare the main app remote dir before deploy")
    main_release_parser.add_argument("--dry-run", action="store_true")
    main_release_parser.set_defaults(handler=handle_main_release)

    ocr_sync_assets_parser = deploy_subparsers.add_parser(
        "ocr-sync-assets",
        help="Sync OCR VM compose and OCR release env",
    )
    ocr_sync_assets_parser.add_argument("--env-file", required=True)
    ocr_sync_assets_parser.add_argument(
        "--remote-dir",
        default="/opt/kakeibo-ocr",
        help="OCR VM deploy directory (default: /opt/kakeibo-ocr)",
    )
    ocr_sync_assets_parser.add_argument("--remote-user")
    ocr_sync_assets_parser.add_argument("--remote-host")
    ocr_sync_assets_parser.add_argument("--ssh-key")
    ocr_sync_assets_parser.add_argument("--sudo", action="store_true", help="Use sudo to prepare the OCR remote dir before sync")
    ocr_sync_assets_parser.add_argument("--dry-run", action="store_true")
    ocr_sync_assets_parser.set_defaults(handler=handle_ocr_sync_assets)

    ocr_pull_up_parser = deploy_subparsers.add_parser(
        "ocr-pull-up",
        help="Run remote OCR compose pull and up",
    )
    ocr_pull_up_parser.add_argument(
        "--remote-dir",
        default="/opt/kakeibo-ocr",
        help="OCR VM deploy directory (default: /opt/kakeibo-ocr)",
    )
    ocr_pull_up_parser.add_argument(
        "--env-file-name",
        default="ocr.release.env",
        help="OCR release env filename in remote dir (default: ocr.release.env)",
    )
    ocr_pull_up_parser.add_argument(
        "--secrets-env-name",
        default="ocr.env",
        help="Stable OCR env filename in remote dir (default: ocr.env)",
    )
    ocr_pull_up_parser.add_argument("--remote-user")
    ocr_pull_up_parser.add_argument("--remote-host")
    ocr_pull_up_parser.add_argument("--ssh-key")
    ocr_pull_up_parser.add_argument("--sudo", action="store_true", help="Use sudo to prepare the OCR remote dir before restart")
    ocr_pull_up_parser.add_argument("--dry-run", action="store_true")
    ocr_pull_up_parser.set_defaults(handler=handle_ocr_pull_up)

    ocr_release_parser = deploy_subparsers.add_parser(
        "ocr-release",
        help="Render OCR release env, sync OCR assets, and restart OCR VM",
    )
    ocr_release_parser.add_argument("--tag")
    ocr_release_parser.add_argument(
        "--remote-dir",
        default="/opt/kakeibo-ocr",
        help="OCR VM deploy directory (default: /opt/kakeibo-ocr)",
    )
    ocr_release_parser.add_argument(
        "--env-file-name",
        default="ocr.release.env",
        help="Generated OCR release env filename (default: ocr.release.env)",
    )
    ocr_release_parser.add_argument(
        "--secrets-env-name",
        default="ocr.env",
        help="Stable OCR env filename already present on the VM (default: ocr.env)",
    )
    ocr_release_parser.add_argument("--remote-user")
    ocr_release_parser.add_argument("--remote-host")
    ocr_release_parser.add_argument("--ssh-key")
    ocr_release_parser.add_argument("--sudo", action="store_true", help="Use sudo to prepare the OCR remote dir before deploy")
    ocr_release_parser.add_argument("--dry-run", action="store_true")
    ocr_release_parser.set_defaults(handler=handle_ocr_release)


def _app_config(args: Namespace) -> AppConfig:
    return AppConfig.discover(getattr(args, "repo_root", None))


def _deploy_targets(args: Namespace, config: AppConfig) -> DeployTargetsConfig:
    config_path = Path(args.config)
    if not config_path.is_absolute():
        config_path = config.root_dir / config_path
    return load_deploy_targets(config_path)


def _bootstrap_args(target: DeployTargetConfig, args: Namespace) -> Namespace:
    return Namespace(
        remote_user=target.user,
        remote_host=target.host,
        ssh_key=target.ssh_key,
        dry_run=args.dry_run,
    )


def _main_release_args(target: DeployTargetConfig, tag: str, args: Namespace) -> Namespace:
    return Namespace(
        tag=tag,
        remote_dir=target.remote_dir,
        env_file_name=target.env_file_name,
        secrets_env_name=target.secrets_env_name,
        remote_user=target.user,
        remote_host=target.host,
        ssh_key=target.ssh_key,
        sudo=target.sudo,
        dry_run=args.dry_run,
        repo_root=getattr(args, "repo_root", None),
    )


def _ocr_release_args(target: DeployTargetConfig, tag: str, args: Namespace) -> Namespace:
    return Namespace(
        tag=tag,
        remote_dir=target.remote_dir,
        env_file_name=target.env_file_name,
        secrets_env_name=target.secrets_env_name,
        remote_user=target.user,
        remote_host=target.host,
        ssh_key=target.ssh_key,
        sudo=target.sudo,
        dry_run=args.dry_run,
        repo_root=getattr(args, "repo_root", None),
    )


def _deploy_retry_command(args: Namespace) -> str:
    parts = [
        "PYTHONPATH=tools/src",
        "python3",
        "-m",
        "kakeibo_ops",
        "deploy",
        "release",
        "--config",
        str(args.config),
    ]
    if getattr(args, "tag", None):
        parts.extend(["--tag", str(args.tag)])
    if getattr(args, "dry_run", False):
        parts.append("--dry-run")
    if getattr(args, "stream_build_logs", False):
        parts.append("--stream-build-logs")
    return " ".join(shlex.quote(part) for part in parts)


def _augment_preflight_error(message: str, args: Namespace) -> str:
    if "If the key is passphrase-protected, load it first with `ssh-add`." not in message:
        return message
    return (
        f"{message}\n\n"
        "Run this in the current terminal session:\n"
        'eval "$(ssh-agent -s)" && ssh-add ~/.ssh/dev_env\n\n'
        "Then retry the deploy command:\n"
        f"{_deploy_retry_command(args)}"
    )


def _remote_oci_key_path() -> str:
    return "/tmp/kakeibo-oci-key.json"


def _sync_registry_key_to_vm(target: DeployTargetConfig, oci: OciConfig, *, dry_run: bool, quiet: bool) -> None:
    if not oci.service_account_key_file:
        return
    key_path = Path(oci.service_account_key_file).expanduser()
    if not key_path.exists():
        raise RuntimeError(f"OCI service account key file does not exist: {key_path}")
    sync_dir(
        src_dir=key_path,
        target_dir=_remote_oci_key_path(),
        remote_user=target.user,
        remote_host=target.host,
        ssh_key=target.ssh_key,
        delete=False,
        dry_run=dry_run,
        show_progress=not quiet,
        show_command=not quiet,
    )


def _remote_registry_login_command(oci: OciConfig) -> str:
    registry = oci.registry if oci.registry.startswith(("http://", "https://")) else f"https://{oci.registry}"
    key_file = shlex.quote(_remote_oci_key_path())
    registry_quoted = shlex.quote(registry)
    return f"cat {key_file} | docker login -u _json_key --password-stdin {registry_quoted}"


def _remote_registry_cleanup_command() -> str:
    key_file = shlex.quote(_remote_oci_key_path())
    return f"rm -f {key_file}"


def _login_registry_on_vm(target: DeployTargetConfig, oci: OciConfig | None, *, dry_run: bool, quiet: bool) -> None:
    if oci is None or not oci.service_account_key_file:
        return
    _sync_registry_key_to_vm(target, oci, dry_run=dry_run, quiet=quiet)
    run_remote_command(
        remote_command=_remote_registry_login_command(oci),
        remote_user=target.user,
        remote_host=target.host,
        ssh_key=target.ssh_key,
        dry_run=dry_run,
        show_progress=not quiet,
        show_command=not quiet,
    )
    run_remote_command(
        remote_command=_remote_registry_cleanup_command(),
        remote_user=target.user,
        remote_host=target.host,
        ssh_key=target.ssh_key,
        dry_run=dry_run,
        show_progress=not quiet,
        show_command=not quiet,
    )


@contextmanager
def _apply_oci_config(oci: OciConfig | None):
    if oci is None:
        yield
        return

    previous_values = {
        "OCI_REGISTRY": os.environ.get("OCI_REGISTRY"),
        "OCI_NAMESPACE": os.environ.get("OCI_NAMESPACE"),
        "OCI_REPOSITORY_PREFIX": os.environ.get("OCI_REPOSITORY_PREFIX"),
        "OCI_TARGET_PLATFORM": os.environ.get("OCI_TARGET_PLATFORM"),
        "OCI_SERVICE_ACCOUNT_KEY_FILE": os.environ.get("OCI_SERVICE_ACCOUNT_KEY_FILE"),
    }
    updates = {
        "OCI_REGISTRY": oci.registry,
        "OCI_NAMESPACE": oci.namespace,
        "OCI_REPOSITORY_PREFIX": oci.repository_prefix,
        "OCI_TARGET_PLATFORM": oci.target_platform,
        "OCI_SERVICE_ACCOUNT_KEY_FILE": oci.service_account_key_file,
    }
    for key, value in updates.items():
        if value is None:
            os.environ.pop(key, None)
        else:
            os.environ[key] = value
    try:
        yield
    finally:
        for key, value in previous_values.items():
            if value is None:
                os.environ.pop(key, None)
            else:
                os.environ[key] = value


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


def handle_release(args: Namespace) -> int:
    config = _app_config(args)
    targets = _deploy_targets(args, config)
    tag = resolve_tag(config, args.tag)

    step(f"Starting one-shot release for tag {tag}")
    detail(f"ocr_host={targets.ocr.host}")
    detail(f"main_host={targets.main.host}")
    if targets.oci is not None:
        detail(f"oci_registry={targets.oci.registry}")
        detail(f"oci_namespace={targets.oci.namespace}")
    with _apply_oci_config(targets.oci):
        try:
            _run_release_preflight(targets, dry_run=args.dry_run)
        except RuntimeError as exc:
            raise RuntimeError(_augment_preflight_error(str(exc), args)) from exc
        _run_build_phase(config, tag, args)
        _run_push_phase(config, tag, args)
        _run_deploy_ocr_phase(targets.ocr, targets.oci, tag, args)
        _run_deploy_main_phase(targets.main, targets.oci, tag, args)
    success(f"Release completed for tag {tag}.")
    return 0


def _run_release_preflight(targets: DeployTargetsConfig, *, dry_run: bool) -> None:
    step("Running release preflight checks")
    item("OCI auth")
    authenticate_registry_if_needed_with_options(dry_run=dry_run, show_progress=False, show_command=False)
    item("OCR VM connectivity")
    check_remote_connection(
        remote_user=targets.ocr.user,
        remote_host=targets.ocr.host,
        ssh_key=targets.ocr.ssh_key,
        dry_run=dry_run,
        show_progress=False,
        show_command=False,
    )
    item("Main VM connectivity")
    check_remote_connection(
        remote_user=targets.main.user,
        remote_host=targets.main.host,
        ssh_key=targets.main.ssh_key,
        dry_run=dry_run,
        show_progress=False,
        show_command=False,
    )
    success("Release preflight checks completed.")


def _run_build_phase(config: AppConfig, tag: str, args: Namespace) -> None:
    step("Build Images")
    for service in ("backend", "frontend", "receipt-ocr"):
        item(service)
        build_images(
            config,
            tag=tag,
            services=[service],
            dry_run=args.dry_run,
            stream_logs=args.stream_build_logs,
            show_command=False,
        )
    success("Build completed.")


def _run_push_phase(config: AppConfig, tag: str, args: Namespace) -> None:
    step("Push Images")
    item("OCI auth")
    authenticate_registry_if_needed_with_options(dry_run=args.dry_run, show_progress=False, show_command=False)
    for service in ("backend", "frontend", "receipt-ocr"):
        item(service)
        push_images(
            config,
            tag=tag,
            services=[service],
            dry_run=args.dry_run,
            stream_logs=args.stream_build_logs,
            show_command=False,
        )
    success("Push completed.")


def _run_deploy_ocr_phase(target: DeployTargetConfig, oci: OciConfig | None, tag: str, args: Namespace) -> None:
    step("Deploy OCR")
    item("Bootstrap VM")
    bootstrap_args = _bootstrap_args(target, args)
    bootstrap_args.quiet = True
    handle_bootstrap_vm(bootstrap_args)
    item("Sync assets")
    ocr_args = _ocr_release_args(target, tag, args)
    config = _app_config(args)
    env_file_path = config.release_dir / ocr_args.env_file_name
    write_ocr_release_env(config, env_file_path, tag)
    handle_ocr_sync_assets(
        Namespace(
            env_file=str(env_file_path),
            remote_dir=ocr_args.remote_dir,
            remote_user=ocr_args.remote_user,
            remote_host=ocr_args.remote_host,
            ssh_key=ocr_args.ssh_key,
            sudo=ocr_args.sudo,
            dry_run=ocr_args.dry_run,
            repo_root=ocr_args.repo_root,
            quiet=True,
        )
    )
    item("OCI auth on VM")
    _login_registry_on_vm(target, oci, dry_run=args.dry_run, quiet=True)
    item("Pull and restart")
    handle_ocr_pull_up(
        Namespace(
            remote_dir=ocr_args.remote_dir,
            env_file_name=ocr_args.env_file_name,
            secrets_env_name=ocr_args.secrets_env_name,
            remote_user=ocr_args.remote_user,
            remote_host=ocr_args.remote_host,
            ssh_key=ocr_args.ssh_key,
            sudo=ocr_args.sudo,
            dry_run=ocr_args.dry_run,
            quiet=True,
        )
    )
    success("OCR deploy completed.")


def _run_deploy_main_phase(target: DeployTargetConfig, oci: OciConfig | None, tag: str, args: Namespace) -> None:
    step("Deploy Main")
    item("Bootstrap VM")
    bootstrap_args = _bootstrap_args(target, args)
    bootstrap_args.quiet = True
    handle_bootstrap_vm(bootstrap_args)
    item("Sync assets")
    main_args = _main_release_args(target, tag, args)
    config = _app_config(args)
    env_file_path = config.release_dir / main_args.env_file_name
    write_release_env(config, env_file_path, tag)
    handle_sync_assets(
        Namespace(
            env_file=str(env_file_path),
            remote_dir=main_args.remote_dir,
            remote_user=main_args.remote_user,
            remote_host=main_args.remote_host,
            ssh_key=main_args.ssh_key,
            sudo=main_args.sudo,
            dry_run=main_args.dry_run,
            repo_root=main_args.repo_root,
            quiet=True,
        )
    )
    item("OCI auth on VM")
    _login_registry_on_vm(target, oci, dry_run=args.dry_run, quiet=True)
    item("Pull and restart")
    handle_pull_up(
        Namespace(
            remote_dir=main_args.remote_dir,
            env_file_name=main_args.env_file_name,
            secrets_env_name=main_args.secrets_env_name,
            remote_user=main_args.remote_user,
            remote_host=main_args.remote_host,
            ssh_key=main_args.ssh_key,
            sudo=main_args.sudo,
            dry_run=main_args.dry_run,
            quiet=True,
        )
    )
    success("Main deploy completed.")


def handle_sync_src(args: Namespace) -> int:
    step("Syncing source directory")
    sync_dir(
        src_dir=args.src_dir,
        target_dir=args.target_dir,
        remote_user=args.remote_user,
        remote_host=args.remote_host,
        ssh_key=args.ssh_key,
        dry_run=args.dry_run,
    )
    success("Sync completed.")
    return 0


def handle_sync_assets(args: Namespace) -> int:
    quiet = getattr(args, "quiet", False)
    if not quiet:
        step("Syncing main app release assets")
    config = _app_config(args)
    env_file = Path(args.env_file)
    if not env_file.is_absolute():
        env_file = config.root_dir / env_file
    remote_host = required_env("REMOTE_HOST", args.remote_host)
    if args.sudo:
        run_remote_command(
            remote_command=build_remote_prepare_dir_command(args.remote_dir, use_sudo=True),
            remote_user=args.remote_user,
            remote_host=remote_host,
            ssh_key=args.ssh_key,
            dry_run=args.dry_run,
            show_progress=not quiet,
            show_command=not quiet,
        )
    with tempfile.TemporaryDirectory() as tmp:
        staged_env_file = Path(tmp) / config.env_file.name
        staged_env_file.write_text(render_deploy_env_prod(config, remote_host))
        extra_files = [config.env_example_file, staged_env_file]
        sync_assets(
            root_dir=config.root_dir,
            compose_file=config.compose_file,
            env_file=env_file,
            extra_files=extra_files,
            remote_dir=args.remote_dir,
            remote_user=args.remote_user,
            remote_host=remote_host,
            ssh_key=args.ssh_key,
            dry_run=args.dry_run,
            show_progress=not quiet,
            show_command=not quiet,
        )
    if not quiet:
        success("Asset sync completed.")
    return 0


def handle_pull_up(args: Namespace) -> int:
    quiet = getattr(args, "quiet", False)
    if not quiet:
        step("Pulling and restarting main app stack")
    if args.sudo:
        run_remote_command(
            remote_command=build_remote_prepare_dir_command(args.remote_dir, use_sudo=True),
            remote_user=args.remote_user,
            remote_host=args.remote_host,
            ssh_key=args.ssh_key,
            dry_run=args.dry_run,
            show_progress=not quiet,
            show_command=not quiet,
        )
    remote_command = build_remote_compose_command(
        args.remote_dir,
        args.env_file_name,
        args.secrets_env_name,
        bootstrap_secrets_from_example_name="env.prod.example",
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
        success("Remote deploy command completed.")
    return 0


def handle_main_release(args: Namespace) -> int:
    quiet = getattr(args, "quiet", False)
    if not quiet:
        step("Deploying main app release")
    config = _app_config(args)
    tag = resolve_tag(config, args.tag)
    output = config.release_dir / args.env_file_name
    write_release_env(config, output, tag)
    sync_args = Namespace(
        env_file=str(output),
        remote_dir=args.remote_dir,
        remote_user=args.remote_user,
        remote_host=args.remote_host,
        ssh_key=args.ssh_key,
        sudo=args.sudo,
        dry_run=args.dry_run,
        repo_root=getattr(args, "repo_root", None),
        quiet=quiet,
    )
    handle_sync_assets(sync_args)
    pull_args = Namespace(
        remote_dir=args.remote_dir,
        env_file_name=args.env_file_name,
        secrets_env_name=args.secrets_env_name,
        remote_user=args.remote_user,
        remote_host=args.remote_host,
        ssh_key=args.ssh_key,
        sudo=args.sudo,
        dry_run=args.dry_run,
        quiet=quiet,
    )
    handle_pull_up(pull_args)
    if not quiet:
        success(f"Main app release completed for tag {tag}.")
    return 0


def handle_ocr_sync_assets(args: Namespace) -> int:
    quiet = getattr(args, "quiet", False)
    if not quiet:
        step("Syncing OCR release assets")
    config = _app_config(args)
    env_file = Path(args.env_file)
    if not env_file.is_absolute():
        env_file = config.root_dir / env_file
    run_remote_command(
        remote_command=build_remote_prepare_dir_command(args.remote_dir, use_sudo=args.sudo),
        remote_user=args.remote_user,
        remote_host=args.remote_host,
        ssh_key=args.ssh_key,
        dry_run=args.dry_run,
        show_progress=not quiet,
        show_command=not quiet,
    )
    extra_files = [config.ocr_env_example_file]
    if config.ocr_env_file.exists():
        extra_files.append(config.ocr_env_file)
    sync_assets(
        root_dir=config.root_dir,
        compose_file=config.ocr_compose_file,
        env_file=env_file,
        extra_files=extra_files,
        remote_dir=args.remote_dir,
        remote_user=args.remote_user,
        remote_host=args.remote_host,
        ssh_key=args.ssh_key,
        dry_run=args.dry_run,
        show_progress=not quiet,
        show_command=not quiet,
    )
    if not quiet:
        success("OCR asset sync completed.")
    return 0


def handle_ocr_pull_up(args: Namespace) -> int:
    quiet = getattr(args, "quiet", False)
    if not quiet:
        step("Pulling and restarting OCR stack")
    if args.sudo:
        run_remote_command(
            remote_command=build_remote_prepare_dir_command(args.remote_dir, use_sudo=True),
            remote_user=args.remote_user,
            remote_host=args.remote_host,
            ssh_key=args.ssh_key,
            dry_run=args.dry_run,
            show_progress=not quiet,
            show_command=not quiet,
        )
    remote_command = build_remote_compose_command(
        args.remote_dir,
        args.env_file_name,
        args.secrets_env_name,
        "docker-compose.vm.yml",
        ensure_remote_dir=True,
        bootstrap_secrets_from_example_name="ocr.env.example",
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
        success("OCR remote deploy command completed.")
    return 0


def handle_ocr_release(args: Namespace) -> int:
    quiet = getattr(args, "quiet", False)
    if not quiet:
        step("Deploying OCR release")
    config = _app_config(args)
    tag = resolve_tag(config, args.tag)
    env_file_name = args.env_file_name
    env_file_path = config.release_dir / env_file_name
    write_ocr_release_env(config, env_file_path, tag)

    run_remote_command(
        remote_command=build_remote_prepare_dir_command(args.remote_dir, use_sudo=args.sudo),
        remote_user=args.remote_user,
        remote_host=args.remote_host,
        ssh_key=args.ssh_key,
        dry_run=args.dry_run,
        show_progress=not quiet,
        show_command=not quiet,
    )

    sync_assets(
        root_dir=config.root_dir,
        compose_file=config.ocr_compose_file,
        env_file=env_file_path,
        extra_files=[config.ocr_env_example_file],
        remote_dir=args.remote_dir,
        remote_user=args.remote_user,
        remote_host=args.remote_host,
        ssh_key=args.ssh_key,
        dry_run=args.dry_run,
        show_progress=not quiet,
        show_command=not quiet,
    )

    remote_command = build_remote_compose_command(
        args.remote_dir,
        env_file_name,
        args.secrets_env_name,
        "docker-compose.vm.yml",
        ensure_remote_dir=True,
        bootstrap_secrets_from_example_name="ocr.env.example",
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
        success(f"OCR release completed for tag {tag}.")
    return 0
