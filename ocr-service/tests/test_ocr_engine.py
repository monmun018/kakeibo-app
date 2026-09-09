from app.ocr_engine import ocr_engine_options


def test_default_engine_uses_pp_ocrv6_small_models(monkeypatch):
    for name in (
        "PADDLEOCR_TEXT_DETECTION_MODEL_NAME",
        "PADDLEOCR_TEXT_RECOGNITION_MODEL_NAME",
        "PADDLEOCR_TEXT_DETECTION_MODEL_DIR",
        "PADDLEOCR_TEXT_RECOGNITION_MODEL_DIR",
    ):
        monkeypatch.delenv(name, raising=False)

    options = ocr_engine_options(prefer_local_dirs=False)

    assert options["text_detection_model_name"] == "PP-OCRv6_small_det"
    assert options["text_recognition_model_name"] == "PP-OCRv6_small_rec"
    assert "text_detection_model_dir" not in options
    assert "text_recognition_model_dir" not in options
