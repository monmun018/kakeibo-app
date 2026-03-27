from __future__ import annotations

from pathlib import Path

from ..config import AppConfig
from .images import image_ref
from .templates import render_template


def render_release_env(config: AppConfig, tag: str) -> str:
    template_path = config.templates_dir / "release.env.example"
    return render_template(
        template_path,
        {
            "__BACKEND_IMAGE__": image_ref(config, "backend", tag),
            "__FRONTEND_IMAGE__": image_ref(config, "frontend", tag),
            "__RECEIPT_OCR_IMAGE__": image_ref(config, "receipt-ocr", tag),
            "__RELEASE_TAG__": tag,
        },
    )


def render_ocr_release_env(config: AppConfig, tag: str) -> str:
    template_path = config.templates_dir / "ocr.release.env.example"
    return render_template(
        template_path,
        {
            "__RECEIPT_OCR_IMAGE__": image_ref(config, "receipt-ocr", tag),
            "__RELEASE_TAG__": tag,
        },
    )


def write_release_env(config: AppConfig, output_path: str | Path, tag: str) -> Path:
    output = Path(output_path)
    output.parent.mkdir(parents=True, exist_ok=True)
    output.write_text(render_release_env(config, tag))
    return output


def write_ocr_release_env(config: AppConfig, output_path: str | Path, tag: str) -> Path:
    output = Path(output_path)
    output.parent.mkdir(parents=True, exist_ok=True)
    output.write_text(render_ocr_release_env(config, tag))
    return output
