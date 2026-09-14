"""Pydantic schemas for document processing API (Schema v1 and Schema v2)."""

from enum import Enum
from typing import Any, Dict, List, Literal, Optional, Union
from pydantic import BaseModel, Field, model_validator


# ==============================================================================
# Shared / Geometry Schemas
# ==============================================================================


class BoundingBoxSchema(BaseModel):
    ymin: int = Field(..., ge=0, le=1000)
    xmin: int = Field(..., ge=0, le=1000)
    ymax: int = Field(..., ge=0, le=1000)
    xmax: int = Field(..., ge=0, le=1000)


class EvidenceItemSchema(BaseModel):
    fieldPath: str
    pageNumber: int = 1
    boundingBox: BoundingBoxSchema
    extractedText: Optional[str] = None
    confidenceScore: Optional[float] = None


class ExtractedLineItemSchema(BaseModel):
    ordinal: int
    label: str
    quantity: Optional[str] = None
    unitPrice: Optional[str] = None
    amount: Optional[str] = None


# ==============================================================================
# Request Schemas
# ==============================================================================


class ProcessRequest(BaseModel):
    imageBase64: Optional[str] = Field(None, min_length=1)
    s3Uri: Optional[str] = Field(None, min_length=1)
    bucket: Optional[str] = Field(None, min_length=1)
    key: Optional[str] = Field(None, min_length=1)
    mimeType: Optional[str] = "image/jpeg"
    pageNumber: int = 1
    engine: Optional[str] = "ppocr"
    profile: Optional[str] = None

    @model_validator(mode="after")
    def check_input_present(self) -> "ProcessRequest":
        has_base64 = bool(self.imageBase64)
        has_s3_uri = bool(self.s3Uri)
        has_bucket_key = bool(self.bucket and self.key)
        if not (has_base64 or has_s3_uri or has_bucket_key):
            raise ValueError("Must provide imageBase64, s3Uri, or bucket and key.")
        return self


# ==============================================================================
# Schema v1 Models (Legacy / Backward Compatibility)
# ==============================================================================


class ProcessResponse(BaseModel):
    schemaVersion: str = "1.0"
    merchantName: Optional[str] = None
    transactionDate: Optional[str] = None
    currency: Optional[str] = None
    totalAmount: Optional[str] = None
    items: List[ExtractedLineItemSchema] = Field(default_factory=list)
    evidence: List[EvidenceItemSchema] = Field(default_factory=list)
    warnings: List[str] = Field(default_factory=list)
    rawText: Optional[str] = None
    engine: Optional[str] = None


# ==============================================================================
# Schema v2 Models (Structured KIE / jp-receipt-v1 Profile)
# ==============================================================================


class ExtractionStatus(str, Enum):
    OK = "OK"
    NEEDS_REVIEW = "NEEDS_REVIEW"
    UNSUPPORTED_LOCALE = "UNSUPPORTED_LOCALE"
    FAILED = "FAILED"


class FieldSource(str, Enum):
    LOCAL_MODEL = "local_model"
    PROFILE_DEFAULT = "profile_default"
    OCR_EVIDENCE = "ocr_evidence"
    RULE = "rule"
    FALLBACK = "fallback"


class ExtractedFieldV2(BaseModel):
    value: Optional[str] = None
    source: FieldSource = FieldSource.LOCAL_MODEL
    confidence: Optional[float] = Field(None, ge=0.0, le=1.0)
    regionIds: List[str] = Field(default_factory=list)


class OcrRegionV2(BaseModel):
    id: str
    page: int = 1
    box: BoundingBoxSchema
    text: Optional[str] = None
    confidence: Optional[float] = None


class PageMetadataV2(BaseModel):
    pageNumber: int = 1
    width: Optional[int] = None
    height: Optional[int] = None


class ProfileCapabilitiesV2(BaseModel):
    supportedMimeTypes: List[str] = Field(
        default_factory=lambda: ["image/jpeg", "image/png"]
    )
    maxPages: int = 1
    supportedFields: List[str] = Field(
        default_factory=lambda: ["merchantName", "transactionDate", "totalAmount", "currency"]
    )
    allowsExternalAiFallback: bool = False


class ProcessResponseV2(BaseModel):
    schemaVersion: Literal["2.0"] = "2.0"
    profile: Optional[str] = None
    extractionStatus: ExtractionStatus = ExtractionStatus.NEEDS_REVIEW
    modelVersion: Optional[str] = None
    fields: Dict[str, ExtractedFieldV2] = Field(default_factory=dict)
    regions: List[OcrRegionV2] = Field(default_factory=list)
    pages: List[PageMetadataV2] = Field(default_factory=list)
    warnings: List[str] = Field(default_factory=list)
    rawText: Optional[str] = None
    capabilities: Optional[ProfileCapabilitiesV2] = None

    @model_validator(mode="after")
    def validate_profile_contract(self) -> "ProcessResponseV2":
        return validate_jp_profile_contract(self)


def validate_jp_profile_contract(
    response: Union[ProcessResponseV2, Dict[str, Any]]
) -> ProcessResponseV2:
    """Validates contract invariants for JP-only profile (jp-receipt-v1) and Schema v2."""
    if isinstance(response, dict):
        response = ProcessResponseV2.model_validate(response)

    if response.schemaVersion != "2.0":
        raise ValueError(
            f"Expected schemaVersion '2.0', got '{response.schemaVersion}'"
        )

    # Constraint: Successful extraction under jp-receipt-v1 requires explicit profile and modelVersion
    if response.extractionStatus == ExtractionStatus.OK:
        if not response.profile:
            raise ValueError(
                "profile (e.g. 'jp-receipt-v1') is required for successful extraction."
            )
        if response.profile == "jp-receipt-v1" and not response.modelVersion:
            raise ValueError(
                "modelVersion (e.g. 'jp-kie-v1') is required for successful JP model extraction."
            )

    if response.profile == "jp-receipt-v1":
        # Constraint: Validate currency source provenance and detect foreign currency conflicts
        currency_field = response.fields.get("currency")
        if currency_field:
            if currency_field.source not in (
                FieldSource.PROFILE_DEFAULT,
                FieldSource.OCR_EVIDENCE,
                FieldSource.RULE,
            ):
                raise ValueError(
                    f"Invalid currency source '{currency_field.source}' for jp-receipt-v1; "
                    "expected 'profile_default', 'ocr_evidence', or 'rule'."
                )
            if currency_field.value:
                currency_code = currency_field.value.strip().upper()
                if currency_code not in ("JPY", "JP¥", "円"):
                    if response.extractionStatus == ExtractionStatus.OK:
                        raise ValueError(
                            f"Conflicting foreign currency '{currency_field.value}' "
                            "cannot have extractionStatus OK in jp-receipt-v1 profile; "
                            "must be NEEDS_REVIEW or UNSUPPORTED_LOCALE."
                        )

        # Constraint: Successful extraction under jp-receipt-v1 requires core fields with extracted values
        if response.extractionStatus == ExtractionStatus.OK:
            required_core_fields = ("merchantName", "transactionDate", "totalAmount")
            missing_fields = [
                field_name
                for field_name in required_core_fields
                if field_name not in response.fields or not response.fields[field_name].value
            ]
            if missing_fields:
                raise ValueError(
                    f"ExtractionStatus OK in jp-receipt-v1 requires core fields with values, missing: {missing_fields}"
                )

        # Constraint: When profile is jp-receipt-v1, external AI fallback is strictly forbidden
        if response.capabilities and response.capabilities.allowsExternalAiFallback:
            raise ValueError(
                "jp-receipt-v1 profile strictly forbids external AI fallback."
            )

    return response
