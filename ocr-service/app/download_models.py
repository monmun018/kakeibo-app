import sys

from app.ocr_engine import configure_runtime_environment, create_ocr_engine, validate_preloaded_models


def main() -> int:
    configure_runtime_environment()
    create_ocr_engine(prefer_local_dirs=False)
    validate_preloaded_models()
    print("PaddleOCR models are pre-downloaded and validated.", file=sys.stderr, flush=True)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
