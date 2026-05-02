from __future__ import annotations

import os
import platform
import shutil
import subprocess
from dataclasses import dataclass
from pathlib import Path

from ..config import AppConfig
from ..output import command as print_command, detail, step, success, warn


class ImageConfigError(RuntimeError):
    """Raised when image config or service selection is invalid."""


@dataclass(frozen=True)
class ImageTarget:
    service: str
    dockerfile: Path
    context_dir: Path
    image_name: str
    lambda_container: bool = False


def supported_targets(config: AppConfig) -> dict[str, ImageTarget]:
    root = config.root_dir
    return {
        "backend": ImageTarget("backend", root / "backend" / "Dockerfile", root / "backend", "backend"),
        "frontend": ImageTarget("frontend", root / "frontend" / "Dockerfile", root / "frontend", "frontend"),
        "receipt-ocr": ImageTarget(
            "receipt-ocr",
            root / "ocr-service" / "Dockerfile",
            root / "ocr-service",
            "receipt-ocr",
            lambda_container=True,
        ),
    }


def default_release_tag(config: AppConfig) -> str:
    result = subprocess.run(
        ["git", "-C", str(config.root_dir), "rev-parse", "--short", "HEAD"],
        check=True,
        capture_output=True,
        text=True,
    )
    tag = result.stdout.strip()
    if not tag:
        raise ImageConfigError("Could not determine default release tag from git.")
    return tag


def resolve_tag(config: AppConfig, tag: str | None) -> str:
    return tag or default_release_tag(config)


def resolve_registry_parts() -> tuple[str, str, str]:
    registry = os.environ.get("OCI_REGISTRY", "").strip()
    namespace = os.environ.get("OCI_NAMESPACE", "").strip()
    prefix = os.environ.get("OCI_REPOSITORY_PREFIX", "").strip().strip("/")
    if not registry or not namespace:
        raise ImageConfigError("OCI_REGISTRY and OCI_NAMESPACE are required.")
    return registry.rstrip("/"), namespace.strip("/"), prefix


def resolve_service_account_key_file() -> Path | None:
    raw_value = os.environ.get("OCI_SERVICE_ACCOUNT_KEY_FILE", "").strip()
    if not raw_value:
        return None
    return Path(raw_value).expanduser()


def resolve_target_platform() -> str:
    return os.environ.get("OCI_TARGET_PLATFORM", "linux/amd64").strip() or "linux/amd64"


def resolve_docker_command() -> list[str]:
    return [shutil.which("docker") or "docker"]


def should_use_buildx() -> bool:
    return platform.system() == "Darwin"


def should_use_buildx_for_target(target: ImageTarget) -> bool:
    return target.lambda_container or should_use_buildx()


def resolve_target_platform_for_target(target: ImageTarget) -> str:
    if target.lambda_container:
        return "linux/amd64"
    return resolve_target_platform()


def lambda_build_flags(target: ImageTarget) -> list[str]:
    return ["--provenance=false"] if target.lambda_container else []


def resolve_buildx_command() -> list[str]:
    standalone = shutil.which("docker-buildx")
    if standalone:
        return [standalone]

    docker = shutil.which("docker") or "docker"
    try:
        result = subprocess.run(
            [docker, "buildx", "version"],
            check=False,
            capture_output=True,
            text=True,
        )
    except OSError as exc:
        raise ImageConfigError("docker-buildx or docker buildx is required for image builds.") from exc

    if result.returncode == 0:
        return [docker, "buildx"]

    raise ImageConfigError("docker-buildx or docker buildx is required for image builds.")


def select_targets(config: AppConfig, services: list[str] | None) -> list[ImageTarget]:
    targets = supported_targets(config)
    if not services:
        return list(targets.values())

    selected: list[ImageTarget] = []
    for service in services:
        if service not in targets:
            raise ImageConfigError(f"Unsupported service: {service}")
        selected.append(targets[service])
    return selected


def resolve_registry_login_server() -> str:
    registry, _, _ = resolve_registry_parts()
    if registry.startswith("http://") or registry.startswith("https://"):
        return registry
    return f"https://{registry}"


def authenticate_registry_if_needed(*, dry_run: bool = False) -> None:
    authenticate_registry_if_needed_with_options(dry_run=dry_run)


def authenticate_registry_if_needed_with_options(
    *,
    dry_run: bool = False,
    show_progress: bool = True,
    show_command: bool = True,
) -> None:
    key_file = resolve_service_account_key_file()
    if key_file is None:
        return
    if not key_file.exists():
        raise ImageConfigError(f"OCI service account key file does not exist: {key_file}")

    command = [
        *resolve_docker_command(),
        "login",
        "-u",
        "_json_key",
        "--password-stdin",
        resolve_registry_login_server(),
    ]
    if show_progress:
        step("Authenticating OCI registry")
        detail(f"registry={resolve_registry_login_server()}")
        detail(f"key_file={key_file}")
    if show_command:
        print_command(" ".join(command))
    if not dry_run:
        result = subprocess.run(
            command,
            input=key_file.read_text(),
            text=True,
            check=False,
            capture_output=not show_command,
        )
        if result.returncode != 0:
            failure_message = f"OCI registry authentication failed.\nCommand: {' '.join(command)}"
            stderr = (result.stderr or "").strip()
            if stderr:
                failure_message += f"\n{stderr}"
            raise RuntimeError(failure_message)
    if show_progress:
        success("OCI registry authentication completed.")


def image_ref(config: AppConfig, service: str, tag: str) -> str:
    registry, namespace, prefix = resolve_registry_parts()
    target = supported_targets(config).get(service)
    if target is None:
        raise ImageConfigError(f"Unsupported service: {service}")
    path_parts = [registry, namespace]
    if prefix:
        path_parts.append(prefix)
    path_parts.append(target.image_name)
    return "/".join(path_parts) + f":{tag}"


def build_image_command(config: AppConfig, service: str, tag: str) -> list[str]:
    target = supported_targets(config).get(service)
    if target is None:
        raise ImageConfigError(f"Unsupported service: {service}")
    if should_use_buildx_for_target(target):
        return [
            *resolve_buildx_command(),
            "build",
            "--platform",
            resolve_target_platform_for_target(target),
            *lambda_build_flags(target),
            "--load",
            "-t",
            image_ref(config, service, tag),
            "-f",
            str(target.dockerfile),
            str(target.context_dir),
        ]
    return [
        *resolve_docker_command(),
        "build",
        "-t",
        image_ref(config, service, tag),
        "-f",
        str(target.dockerfile),
        str(target.context_dir),
    ]


def push_image_command(config: AppConfig, service: str, tag: str) -> list[str]:
    return [*resolve_docker_command(), "push", image_ref(config, service, tag)]


def publish_image_commands(config: AppConfig, service: str, tag: str) -> list[list[str]]:
    target = supported_targets(config).get(service)
    if target is None:
        raise ImageConfigError(f"Unsupported service: {service}")
    if should_use_buildx_for_target(target):
        return [[
            *resolve_buildx_command(),
            "build",
            "--platform",
            resolve_target_platform_for_target(target),
            *lambda_build_flags(target),
            "--push",
            "-t",
            image_ref(config, service, tag),
            "-f",
            str(target.dockerfile),
            str(target.context_dir),
        ]]
    return [
        build_image_command(config, service, tag),
        push_image_command(config, service, tag),
    ]


def _run_command(
    command: list[str],
    *,
    dry_run: bool,
    stream_logs: bool,
    show_command: bool,
    failure_summary: str,
    failure_hint: str | None = None,
) -> None:
    printable = " ".join(command)
    if show_command:
        print_command(printable)
    if dry_run:
        warn("dry-run mode enabled")
        return
    result = subprocess.run(command, check=False, text=True, capture_output=not stream_logs)
    if result.returncode != 0:
        message = f"{failure_summary}\nCommand: {printable}"
        stderr = (result.stderr or "").strip()
        stdout = (result.stdout or "").strip()
        if stderr:
            message += f"\n{stderr}"
        elif stdout:
            message += f"\n{stdout}"
        if failure_hint:
            message += f"\n{failure_hint}"
        raise RuntimeError(message)


def build_images(
    config: AppConfig,
    *,
    tag: str,
    services: list[str] | None = None,
    dry_run: bool = False,
    stream_logs: bool = False,
    show_command: bool = True,
) -> None:
    for target in select_targets(config, services):
        _run_command(
            build_image_command(config, target.service, tag),
            dry_run=dry_run,
            stream_logs=stream_logs,
            show_command=show_command or stream_logs,
            failure_summary=f"Build failed for {target.service}.",
            failure_hint="Run again with --stream-build-logs for full Docker output." if not stream_logs else None,
        )


def push_images(
    config: AppConfig,
    *,
    tag: str,
    services: list[str] | None = None,
    dry_run: bool = False,
    stream_logs: bool = False,
    show_command: bool = True,
) -> None:
    authenticate_registry_if_needed_with_options(dry_run=dry_run, show_progress=show_command, show_command=show_command)
    for target in select_targets(config, services):
        _run_command(
            push_image_command(config, target.service, tag),
            dry_run=dry_run,
            stream_logs=stream_logs,
            show_command=show_command or stream_logs,
            failure_summary=f"Push failed for {target.service}.",
            failure_hint="Run again with --stream-build-logs for full Docker output." if not stream_logs else None,
        )


def publish_images(
    config: AppConfig,
    *,
    tag: str,
    services: list[str] | None = None,
    dry_run: bool = False,
    stream_logs: bool = False,
    show_command: bool = True,
) -> None:
    build_images(
        config,
        tag=tag,
        services=services,
        dry_run=dry_run,
        stream_logs=stream_logs,
        show_command=show_command,
    )
    push_images(
        config,
        tag=tag,
        services=services,
        dry_run=dry_run,
        stream_logs=stream_logs,
        show_command=show_command,
    )
