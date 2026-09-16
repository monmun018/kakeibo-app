"""Contract test suite for Japanese receipt local profile (jp-receipt-v1) and Schema v2."""

import pytest
from pydantic import ValidationError

from app.schemas import (
    BoundingBoxSchema,
    ExtractionStatus,
    FieldSource,
    ExtractedFieldV2,
    OcrRegionV2,
    PageMetadataV2,
    ProfileCapabilitiesV2,
    ProcessResponseV2,
    validate_jp_profile_contract,
)


@pytest.fixture
def valid_jp_receipt_fixture() -> dict:
    """Standard valid Japanese receipt contract fixture."""
    return {
        "schemaVersion": "2.0",
        "profile": "jp-receipt-v1",
        "extractionStatus": "OK",
        "modelVersion": "jp-kie-v1",
        "fields": {
            "merchantName": {
                "value": "セブン-イレブン 渋谷店",
                "source": "local_model",
                "confidence": 0.96,
                "regionIds": ["p1-r1"],
            },
            "transactionDate": {
                "value": "2026-09-14",
                "source": "local_model",
                "confidence": 0.95,
                "regionIds": ["p1-r2"],
            },
            "totalAmount": {
                "value": "1343",
                "source": "local_model",
                "confidence": 0.98,
                "regionIds": ["p1-r3"],
            },
            "currency": {
                "value": "JPY",
                "source": "profile_default",
                "confidence": None,
                "regionIds": [],
            },
        },
        "regions": [
            {
                "id": "p1-r1",
                "page": 1,
                "box": {"ymin": 120, "xmin": 80, "ymax": 160, "xmax": 450},
                "text": "セブン-イレブン 渋谷店",
                "confidence": 0.96,
            },
            {
                "id": "p1-r2",
                "page": 1,
                "box": {"ymin": 200, "xmin": 80, "ymax": 230, "xmax": 320},
                "text": "2026年09月14日",
                "confidence": 0.95,
            },
            {
                "id": "p1-r3",
                "page": 1,
                "box": {"ymin": 500, "xmin": 600, "ymax": 540, "xmax": 850},
                "text": "合計 ¥1,343",
                "confidence": 0.98,
            },
        ],
        "pages": [{"pageNumber": 1, "width": 800, "height": 1200}],
        "warnings": [],
        "rawText": "セブン-イレブン 渋谷店\n2026年09月14日\n合計 ¥1,343",
        "capabilities": {
            "supportedMimeTypes": ["image/jpeg", "image/png"],
            "maxPages": 1,
            "supportedFields": ["merchantName", "transactionDate", "totalAmount", "currency"],
            "allowsExternalAiFallback": False,
        },
    }


@pytest.fixture
def jp_latin_brand_receipt_fixture() -> dict:
    """Japanese receipt with a Latin brand name (e.g. Starbucks, McDonald's) within JP market."""
    return {
        "schemaVersion": "2.0",
        "profile": "jp-receipt-v1",
        "extractionStatus": "OK",
        "modelVersion": "jp-kie-v1",
        "fields": {
            "merchantName": {
                "value": "STARBUCKS COFFEE JAPAN",
                "source": "local_model",
                "confidence": 0.94,
                "regionIds": ["p1-r1"],
            },
            "transactionDate": {
                "value": "2026-09-14",
                "source": "local_model",
                "confidence": 0.92,
                "regionIds": ["p1-r2"],
            },
            "totalAmount": {
                "value": "680",
                "source": "local_model",
                "confidence": 0.97,
                "regionIds": ["p1-r3"],
            },
            "currency": {
                "value": "JPY",
                "source": "ocr_evidence",
                "confidence": 0.99,
                "regionIds": ["p1-r3"],
            },
        },
        "regions": [
            {
                "id": "p1-r1",
                "page": 1,
                "box": {"ymin": 100, "xmin": 150, "ymax": 140, "xmax": 700},
                "text": "STARBUCKS COFFEE JAPAN",
                "confidence": 0.94,
            },
            {
                "id": "p1-r2",
                "page": 1,
                "box": {"ymin": 180, "xmin": 100, "ymax": 210, "xmax": 400},
                "text": "2026/09/14 14:32",
                "confidence": 0.92,
            },
            {
                "id": "p1-r3",
                "page": 1,
                "box": {"ymin": 450, "xmin": 500, "ymax": 490, "xmax": 800},
                "text": "合計 ￥680",
                "confidence": 0.97,
            },
        ],
        "pages": [{"pageNumber": 1, "width": 800, "height": 1100}],
        "warnings": [],
        "rawText": "STARBUCKS COFFEE JAPAN\n東京都渋谷区\n2026/09/14 14:32\nドリップコーヒー\n合計 ￥680",
        "capabilities": {
            "supportedMimeTypes": ["image/jpeg", "image/png"],
            "maxPages": 1,
            "supportedFields": ["merchantName", "transactionDate", "totalAmount", "currency"],
            "allowsExternalAiFallback": False,
        },
    }


@pytest.fixture
def vi_vn_receipt_fixture() -> dict:
    """Vietnamese receipt out of JP profile scope, resulting in UNSUPPORTED_LOCALE."""
    return {
        "schemaVersion": "2.0",
        "profile": "jp-receipt-v1",
        "extractionStatus": "UNSUPPORTED_LOCALE",
        "modelVersion": None,
        "fields": {},
        "regions": [],
        "pages": [{"pageNumber": 1, "width": 800, "height": 1200}],
        "warnings": [
            "UNSUPPORTED_LOCALE: Vietnamese receipt detected (HÓA ĐƠN BÁN HÀNG). jp-receipt-v1 only supports Japan receipts."
        ],
        "rawText": "HÓA ĐƠN BÁN HÀNG\nCÀ PHÊ TRUNG NGUYÊN\nNgày: 14/09/2026\nTổng tiền: 120.000 đ",
        "capabilities": {
            "supportedMimeTypes": ["image/jpeg", "image/png"],
            "maxPages": 1,
            "supportedFields": ["merchantName", "transactionDate", "totalAmount", "currency"],
            "allowsExternalAiFallback": False,
        },
    }


@pytest.fixture
def en_us_receipt_fixture() -> dict:
    """US English receipt out of JP profile scope, resulting in UNSUPPORTED_LOCALE."""
    return {
        "schemaVersion": "2.0",
        "profile": "jp-receipt-v1",
        "extractionStatus": "UNSUPPORTED_LOCALE",
        "modelVersion": None,
        "fields": {},
        "regions": [],
        "pages": [{"pageNumber": 1, "width": 800, "height": 1200}],
        "warnings": [
            "UNSUPPORTED_LOCALE: English/US receipt detected (WALMART). jp-receipt-v1 only supports Japan receipts."
        ],
        "rawText": "WALMART SUPERCENTER\nSTORE #1234\n09/14/2026\nTOTAL $45.20",
        "capabilities": {
            "supportedMimeTypes": ["image/jpeg", "image/png"],
            "maxPages": 1,
            "supportedFields": ["merchantName", "transactionDate", "totalAmount", "currency"],
            "allowsExternalAiFallback": False,
        },
    }


@pytest.fixture
def unknown_unclassifiable_receipt_fixture() -> dict:
    """Unknown, degraded, or unclassifiable receipt yielding NEEDS_REVIEW without external fallback."""
    return {
        "schemaVersion": "2.0",
        "profile": "jp-receipt-v1",
        "extractionStatus": "NEEDS_REVIEW",
        "modelVersion": "jp-kie-v1",
        "fields": {},
        "regions": [
            {
                "id": "p1-r1",
                "page": 1,
                "box": {"ymin": 200, "xmin": 150, "ymax": 250, "xmax": 400},
                "text": "??? ### ~~~",
                "confidence": 0.25,
            }
        ],
        "pages": [{"pageNumber": 1, "width": 800, "height": 1000}],
        "warnings": [
            "LOW_CONFIDENCE: Document text is degraded and unclassifiable; yields NEEDS_REVIEW."
        ],
        "rawText": "??? ### ~~~",
        "capabilities": {
            "supportedMimeTypes": ["image/jpeg", "image/png"],
            "maxPages": 1,
            "supportedFields": ["merchantName", "transactionDate", "totalAmount", "currency"],
            "allowsExternalAiFallback": False,
        },
    }


@pytest.fixture
def conflicting_foreign_currency_fixture() -> dict:
    """Receipt evaluated under JP profile but exhibiting conflicting foreign currency ($ / USD)."""
    return {
        "schemaVersion": "2.0",
        "profile": "jp-receipt-v1",
        "extractionStatus": "NEEDS_REVIEW",
        "modelVersion": "jp-kie-v1",
        "fields": {
            "merchantName": {
                "value": "Tokyo Duty Free",
                "source": "local_model",
                "confidence": 0.85,
                "regionIds": ["p1-r1"],
            },
            "totalAmount": {
                "value": "50.00",
                "source": "local_model",
                "confidence": 0.80,
                "regionIds": ["p1-r2"],
            },
            "currency": {
                "value": "USD",
                "source": "ocr_evidence",
                "confidence": 0.90,
                "regionIds": ["p1-r2"],
            },
        },
        "regions": [
            {
                "id": "p1-r1",
                "page": 1,
                "box": {"ymin": 100, "xmin": 100, "ymax": 150, "xmax": 600},
                "text": "Tokyo Duty Free",
                "confidence": 0.85,
            },
            {
                "id": "p1-r2",
                "page": 1,
                "box": {"ymin": 300, "xmin": 400, "ymax": 350, "xmax": 700},
                "text": "TOTAL $50.00",
                "confidence": 0.80,
            },
        ],
        "pages": [{"pageNumber": 1, "width": 800, "height": 1000}],
        "warnings": [
            "CURRENCY_CONFLICT: Detected foreign currency 'USD' conflicting with profile default JPY."
        ],
        "rawText": "Tokyo Duty Free\nTOTAL $50.00",
        "capabilities": {
            "supportedMimeTypes": ["image/jpeg", "image/png"],
            "maxPages": 1,
            "supportedFields": ["merchantName", "transactionDate", "totalAmount", "currency"],
            "allowsExternalAiFallback": False,
        },
    }


# ==============================================================================
# Tests
# ==============================================================================


def test_valid_jp_receipt_contract(valid_jp_receipt_fixture):
    """A valid JP receipt satisfies ProcessResponseV2 schema and contract constraints."""
    response = ProcessResponseV2.model_validate(valid_jp_receipt_fixture)

    assert response.schemaVersion == "2.0"
    assert response.profile == "jp-receipt-v1"
    assert response.extractionStatus == ExtractionStatus.OK
    assert response.modelVersion == "jp-kie-v1"
    assert "merchantName" in response.fields
    assert "transactionDate" in response.fields
    assert "totalAmount" in response.fields
    assert "currency" in response.fields

    # Verify currency provenance
    currency_field = response.fields["currency"]
    assert currency_field.value == "JPY"
    assert currency_field.source in (FieldSource.PROFILE_DEFAULT, FieldSource.OCR_EVIDENCE)

    # Core trained fields in V1 have region evidence
    assert len(response.fields["merchantName"].regionIds) > 0
    assert len(response.fields["transactionDate"].regionIds) > 0
    assert len(response.fields["totalAmount"].regionIds) > 0

    # Verify validate_jp_profile_contract also accepts raw dict
    direct_validated = validate_jp_profile_contract(valid_jp_receipt_fixture)
    assert direct_validated.extractionStatus == ExtractionStatus.OK


def test_jp_latin_brand_receipt_accepted(jp_latin_brand_receipt_fixture):
    """JP receipt with Latin brand (e.g. Starbucks) is accepted as JP profile, not rejected."""
    response = ProcessResponseV2.model_validate(jp_latin_brand_receipt_fixture)

    assert response.profile == "jp-receipt-v1"
    assert response.extractionStatus == ExtractionStatus.OK
    assert response.fields["merchantName"].value == "STARBUCKS COFFEE JAPAN"
    assert response.fields["currency"].value == "JPY"
    assert response.fields["currency"].source == FieldSource.OCR_EVIDENCE


def test_vi_vn_receipt_yields_unsupported_locale_and_no_fallback(vi_vn_receipt_fixture):
    """Vietnamese receipt yields UNSUPPORTED_LOCALE and must not trigger cloud/parser fallback."""
    response = ProcessResponseV2.model_validate(vi_vn_receipt_fixture)

    assert response.extractionStatus == ExtractionStatus.UNSUPPORTED_LOCALE
    assert response.profile == "jp-receipt-v1"
    # No fallback allowed in jp-local
    assert response.capabilities is not None
    assert response.capabilities.allowsExternalAiFallback is False
    # Model version is None because local JP KIE model did not run
    assert response.modelVersion is None


def test_en_us_receipt_yields_unsupported_locale_and_no_fallback(en_us_receipt_fixture):
    """US/English receipt yields UNSUPPORTED_LOCALE and strictly forbids remote fallback."""
    response = ProcessResponseV2.model_validate(en_us_receipt_fixture)

    assert response.extractionStatus == ExtractionStatus.UNSUPPORTED_LOCALE
    assert response.profile == "jp-receipt-v1"
    assert response.capabilities.allowsExternalAiFallback is False
    assert response.modelVersion is None


def test_unknown_receipt_yields_needs_review_without_fallback(
    unknown_unclassifiable_receipt_fixture,
):
    """Unknown or degraded unclassifiable receipt yields NEEDS_REVIEW without external fallback."""
    response = ProcessResponseV2.model_validate(unknown_unclassifiable_receipt_fixture)

    assert response.extractionStatus in (ExtractionStatus.NEEDS_REVIEW, ExtractionStatus.FAILED)
    assert response.profile == "jp-receipt-v1"
    assert response.capabilities is not None
    assert response.capabilities.allowsExternalAiFallback is False


def test_conflicting_foreign_currency_triggers_review(conflicting_foreign_currency_fixture):
    """Foreign currency conflicting with JPY in JP profile must trigger NEEDS_REVIEW or UNSUPPORTED_LOCALE."""
    # Under NEEDS_REVIEW, conflicting foreign currency is validly reported
    response = ProcessResponseV2.model_validate(conflicting_foreign_currency_fixture)
    assert response.extractionStatus == ExtractionStatus.NEEDS_REVIEW
    assert response.fields["currency"].value == "USD"
    assert response.fields["currency"].source == FieldSource.OCR_EVIDENCE

    # If extractionStatus was set to OK with USD, contract validation must fail
    invalid_ok_payload = dict(conflicting_foreign_currency_fixture)
    invalid_ok_payload["extractionStatus"] = "OK"
    with pytest.raises(ValueError, match="Conflicting foreign currency 'USD'"):
        ProcessResponseV2.model_validate(invalid_ok_payload)


def test_invalid_field_source_rejected():
    """Arbitrary or disallowed field source strings (e.g. gemini_cloud) are rejected by enum validation."""
    with pytest.raises(ValidationError):
        ExtractedFieldV2(value="100", source="gemini_cloud")


def test_invalid_currency_source_fails_contract():
    """Currency field in jp-receipt-v1 must have valid source provenance (profile_default, ocr_evidence, rule)."""
    payload = {
        "schemaVersion": "2.0",
        "profile": "jp-receipt-v1",
        "extractionStatus": "NEEDS_REVIEW",
        "modelVersion": "jp-kie-v1",
        "fields": {
            "currency": {"value": "JPY", "source": "fallback", "regionIds": []},
        },
    }
    with pytest.raises(ValueError, match="Invalid currency source"):
        ProcessResponseV2.model_validate(payload)


def test_missing_core_fields_fails_successful_jp_extraction():
    """ExtractionStatus OK in jp-receipt-v1 requires all core fields (merchantName, transactionDate, totalAmount)."""
    payload = {
        "schemaVersion": "2.0",
        "profile": "jp-receipt-v1",
        "extractionStatus": "OK",
        "modelVersion": "jp-kie-v1",
        "fields": {
            "merchantName": {"value": "セブン-イレブン", "source": "local_model", "regionIds": ["p1-r1"]},
            # Missing transactionDate and totalAmount
        },
    }
    with pytest.raises(ValueError, match="core fields"):
        ProcessResponseV2.model_validate(payload)


def test_missing_model_version_fails_successful_jp_extraction():
    """A successful JP model extraction missing modelVersion must fail contract validation."""
    payload = {
        "schemaVersion": "2.0",
        "profile": "jp-receipt-v1",
        "extractionStatus": "OK",
        "modelVersion": None,  # Missing modelVersion
        "fields": {
            "merchantName": {"value": "セブン-イレブン 渋谷店", "source": "local_model", "regionIds": ["p1-r1"]},
            "transactionDate": {"value": "2026-09-14", "source": "local_model", "regionIds": ["p1-r2"]},
            "totalAmount": {"value": "1343", "source": "local_model", "regionIds": ["p1-r3"]},
            "currency": {"value": "JPY", "source": "profile_default", "regionIds": []},
        },
    }
    with pytest.raises(ValueError, match="modelVersion"):
        ProcessResponseV2.model_validate(payload)


def test_missing_profile_fails_successful_jp_extraction():
    """A successful model extraction missing profile must fail contract validation."""
    payload = {
        "schemaVersion": "2.0",
        "profile": None,  # Missing profile
        "extractionStatus": "OK",
        "modelVersion": "jp-kie-v1",
        "fields": {
            "merchantName": {"value": "セブン-イレブン 渋谷店", "source": "local_model", "regionIds": ["p1-r1"]},
            "transactionDate": {"value": "2026-09-14", "source": "local_model", "regionIds": ["p1-r2"]},
            "totalAmount": {"value": "1343", "source": "local_model", "regionIds": ["p1-r3"]},
            "currency": {"value": "JPY", "source": "profile_default", "regionIds": []},
        },
    }
    with pytest.raises(ValueError, match="profile"):
        ProcessResponseV2.model_validate(payload)


def test_schema_v1_cannot_satisfy_jp_model_contract():
    """Schema v1 format cannot be validated as a successful jp-receipt-v1 model response."""
    v1_payload = {
        "schemaVersion": "1.0",
        "merchantName": "Seven Eleven",
        "totalAmount": "1343",
        "currency": "JPY",
    }
    with pytest.raises(ValidationError):
        # Missing required schemaVersion='2.0' and extractionStatus
        ProcessResponseV2.model_validate(v1_payload)


def test_capabilities_reflect_single_page_and_image_format_limitations(valid_jp_receipt_fixture):
    """Capabilities must explicitly declare single-page image scope and disallow external AI fallback."""
    response = ProcessResponseV2.model_validate(valid_jp_receipt_fixture)
    assert response.capabilities is not None
    assert response.capabilities.maxPages == 1
    assert "application/pdf" not in response.capabilities.supportedMimeTypes
    assert "image/jpeg" in response.capabilities.supportedMimeTypes
    assert "image/png" in response.capabilities.supportedMimeTypes
    assert response.capabilities.allowsExternalAiFallback is False
