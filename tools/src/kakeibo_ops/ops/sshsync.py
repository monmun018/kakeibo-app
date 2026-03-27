from __future__ import annotations

import os
import shlex
import subprocess
import tempfile
from pathlib import Path
from typing import Iterable

from ..output import command as print_command, detail, step, success, warn


class SyncConfigError(RuntimeError):
    """Raised when required sync configuration is missing."""


def required_env(name: str, explicit_value: str | None = None) -> str:
    value = explicit_value or os.environ.get(name)
    if not value:
        raise SyncConfigError(f"{name} is required.")
    return value


def build_rsync_command(
    *,
    src_dir: str | Path,
    target_dir: str,
    remote_user: str,
    remote_host: str,
    ssh_key: str | None,
    delete: bool = True,
    dry_run: bool = False,
) -> list[str]:
    command = [
        "rsync",
        "-az",
    ]
    ssh_command = "ssh -o StrictHostKeyChecking=accept-new"
    if ssh_key:
        ssh_command += f" -i {ssh_key}"
    command.extend(["-e", ssh_command])
    if delete:
        command.append("--delete")
    if dry_run:
        command.extend(["--dry-run", "--itemize-changes"])
    command.extend([str(src_dir), f"{remote_user}@{remote_host}:{target_dir}"])
    return command


def sync_dir(
    *,
    src_dir: str | Path,
    target_dir: str,
    remote_user: str | None = None,
    remote_host: str | None = None,
    ssh_key: str | None = None,
    delete: bool = True,
    dry_run: bool = False,
    show_progress: bool = True,
    show_command: bool = True,
) -> None:
    if show_progress:
        step("Syncing directory to remote host")
        detail(f"source={src_dir}")
        detail(f"target={target_dir}")
    rsync_command = build_rsync_command(
        src_dir=src_dir,
        target_dir=target_dir,
        remote_user=required_env("REMOTE_USER", remote_user),
        remote_host=required_env("REMOTE_HOST", remote_host),
        ssh_key=ssh_key or os.environ.get("SSH_KEY"),
        delete=delete,
        dry_run=dry_run,
    )
    command_text = " ".join(rsync_command)
    if show_command:
        print_command(command_text)
    if not dry_run:
        result = subprocess.run(rsync_command, check=False, capture_output=not show_command, text=True)
        if result.returncode != 0:
            failure_message = f"Remote sync failed.\nCommand: {command_text}"
            stderr = (result.stderr or "").strip()
            if stderr:
                failure_message += f"\n{stderr}"
            raise RuntimeError(failure_message)
    else:
        if show_progress:
            warn("remote sync skipped in dry-run mode")
    if show_progress:
        success("Remote sync completed.")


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


def _friendly_ssh_error(*, host: str, ssh_key: str | None, stderr: str) -> str:
    normalized = stderr.strip()
    if "Host key verification failed" in normalized:
        return (
            f"SSH host key verification failed for {host}. "
            "New hosts are auto-accepted now, so this usually means a changed or stale entry in ~/.ssh/known_hosts. "
            f"Fix it with `ssh-keygen -R {host}` and retry."
        )
    if "Permission denied" in normalized:
        if ssh_key:
            return (
                f"SSH authentication failed for {host} using key {ssh_key}. "
                "If the key is passphrase-protected, load it first with `ssh-add`."
            )
        return f"SSH authentication failed for {host}. Check your SSH key or agent setup."
    if "Operation timed out" in normalized or "Connection timed out" in normalized:
        return f"SSH connection to {host} timed out. Check network reachability, firewall rules, and the VM external IP."
    if "No route to host" in normalized:
        return f"SSH connection to {host} has no route. Check networking, firewall rules, and the VM external IP."
    if normalized:
        return f"SSH command failed for {host}: {normalized}"
    return f"SSH command failed for {host}."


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


def check_remote_connection(
    *,
    remote_user: str | None = None,
    remote_host: str | None = None,
    ssh_key: str | None = None,
    dry_run: bool = False,
    show_progress: bool = True,
    show_command: bool = True,
) -> None:
    if show_progress:
        step("Checking remote SSH connectivity")
    host = required_env("REMOTE_HOST", remote_host)
    user = required_env("REMOTE_USER", remote_user)
    if show_progress:
        detail(f"host={host}")
    ssh_command = build_ssh_command(
        remote_user=user,
        remote_host=host,
        ssh_key=ssh_key or os.environ.get("SSH_KEY"),
        remote_command="true",
        batch_mode=True,
        connect_timeout_seconds=10,
    )
    command_text = " ".join(ssh_command)
    if show_command:
        print_command(command_text)
    if not dry_run:
        result = subprocess.run(ssh_command, check=False, capture_output=not show_command, text=True)
        if result.returncode != 0:
            raise RuntimeError(
                _friendly_ssh_error(
                    host=host,
                    ssh_key=ssh_key or os.environ.get("SSH_KEY"),
                    stderr=result.stderr,
                )
            )
    else:
        if show_progress:
            warn("SSH connectivity check skipped in dry-run mode")
    if show_progress:
        success("Remote SSH connectivity check completed.")


def build_remote_prepare_dir_command(remote_dir: str, *, use_sudo: bool = False) -> str:
    remote_dir_quoted = shlex.quote(remote_dir.rstrip("/"))
    if not use_sudo:
        return f"mkdir -p {remote_dir_quoted}"
    return (
        f"sudo mkdir -p {remote_dir_quoted} && "
        f"sudo chown -R \"$(id -un):$(id -gn)\" {remote_dir_quoted}"
    )


def sync_assets(
    *,
    root_dir: Path,
    compose_file: Path,
    env_file: Path,
    extra_files: Iterable[Path] = (),
    remote_dir: str,
    remote_user: str | None = None,
    remote_host: str | None = None,
    ssh_key: str | None = None,
    delete: bool = False,
    dry_run: bool = False,
    show_progress: bool = True,
    show_command: bool = True,
) -> None:
    with tempfile.TemporaryDirectory() as tmp:
        staging_dir = Path(tmp)
        (staging_dir / compose_file.name).write_text(compose_file.read_text())
        (staging_dir / env_file.name).write_text(env_file.read_text())
        for extra_file in extra_files:
            (staging_dir / extra_file.name).write_text(extra_file.read_text())
        sync_dir(
            src_dir=f"{staging_dir}/",
            target_dir=remote_dir.rstrip("/"),
            remote_user=remote_user,
            remote_host=remote_host,
            ssh_key=ssh_key,
            delete=delete,
            dry_run=dry_run,
            show_progress=show_progress,
            show_command=show_command,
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
