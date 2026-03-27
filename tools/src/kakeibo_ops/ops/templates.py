from __future__ import annotations

from pathlib import Path


def load_template(path: Path) -> str:
    return path.read_text()


def render_template(path: Path, replacements: dict[str, str]) -> str:
    rendered = load_template(path)
    for key, value in replacements.items():
        rendered = rendered.replace(key, value)
    return rendered
