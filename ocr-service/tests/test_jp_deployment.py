"""Validate the deployable JP-local Compose contract without starting services."""

import json
import os
from pathlib import Path
import shutil
import subprocess

import pytest


@pytest.mark.skipif(shutil.which("docker") is None, reason="Docker Compose unavailable")
@pytest.mark.parametrize("base", ["docker-compose.yml", "docker-compose.prod.yml"])
def test_jp_overlay_mounts_explicit_artifact_read_only(base, tmp_path):
    root = Path(__file__).resolve().parents[2]
    # Interpolation only: dummy values, never used to start a service.
    env = dict(os.environ, JP_KIE_ARTIFACT_HOST_DIR=str(tmp_path),
               AUTH_TOKEN_ENCRYPTION_KEY="AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
               JWT_SECRET="compose-test-only", BFF_SHARED_SECRET="compose-test-only",
               CORS_ALLOWED_ORIGINS="https://example.test", APP_ORIGIN="https://example.test",
               MONGO_INITDB_ROOT_PASSWORD="compose-test-only", PUBLIC_HOST="example.test")
    result = subprocess.run(
        ["docker", "compose", "-f", base, "-f", "docker-compose.jp-local.yml",
         "--profile", "ocr", "config", "--format", "json"],
        cwd=root, env=env, capture_output=True, text=True,
    )
    assert result.returncode == 0, result.stderr
    services = json.loads(result.stdout)["services"]
    ocr = services["receipt-ocr"]
    mount = next(v for v in ocr["volumes"] if v["target"] == "/opt/kakeibo/artifacts/jp-kie-v1")
    assert mount["source"] == str(tmp_path)
    assert mount["read_only"] is True
    assert mount.get("bind", {}).get("create_host_path", False) is False
    assert ocr["environment"]["JP_KIE_ARTIFACT_DIR"] == mount["target"]
    assert ocr["environment"]["RECEIPT_OCR_PROCESSING_MODE"] == "jp-local"
    backend = services["backend"]["environment"]
    assert backend["RECEIPT_OCR_PROCESSING_MODE"] == "jp-local"
    assert backend["RECEIPT_OCR_LOCAL_PROCESS_URL"] == "http://receipt-ocr:8000/process"
