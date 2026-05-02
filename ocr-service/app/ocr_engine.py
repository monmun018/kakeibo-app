import os
from pathlib import Path
from typing import Any


DEFAULT_MODEL_BASE_DIR = "/opt/kakeibo/paddle-models"
DEFAULT_MAX_INPUT_BYTES = "3500000"
DEFAULT_DETECTION_MODEL = "PP-OCRv5_mobile_det"
DEFAULT_RECOGNITION_MODEL = "PP-OCRv5_mobile_rec"


def configure_runtime_environment() -> None:
    os.environ.setdefault("HOME", "/tmp")
    os.environ.setdefault("TMPDIR", "/tmp")
    os.environ.setdefault("XDG_CACHE_HOME", "/tmp/.cache")
    os.environ.setdefault("PADDLE_HOME", "/tmp/.paddle")
    os.environ.setdefault("PADDLE_OCR_BASE_DIR", DEFAULT_MODEL_BASE_DIR)
    os.environ.setdefault("OCR_MAX_INPUT_BYTES", DEFAULT_MAX_INPUT_BYTES)
    os.environ.setdefault("OCR_MAX_CONCURRENT_REQUESTS", "1")
    os.environ.setdefault("OCR_THREADPOOL_WORKERS", "1")


def env_bool(name: str, default: bool) -> bool:
    raw = os.getenv(name)
    if raw is None:
        return default
    return raw.strip().lower() in {"1", "true", "yes", "on"}


def ocr_engine_options() -> dict[str, Any]:
    return {
        "lang": os.getenv("PADDLEOCR_LANG", "japan"),
        "device": os.getenv("PADDLEOCR_DEVICE", "cpu"),
        "use_doc_orientation_classify": env_bool("PADDLEOCR_USE_DOC_ORIENTATION_CLASSIFY", False),
        "use_doc_unwarping": env_bool("PADDLEOCR_USE_DOC_UNWARPING", False),
        "use_textline_orientation": env_bool("PADDLEOCR_USE_TEXTLINE_ORIENTATION", False),
        "text_detection_model_name": os.getenv("PADDLEOCR_TEXT_DETECTION_MODEL_NAME", DEFAULT_DETECTION_MODEL),
        "text_recognition_model_name": os.getenv("PADDLEOCR_TEXT_RECOGNITION_MODEL_NAME", DEFAULT_RECOGNITION_MODEL),
    }


def create_ocr_engine() -> Any:
    from paddleocr import PaddleOCR

    configure_runtime_environment()
    return PaddleOCR(**ocr_engine_options())


def expected_model_names() -> list[str]:
    options = ocr_engine_options()
    return [
        str(options["text_detection_model_name"]),
        str(options["text_recognition_model_name"]),
    ]


def validate_preloaded_models(base_dir: str | None = None) -> None:
    root = Path(base_dir or os.getenv("PADDLE_OCR_BASE_DIR", DEFAULT_MODEL_BASE_DIR))
    if not root.exists():
        raise RuntimeError(f"PaddleOCR model directory does not exist: {root}")

    files = [path for path in root.rglob("*") if path.is_file()]
    if not files:
        raise RuntimeError(f"PaddleOCR model directory is empty: {root}")

    indexed_paths = [str(path.relative_to(root)) for path in files]
    missing = [
        model_name
        for model_name in expected_model_names()
        if not any(model_name in path for path in indexed_paths)
    ]
    if missing:
        raise RuntimeError(
            "PaddleOCR model pre-download did not produce expected artifacts: "
            + ", ".join(missing)
            + f" under {root}"
        )
