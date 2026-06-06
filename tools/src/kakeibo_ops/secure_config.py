from __future__ import annotations

from dataclasses import dataclass
from datetime import datetime
import json
import os
from pathlib import Path
import re
import sqlite3

from cryptography.fernet import Fernet, InvalidToken


CONFIG_DIR = Path.home() / ".kakeibo_ops"
CONFIG_DB = CONFIG_DIR / "config.sqlite3"
CONFIG_KEY = CONFIG_DIR / "config.key"
GITHUB_TOKEN_KEY = "github_access_token"
GITHUB_TOKEN_LAST4_KEY = "github_access_token_last4"
GITHUB_TOKEN_UPDATED_AT_KEY = "github_access_token_updated_at"
ENV_SETTING_PREFIX = "env_setting:"
ENV_SETTING_LAST4_PREFIX = "env_setting_last4:"
ENV_SETTING_UPDATED_AT_PREFIX = "env_setting_updated_at:"
ENV_SETTING_SOURCE_PREFIX = "env_setting_source:"
ENV_SETTING_KEY_RE = re.compile(r"^[A-Za-z_][A-Za-z0-9_]*$")
ENV_SETTING_VERSION_LIMIT = 20


@dataclass(frozen=True)
class GitHubTokenStatus:
    configured: bool
    last4: str = ""
    updated_at: str = ""


@dataclass(frozen=True)
class EnvSettingStatus:
    key: str
    configured: bool
    last4: str = ""
    updated_at: str = ""
    source: str = ""


@dataclass(frozen=True)
class EnvSettingVersion:
    id: int
    name: str
    created_at: str


class SecureConfigError(RuntimeError):
    pass


def ensure_config_dir() -> None:
    CONFIG_DIR.mkdir(mode=0o700, parents=True, exist_ok=True)
    os.chmod(CONFIG_DIR, 0o700)


def load_or_create_key() -> bytes:
    ensure_config_dir()
    if CONFIG_KEY.exists():
        os.chmod(CONFIG_KEY, 0o600)
        return CONFIG_KEY.read_bytes().strip()
    key = Fernet.generate_key()
    CONFIG_KEY.write_bytes(key)
    os.chmod(CONFIG_KEY, 0o600)
    return key


def connect_config_db() -> sqlite3.Connection:
    ensure_config_dir()
    connection = sqlite3.connect(CONFIG_DB)
    connection.execute(
        """
        create table if not exists secure_settings (
            key text primary key,
            value text not null,
            updated_at text not null
        )
        """
    )
    connection.execute(
        """
        create table if not exists env_setting_versions (
            id integer primary key autoincrement,
            version_name text not null,
            payload text not null,
            created_at text not null
        )
        """
    )
    return connection


def encrypt_secret(value: str) -> str:
    return Fernet(load_or_create_key()).encrypt(value.encode("utf-8")).decode("ascii")


def decrypt_secret(value: str) -> str:
    try:
        return Fernet(load_or_create_key()).decrypt(value.encode("ascii")).decode("utf-8")
    except InvalidToken as exc:
        raise SecureConfigError("Stored secret cannot be decrypted with the current local key.") from exc


def set_setting(key: str, value: str) -> None:
    now = datetime.now().isoformat(timespec="seconds")
    with connect_config_db() as connection:
        connection.execute(
            """
            insert into secure_settings(key, value, updated_at)
            values (?, ?, ?)
            on conflict(key) do update set value = excluded.value, updated_at = excluded.updated_at
            """,
            (key, value, now),
        )


def get_setting(key: str) -> tuple[str, str] | None:
    with connect_config_db() as connection:
        row = connection.execute(
            "select value, updated_at from secure_settings where key = ?",
            (key,),
        ).fetchone()
    if row is None:
        return None
    return str(row[0]), str(row[1])


def delete_setting(key: str) -> None:
    with connect_config_db() as connection:
        connection.execute("delete from secure_settings where key = ?", (key,))


def save_github_access_token(token: str) -> GitHubTokenStatus:
    clean_token = token.strip()
    if not clean_token:
        raise SecureConfigError("GitHub access token is required.")
    encrypted = encrypt_secret(clean_token)
    last4 = clean_token[-4:]
    now = datetime.now().isoformat(timespec="seconds")
    with connect_config_db() as connection:
        connection.executemany(
            """
            insert into secure_settings(key, value, updated_at)
            values (?, ?, ?)
            on conflict(key) do update set value = excluded.value, updated_at = excluded.updated_at
            """,
            [
                (GITHUB_TOKEN_KEY, encrypted, now),
                (GITHUB_TOKEN_LAST4_KEY, last4, now),
                (GITHUB_TOKEN_UPDATED_AT_KEY, now, now),
            ],
        )
    return GitHubTokenStatus(configured=True, last4=last4, updated_at=now)


def load_github_access_token() -> str | None:
    row = get_setting(GITHUB_TOKEN_KEY)
    if row is None:
        return None
    return decrypt_secret(row[0])


def github_token_status() -> GitHubTokenStatus:
    token_row = get_setting(GITHUB_TOKEN_KEY)
    if token_row is None:
        return GitHubTokenStatus(configured=False)
    last4 = get_setting(GITHUB_TOKEN_LAST4_KEY)
    updated_at = get_setting(GITHUB_TOKEN_UPDATED_AT_KEY)
    return GitHubTokenStatus(
        configured=True,
        last4=last4[0] if last4 else "",
        updated_at=updated_at[0] if updated_at else token_row[1],
    )


def delete_github_access_token() -> None:
    delete_setting(GITHUB_TOKEN_KEY)
    delete_setting(GITHUB_TOKEN_LAST4_KEY)
    delete_setting(GITHUB_TOKEN_UPDATED_AT_KEY)


def parse_env_key_values(content: str) -> dict[str, str]:
    settings: dict[str, str] = {}
    for line_number, raw_line in enumerate(content.splitlines(), start=1):
        line = raw_line.strip()
        if not line or line.startswith("#"):
            continue
        if line.startswith("export "):
            line = line[len("export ") :].lstrip()
        if "=" not in line:
            raise SecureConfigError(f"Invalid .env line {line_number}: missing '='.")
        key, value = line.split("=", 1)
        key = key.strip()
        if not ENV_SETTING_KEY_RE.match(key):
            raise SecureConfigError(f"Invalid .env key on line {line_number}: {key!r}.")
        settings[key] = _strip_env_value(value.strip())
    return settings


def _strip_env_value(value: str) -> str:
    if len(value) >= 2 and value[0] == value[-1] and value[0] in {"'", '"'}:
        return value[1:-1]
    return value


def save_env_settings(settings: dict[str, str], *, source: str = "") -> list[EnvSettingStatus]:
    now = datetime.now().isoformat(timespec="seconds")
    clean_source = source.strip()
    statuses: list[EnvSettingStatus] = []
    rows: list[tuple[str, str, str]] = []
    for key, value in sorted(settings.items()):
        clean_key = key.strip()
        if not ENV_SETTING_KEY_RE.match(clean_key):
            raise SecureConfigError(f"Invalid .env key: {clean_key!r}.")
        clean_value = str(value)
        encrypted = encrypt_secret(clean_value)
        last4 = clean_value[-4:] if clean_value else ""
        rows.extend(
            [
                (ENV_SETTING_PREFIX + clean_key, encrypted, now),
                (ENV_SETTING_LAST4_PREFIX + clean_key, last4, now),
                (ENV_SETTING_UPDATED_AT_PREFIX + clean_key, now, now),
                (ENV_SETTING_SOURCE_PREFIX + clean_key, clean_source, now),
            ]
        )
        statuses.append(
            EnvSettingStatus(
                key=clean_key,
                configured=True,
                last4=last4,
                updated_at=now,
                source=clean_source,
            )
        )
    with connect_config_db() as connection:
        connection.executemany(
            """
            insert into secure_settings(key, value, updated_at)
            values (?, ?, ?)
            on conflict(key) do update set value = excluded.value, updated_at = excluded.updated_at
            """,
            rows,
        )
    save_env_settings_version()
    return statuses


def import_env_settings(content: str, *, source: str = "") -> list[EnvSettingStatus]:
    settings = parse_env_key_values(content)
    if not settings:
        raise SecureConfigError("No .env settings were found to import.")
    return save_env_settings(settings, source=source)


def list_env_settings() -> list[EnvSettingStatus]:
    with connect_config_db() as connection:
        rows = connection.execute(
            """
            select key, updated_at
            from secure_settings
            where key like ?
            order by lower(substr(key, ?))
            """,
            (ENV_SETTING_PREFIX + "%", len(ENV_SETTING_PREFIX) + 1),
        ).fetchall()
        statuses: list[EnvSettingStatus] = []
        for row in rows:
            key = str(row[0]).removeprefix(ENV_SETTING_PREFIX)
            last4 = connection.execute(
                "select value from secure_settings where key = ?",
                (ENV_SETTING_LAST4_PREFIX + key,),
            ).fetchone()
            updated_at = connection.execute(
                "select value from secure_settings where key = ?",
                (ENV_SETTING_UPDATED_AT_PREFIX + key,),
            ).fetchone()
            source = connection.execute(
                "select value from secure_settings where key = ?",
                (ENV_SETTING_SOURCE_PREFIX + key,),
            ).fetchone()
            statuses.append(
                EnvSettingStatus(
                    key=key,
                    configured=True,
                    last4=str(last4[0]) if last4 else "",
                    updated_at=str(updated_at[0]) if updated_at else str(row[1]),
                    source=str(source[0]) if source else "",
                )
            )
    return statuses


def current_env_settings() -> dict[str, str]:
    values: dict[str, str] = {}
    for setting in list_env_settings():
        value = load_env_setting(setting.key)
        if value is not None:
            values[setting.key] = value
    return values


def save_env_settings_version() -> EnvSettingVersion:
    settings = current_env_settings()
    if not settings:
        raise SecureConfigError("No VM .env settings are stored to version.")
    now = datetime.now()
    version_name = now.strftime("%Y_%m_%d_%H_%M_%S")
    created_at = now.isoformat(timespec="seconds")
    payload = encrypt_secret(json.dumps(settings, sort_keys=True))
    with connect_config_db() as connection:
        cursor = connection.execute(
            """
            insert into env_setting_versions(version_name, payload, created_at)
            values (?, ?, ?)
            """,
            (version_name, payload, created_at),
        )
        _prune_env_setting_versions(connection)
        version_id = int(cursor.lastrowid)
    return EnvSettingVersion(id=version_id, name=version_name, created_at=created_at)


def _prune_env_setting_versions(connection: sqlite3.Connection) -> None:
    connection.execute(
        """
        delete from env_setting_versions
        where id not in (
            select id
            from env_setting_versions
            order by id desc
            limit ?
        )
        """,
        (ENV_SETTING_VERSION_LIMIT,),
    )


def list_env_setting_versions() -> list[EnvSettingVersion]:
    with connect_config_db() as connection:
        rows = connection.execute(
            """
            select id, version_name, created_at
            from env_setting_versions
            order by id desc
            """
        ).fetchall()
    return [EnvSettingVersion(id=int(row[0]), name=str(row[1]), created_at=str(row[2])) for row in rows]


def rollback_env_settings_version(version_id: int) -> list[EnvSettingStatus]:
    with connect_config_db() as connection:
        row = connection.execute(
            "select version_name, payload from env_setting_versions where id = ?",
            (version_id,),
        ).fetchone()
    if row is None:
        raise SecureConfigError("Config version not found.")
    payload = json.loads(decrypt_secret(str(row[1])))
    if not isinstance(payload, dict):
        raise SecureConfigError("Stored config version is invalid.")
    settings = {str(key): str(value) for key, value in payload.items()}
    _replace_env_settings(settings, source=f"rollback:{row[0]}")
    return list_env_settings()


def _replace_env_settings(settings: dict[str, str], *, source: str) -> None:
    for key in settings:
        if not ENV_SETTING_KEY_RE.match(key):
            raise SecureConfigError(f"Invalid .env key in version: {key!r}.")
    now = datetime.now().isoformat(timespec="seconds")
    rows: list[tuple[str, str, str]] = []
    for key, value in sorted(settings.items()):
        encrypted = encrypt_secret(value)
        last4 = value[-4:] if value else ""
        rows.extend(
            [
                (ENV_SETTING_PREFIX + key, encrypted, now),
                (ENV_SETTING_LAST4_PREFIX + key, last4, now),
                (ENV_SETTING_UPDATED_AT_PREFIX + key, now, now),
                (ENV_SETTING_SOURCE_PREFIX + key, source, now),
            ]
        )
    with connect_config_db() as connection:
        connection.execute("delete from secure_settings where key like ?", (ENV_SETTING_PREFIX + "%",))
        connection.execute("delete from secure_settings where key like ?", (ENV_SETTING_LAST4_PREFIX + "%",))
        connection.execute("delete from secure_settings where key like ?", (ENV_SETTING_UPDATED_AT_PREFIX + "%",))
        connection.execute("delete from secure_settings where key like ?", (ENV_SETTING_SOURCE_PREFIX + "%",))
        connection.executemany(
            """
            insert into secure_settings(key, value, updated_at)
            values (?, ?, ?)
            """,
            rows,
        )


def render_env_settings_file() -> str:
    lines: list[str] = []
    for setting in list_env_settings():
        value = load_env_setting(setting.key)
        if value is None:
            continue
        lines.append(f"{setting.key}={_quote_env_value(value)}")
    if not lines:
        raise SecureConfigError("No VM .env settings are stored. Import a .env file on the Config page first.")
    return "\n".join(lines) + "\n"


def _quote_env_value(value: str) -> str:
    if value == "":
        return '""'
    if any(char.isspace() for char in value) or any(char in value for char in ['"', "'", "#"]):
        escaped = value.replace("\\", "\\\\").replace('"', '\\"')
        return f'"{escaped}"'
    return value


def load_env_setting(key: str) -> str | None:
    clean_key = key.strip()
    if not ENV_SETTING_KEY_RE.match(clean_key):
        raise SecureConfigError(f"Invalid .env key: {clean_key!r}.")
    row = get_setting(ENV_SETTING_PREFIX + clean_key)
    if row is None:
        return None
    return decrypt_secret(row[0])


def delete_env_setting(key: str) -> None:
    clean_key = key.strip()
    if not ENV_SETTING_KEY_RE.match(clean_key):
        raise SecureConfigError(f"Invalid .env key: {clean_key!r}.")
    delete_setting(ENV_SETTING_PREFIX + clean_key)
    delete_setting(ENV_SETTING_LAST4_PREFIX + clean_key)
    delete_setting(ENV_SETTING_UPDATED_AT_PREFIX + clean_key)
    delete_setting(ENV_SETTING_SOURCE_PREFIX + clean_key)
    if list_env_settings():
        save_env_settings_version()
