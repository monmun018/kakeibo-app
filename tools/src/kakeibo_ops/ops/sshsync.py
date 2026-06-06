from __future__ import annotations

import os
import shlex
import subprocess

from ..output import command as print_command, detail, step, success, warn


class SyncConfigError(RuntimeError):
    """Raised when required sync configuration is missing."""


def required_env(name: str, explicit_value: str | None = None) -> str:
    value = explicit_value or os.environ.get(name)
    if not value:
        raise SyncConfigError(f"{name} is required.")
    return value


def build_ssh_command(
    *,
    remote_user: str,
    remote_host: str,
    ssh_key: str | None,
    remote_command: str,
    batch_mode: bool = False,
    connect_timeout_seconds: int | None = None,
) -> list[str]:
    command = ["ssh", "-o", "StrictHostKeyChecking=accept-new"]
    if batch_mode:
        command.extend(["-o", "BatchMode=yes"])
    if connect_timeout_seconds is not None:
        command.extend(["-o", f"ConnectTimeout={connect_timeout_seconds}"])
    if ssh_key:
        command.extend(["-i", ssh_key])
    command.extend([f"{remote_user}@{remote_host}", remote_command])
    return command


def run_remote_command(
    *,
    remote_command: str,
    remote_user: str | None = None,
    remote_host: str | None = None,
    ssh_key: str | None = None,
    dry_run: bool = False,
    show_progress: bool = True,
    show_command: bool = True,
) -> None:
    if show_progress:
        step("Running remote command")
    ssh_command = build_ssh_command(
        remote_user=required_env("REMOTE_USER", remote_user),
        remote_host=required_env("REMOTE_HOST", remote_host),
        ssh_key=ssh_key or os.environ.get("SSH_KEY"),
        remote_command=remote_command,
    )
    command_text = " ".join(ssh_command)
    if show_command:
        print_command(command_text)
    if not dry_run:
        result = subprocess.run(ssh_command, check=False, capture_output=not show_command, text=True)
        if result.returncode != 0:
            failure_message = f"Remote command failed.\nCommand: {command_text}"
            stderr = (result.stderr or "").strip()
            if stderr:
                failure_message += f"\n{stderr}"
            raise RuntimeError(failure_message)
    else:
        if show_progress:
            warn("remote command skipped in dry-run mode")
    if show_progress:
        success("Remote command completed.")


def build_remote_prepare_dir_command(remote_dir: str, *, use_sudo: bool = False) -> str:
    remote_dir_quoted = shlex.quote(remote_dir.rstrip("/"))
    if not use_sudo:
        return f"mkdir -p {remote_dir_quoted}"
    return (
        f"sudo mkdir -p {remote_dir_quoted} && "
        f"sudo chown -R \"$(id -un):$(id -gn)\" {remote_dir_quoted}"
    )


def build_remote_compose_command(
    remote_dir: str,
    env_file_name: str,
    secrets_env_name: str = ".env.prod",
    compose_file_name: str = "docker-compose.prod.yml",
    ensure_remote_dir: bool = False,
    bootstrap_secrets_from_example_name: str | None = None,
) -> str:
    remote_dir_quoted = shlex.quote(remote_dir.rstrip("/"))
    env_file_quoted = shlex.quote(f"./{env_file_name}")
    secrets_env_quoted = shlex.quote(f"./{secrets_env_name}")
    compose_file_quoted = shlex.quote(compose_file_name)
    prefix = ""
    if ensure_remote_dir:
        prefix = f"mkdir -p {remote_dir_quoted} && "

    bootstrap = ""
    if bootstrap_secrets_from_example_name:
        example_env_quoted = shlex.quote(f"./{bootstrap_secrets_from_example_name}")
        bootstrap = (
            f"if [ ! -f {secrets_env_quoted} ] && [ -f {example_env_quoted} ]; "
            f"then cp {example_env_quoted} {secrets_env_quoted}; fi && "
        )

    return (
        f"{prefix}cd {remote_dir_quoted} && "
        f"{bootstrap}"
        "set -a && "
        f"if [ -f {secrets_env_quoted} ]; then . {secrets_env_quoted}; fi && "
        f". {env_file_quoted} && "
        "set +a && "
        f"docker compose -f {compose_file_quoted} pull && "
        f"docker compose -f {compose_file_quoted} up -d --remove-orphans"
    )
