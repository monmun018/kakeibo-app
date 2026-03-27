from __future__ import annotations

from pathlib import Path


class RepoRootError(RuntimeError):
    """Raised when repository root cannot be resolved."""


def resolve_repo_root(start: str | Path | None = None) -> Path:
    current = Path(start or Path.cwd()).resolve()
    if current.is_file():
        current = current.parent

    for candidate in (current, *current.parents):
        if (candidate / "docker-compose.prod.yml").is_file():
            return candidate

    raise RepoRootError(f"Could not locate repository root from {current}")
