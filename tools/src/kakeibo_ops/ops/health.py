from __future__ import annotations

import json
import urllib.request


def fetch_json(url: str, timeout: int = 5) -> dict:
    with urllib.request.urlopen(url, timeout=timeout) as response:
        return json.loads(response.read().decode("utf-8"))


def check_backend_health(url: str, timeout: int = 5) -> dict:
    payload = fetch_json(url, timeout=timeout)
    if payload.get("status") != "UP":
        raise RuntimeError(f"Backend health is not UP: {payload}")
    return payload


def check_ocr_health(url: str, timeout: int = 5) -> dict:
    payload = fetch_json(url, timeout=timeout)
    if payload.get("status") != "UP":
        raise RuntimeError(f"OCR health is not UP: {payload}")
    return payload
