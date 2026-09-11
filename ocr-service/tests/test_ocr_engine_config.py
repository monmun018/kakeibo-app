import os
import pytest
from pathlib import Path
from unittest.mock import patch

from app.ocr_engine import (
    expected_model_names,
    ocr_engine_options,
    resolve_model_names,
    validate_preloaded_models,
    validate_runtime_model_dirs,
)


def test_default_model_names_japan(monkeypatch: pytest.MonkeyPatch):
    monkeypatch.delenv("PADDLEOCR_TEXT_DETECTION_MODEL_NAME", raising=False)
    monkeypatch.delenv("PADDLEOCR_TEXT_RECOGNITION_MODEL_NAME", raising=False)
    monkeypatch.setenv("PADDLEOCR_LANG", "japan")

    det, rec = resolve_model_names("japan")
    assert det == "PP-OCRv6_medium_det"
    assert rec == "PP-OCRv6_medium_rec"


def test_expected_model_names_no_key_error(monkeypatch: pytest.MonkeyPatch):
    monkeypatch.delenv("PADDLEOCR_TEXT_DETECTION_MODEL_NAME", raising=False)
    monkeypatch.delenv("PADDLEOCR_TEXT_RECOGNITION_MODEL_NAME", raising=False)
    monkeypatch.setenv("PADDLEOCR_LANG", "japan")

    models = expected_model_names()
    assert models == ["PP-OCRv6_medium_det", "PP-OCRv6_medium_rec"]


def test_env_overrides_respected(monkeypatch: pytest.MonkeyPatch):
    monkeypatch.setenv("PADDLEOCR_TEXT_DETECTION_MODEL_NAME", "custom_det_v1")
    monkeypatch.setenv("PADDLEOCR_TEXT_RECOGNITION_MODEL_NAME", "custom_rec_v1")

    det, rec = resolve_model_names("japan")
    assert det == "custom_det_v1"
    assert rec == "custom_rec_v1"

    options = ocr_engine_options()
    assert options["text_detection_model_name"] == "custom_det_v1"
    assert options["text_recognition_model_name"] == "custom_rec_v1"


def test_chinese_override_guarded_for_japan(monkeypatch: pytest.MonkeyPatch):
    monkeypatch.setenv("PADDLEOCR_LANG", "japan")
    monkeypatch.setenv("PADDLEOCR_TEXT_DETECTION_MODEL_NAME", "PP-OCRv5_mobile_det")
    monkeypatch.setenv("PADDLEOCR_TEXT_RECOGNITION_MODEL_NAME", "PP-OCRv5_mobile_rec")

    det, rec = resolve_model_names("japan")
    assert det == "PP-OCRv6_medium_det"
    assert rec == "PP-OCRv6_medium_rec"

    options = ocr_engine_options()
    assert options["text_detection_model_name"] == "PP-OCRv6_medium_det"
    assert options["text_recognition_model_name"] == "PP-OCRv6_medium_rec"


def test_validate_preloaded_models_success(tmp_path: Path, monkeypatch: pytest.MonkeyPatch):
    monkeypatch.delenv("PADDLEOCR_TEXT_DETECTION_MODEL_NAME", raising=False)
    monkeypatch.delenv("PADDLEOCR_TEXT_RECOGNITION_MODEL_NAME", raising=False)
    monkeypatch.setenv("PADDLEOCR_LANG", "japan")

    # Create dummy model directories matching expected model names
    (tmp_path / "PP-OCRv6_medium_det").mkdir()
    (tmp_path / "PP-OCRv6_medium_det" / "model.pdmodel").write_text("dummy")
    (tmp_path / "PP-OCRv6_medium_rec").mkdir()
    (tmp_path / "PP-OCRv6_medium_rec" / "model.pdmodel").write_text("dummy")

    validate_preloaded_models(base_dir=str(tmp_path))


def test_validate_preloaded_models_missing_raises(tmp_path: Path, monkeypatch: pytest.MonkeyPatch):
    monkeypatch.delenv("PADDLEOCR_TEXT_DETECTION_MODEL_NAME", raising=False)
    monkeypatch.delenv("PADDLEOCR_TEXT_RECOGNITION_MODEL_NAME", raising=False)
    monkeypatch.setenv("PADDLEOCR_LANG", "japan")

    # Only create detection model, recognition model missing
    (tmp_path / "PP-OCRv6_medium_det").mkdir()
    (tmp_path / "PP-OCRv6_medium_det" / "model.pdmodel").write_text("dummy")

    with pytest.raises(RuntimeError, match="PP-OCRv6_medium_rec"):
        validate_preloaded_models(base_dir=str(tmp_path))


def test_validate_runtime_model_dirs_ignores_guarded(monkeypatch: pytest.MonkeyPatch):
    monkeypatch.setenv("PADDLEOCR_LANG", "japan")
    monkeypatch.setenv("PADDLEOCR_TEXT_RECOGNITION_MODEL_DIR", "/nonexistent/path/PP-OCRv5_mobile_rec")
    monkeypatch.setenv("PADDLEOCR_TEXT_DETECTION_MODEL_DIR", "/nonexistent/path/PP-OCRv5_mobile_det")

    # Because PP-OCRv5_mobile_rec is guarded for lang=japan, the options drop the dirs,
    # so validate_runtime_model_dirs should not raise an error on nonexistent paths.
    validate_runtime_model_dirs()
