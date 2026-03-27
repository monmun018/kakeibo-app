from __future__ import annotations

from dataclasses import dataclass
from pathlib import Path

from .repo import resolve_repo_root


class DeployConfigError(RuntimeError):
    """Raised when deploy target configuration is invalid."""


@dataclass(frozen=True)
class AppConfig:
    root_dir: Path
    env_file: Path
    ocr_env_file: Path
    compose_file: Path
    ocr_compose_file: Path
    ocr_env_example_file: Path
    env_example_file: Path
    templates_dir: Path
    release_dir: Path
    backend_health_url: str
    ocr_health_url: str

    @classmethod
    def discover(cls, repo_root: str | Path | None = None) -> "AppConfig":
        root = resolve_repo_root(repo_root)
        return cls(
            root_dir=root,
            env_file=root / ".env.prod",
            ocr_env_file=root / "ocr-service" / "deploy" / "ocr.env",
            compose_file=root / "docker-compose.prod.yml",
            ocr_compose_file=root / "ocr-service" / "deploy" / "docker-compose.vm.yml",
            ocr_env_example_file=root / "ocr-service" / "deploy" / "ocr.env.example",
            env_example_file=root / "tools" / "templates" / "env.prod.example",
            templates_dir=root / "tools" / "templates",
            release_dir=root / ".release",
            backend_health_url="http://127.0.0.1:8080/actuator/health",
            ocr_health_url="http://127.0.0.1:8000/health",
        )


@dataclass(frozen=True)
class DeployTargetConfig:
    host: str
    user: str
    ssh_key: str | None
    remote_dir: str
    sudo: bool
    env_file_name: str
    secrets_env_name: str


@dataclass(frozen=True)
class DeployTargetsConfig:
    main: DeployTargetConfig
    ocr: DeployTargetConfig
    oci: "OciConfig | None" = None


@dataclass(frozen=True)
class OciConfig:
    registry: str
    namespace: str
    repository_prefix: str | None
    target_platform: str | None
    service_account_key_file: str | None


def _parse_scalar(raw_value: str) -> str | bool:
    value = raw_value.strip()
    if not value:
        return ""
    if value[0] == value[-1] and value[0] in {'"', "'"}:
        value = value[1:-1]
    lowered = value.lower()
    if lowered == "true":
        return True
    if lowered == "false":
        return False
    return value


def _parse_simple_yaml(path: Path) -> dict[str, dict[str, str | bool]]:
    sections: dict[str, dict[str, str | bool]] = {}
    current_section: str | None = None
    for line_number, raw_line in enumerate(path.read_text().splitlines(), start=1):
        line = raw_line.rstrip()
        stripped = line.strip()
        if not stripped or stripped.startswith("#"):
            continue
        if not line.startswith(" "):
            if not stripped.endswith(":"):
                raise DeployConfigError(f"Invalid YAML at line {line_number}: expected a section header.")
            current_section = stripped[:-1].strip()
            if not current_section:
                raise DeployConfigError(f"Invalid YAML at line {line_number}: empty section name.")
            sections[current_section] = {}
            continue
        if current_section is None:
            raise DeployConfigError(f"Invalid YAML at line {line_number}: key without a section.")
        key_value = stripped.split(":", maxsplit=1)
        if len(key_value) != 2:
            raise DeployConfigError(f"Invalid YAML at line {line_number}: expected key: value.")
        key = key_value[0].strip()
        value = _parse_scalar(key_value[1])
        if not key:
            raise DeployConfigError(f"Invalid YAML at line {line_number}: empty key.")
        sections[current_section][key] = value
    return sections


def _require_string(section_name: str, values: dict[str, str | bool], key: str) -> str:
    value = values.get(key)
    if value is None or not isinstance(value, str) or not value.strip():
        raise DeployConfigError(f"Deploy target '{section_name}' requires a non-empty '{key}'.")
    return value.strip()


def _optional_string(values: dict[str, str | bool], key: str) -> str | None:
    value = values.get(key)
    if value is None:
        return None
    if not isinstance(value, str):
        raise DeployConfigError(f"Deploy target field '{key}' must be a string.")
    normalized = value.strip()
    if not normalized:
        return None
    return str(Path(normalized).expanduser()) if key == "ssh_key" else normalized


def _optional_bool(values: dict[str, str | bool], key: str, default: bool) -> bool:
    value = values.get(key)
    if value is None:
        return default
    if not isinstance(value, bool):
        raise DeployConfigError(f"Deploy target field '{key}' must be true or false.")
    return value


def _build_target(section_name: str, values: dict[str, str | bool], *, defaults: dict[str, str]) -> DeployTargetConfig:
    return DeployTargetConfig(
        host=_require_string(section_name, values, "host"),
        user=_require_string(section_name, values, "user"),
        ssh_key=_optional_string(values, "ssh_key"),
        remote_dir=_optional_string(values, "remote_dir") or defaults["remote_dir"],
        sudo=_optional_bool(values, "sudo", False),
        env_file_name=_optional_string(values, "env_file_name") or defaults["env_file_name"],
        secrets_env_name=_optional_string(values, "secrets_env_name") or defaults["secrets_env_name"],
    )


def _build_oci_config(values: dict[str, str | bool]) -> OciConfig:
    return OciConfig(
        registry=_require_string("oci", values, "registry"),
        namespace=_require_string("oci", values, "namespace"),
        repository_prefix=_optional_string(values, "repository_prefix"),
        target_platform=_optional_string(values, "target_platform"),
        service_account_key_file=_optional_string(values, "service_account_key_file"),
    )


def load_deploy_targets(path: str | Path) -> DeployTargetsConfig:
    config_path = Path(path).expanduser()
    if not config_path.exists():
        raise DeployConfigError(f"Deploy targets file does not exist: {config_path}")

    parsed = _parse_simple_yaml(config_path)
    if "main" not in parsed:
        raise DeployConfigError("Deploy targets file must define a 'main' section.")
    if "ocr" not in parsed:
        raise DeployConfigError("Deploy targets file must define an 'ocr' section.")

    return DeployTargetsConfig(
        main=_build_target(
            "main",
            parsed["main"],
            defaults={
                "remote_dir": "/opt/kakeibo",
                "env_file_name": "prod.env",
                "secrets_env_name": ".env.prod",
            },
        ),
        ocr=_build_target(
            "ocr",
            parsed["ocr"],
            defaults={
                "remote_dir": "/opt/kakeibo-ocr",
                "env_file_name": "ocr.release.env",
                "secrets_env_name": "ocr.env",
            },
        ),
        oci=_build_oci_config(parsed["oci"]) if "oci" in parsed else None,
    )
