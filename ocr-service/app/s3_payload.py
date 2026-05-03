from typing import Any
from urllib.parse import unquote, urlparse

import boto3
from fastapi import HTTPException


_s3_client: Any | None = None


def resolve_s3_reference(s3_uri: str | None, bucket: str | None, key: str | None) -> tuple[str, str]:
    resolved_bucket = bucket
    resolved_key = key
    if s3_uri:
        parsed = urlparse(s3_uri)
        if parsed.scheme != "s3" or not parsed.netloc or not parsed.path:
            raise HTTPException(status_code=400, detail="Invalid S3 OCR reference")
        resolved_bucket = parsed.netloc
        resolved_key = unquote(parsed.path.lstrip("/"))
    if not resolved_bucket or not resolved_key:
        raise HTTPException(status_code=400, detail="S3 OCR reference must include bucket and key")
    return resolved_bucket, resolved_key


def download_s3_payload(s3_uri: str | None, bucket: str | None, key: str | None) -> bytes:
    resolved_bucket, resolved_key = resolve_s3_reference(s3_uri, bucket, key)
    try:
        response = get_s3_client().get_object(Bucket=resolved_bucket, Key=resolved_key)
        return response["Body"].read()
    except Exception as exc:
        raise HTTPException(status_code=422, detail="Failed to download OCR image from S3") from exc


def get_s3_client() -> Any:
    global _s3_client
    if _s3_client is None:
        _s3_client = boto3.client("s3")
    return _s3_client
