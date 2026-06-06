from __future__ import annotations

from dataclasses import dataclass
from pathlib import Path

from .repo import resolve_repo_root


@dataclass(frozen=True)
class AppConfig:
    root_dir: Path

    @classmethod
    def discover(cls, repo_root: str | Path | None = None) -> "AppConfig":
        root = resolve_repo_root(repo_root)
        return cls(root_dir=root)
