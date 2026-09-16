import os
from pathlib import Path
from typing import Any


DEFAULT_MODEL_BASE_DIR = "/opt/kakeibo/.paddlex/official_models"
DEFAULT_MAX_INPUT_BYTES = "10485760"
DEFAULT_DETECTION_MODEL = "PP-OCRv6_small_det"
DEFAULT_RECOGNITION_MODEL = "PP-OCRv6_small_rec"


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


def env_str(name: str) -> str | None:
    raw = os.getenv(name)
    if raw is None or not raw.strip():
        return None
    return raw.strip()


def resolve_model_names(lang: str = "japan") -> tuple[str, str]:
    """Resolve detection and recognition model names based on environment and target language.

    Applies safety guards against hardcoded Chinese models when Japanese/multilingual is selected.
    """
    det = env_str("PADDLEOCR_TEXT_DETECTION_MODEL_NAME")
    rec = env_str("PADDLEOCR_TEXT_RECOGNITION_MODEL_NAME")

    # Guard: if recognition model is the Chinese mobile model but lang is Japanese/multilingual,
    # ignore the Chinese model override so PaddleOCR uses the proper multilingual model
    if rec == "PP-OCRv5_mobile_rec" and lang in ("japan", "korean", "en"):
        det = None
        rec = None

    if not det:
        det = DEFAULT_DETECTION_MODEL if lang in ("japan", "korean", "en") else "PP-OCRv5_mobile_det"
    if not rec:
        rec = DEFAULT_RECOGNITION_MODEL if lang in ("japan", "korean", "en") else "PP-OCRv5_mobile_rec"

    return det, rec


def ocr_engine_options(*, prefer_local_dirs: bool = True) -> dict[str, Any]:
    lang = os.getenv("PADDLEOCR_LANG", "japan")
    det_name, rec_name = resolve_model_names(lang)
    options: dict[str, Any] = {
        "lang": lang,
        "device": os.getenv("PADDLEOCR_DEVICE", "cpu"),
        "use_doc_orientation_classify": env_bool("PADDLEOCR_USE_DOC_ORIENTATION_CLASSIFY", False),
        "use_doc_unwarping": env_bool("PADDLEOCR_USE_DOC_UNWARPING", False),
        "use_textline_orientation": env_bool("PADDLEOCR_USE_TEXTLINE_ORIENTATION", False),
        "text_detection_model_name": det_name,
        "text_recognition_model_name": rec_name,
    }

    if prefer_local_dirs:
        detection_model_dir = env_str("PADDLEOCR_TEXT_DETECTION_MODEL_DIR")
        recognition_model_dir = env_str("PADDLEOCR_TEXT_RECOGNITION_MODEL_DIR")
        if recognition_model_dir and "PP-OCRv5_mobile_rec" in recognition_model_dir and lang in ("japan", "korean", "en"):
            recognition_model_dir = None
            detection_model_dir = None

        if detection_model_dir:
            options["text_detection_model_dir"] = detection_model_dir
        if recognition_model_dir:
            options["text_recognition_model_dir"] = recognition_model_dir
    return options


def create_ocr_engine(*, prefer_local_dirs: bool = True) -> Any:
    from paddleocr import PaddleOCR

    configure_runtime_environment()
    return PaddleOCR(**ocr_engine_options(prefer_local_dirs=prefer_local_dirs))


def expected_model_names() -> list[str]:
    options = ocr_engine_options(prefer_local_dirs=False)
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


def validate_runtime_model_dirs() -> None:
    options = ocr_engine_options(prefer_local_dirs=True)
    for key in ("text_detection_model_dir", "text_recognition_model_dir"):
        model_dir = options.get(key)
        if model_dir is None:
            continue
        path = Path(model_dir)
        if not path.exists():
            raise RuntimeError(f"PaddleOCR runtime model directory does not exist: {path}")
        if not any(path.rglob("*")):
            raise RuntimeError(f"PaddleOCR runtime model directory is empty: {path}")
