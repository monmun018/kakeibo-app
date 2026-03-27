import os
import tempfile
import unittest
from pathlib import Path
from unittest import mock
import sys

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "src"))

from kakeibo_ops.config import AppConfig
from kakeibo_ops.ops.release import render_ocr_release_env, render_release_env, write_ocr_release_env, write_release_env


class ReleaseEnvTest(unittest.TestCase):
    def _config(self, root: Path) -> AppConfig:
        templates_dir = root / "tools" / "sre" / "templates"
        templates_dir.mkdir(parents=True, exist_ok=True)
        (templates_dir / "release.env.example").write_text(
            "BACKEND_IMAGE=__BACKEND_IMAGE__\n"
            "FRONTEND_IMAGE=__FRONTEND_IMAGE__\n"
            "RECEIPT_OCR_IMAGE=__RECEIPT_OCR_IMAGE__\n"
            "RELEASE_TAG=__RELEASE_TAG__\n"
        )
        (templates_dir / "ocr.release.env.example").write_text(
            "RECEIPT_OCR_IMAGE=__RECEIPT_OCR_IMAGE__\n"
            "RELEASE_TAG=__RELEASE_TAG__\n"
        )
        return AppConfig(
            root_dir=root,
            env_file=root / ".env.prod",
            ocr_env_file=root / "ocr-service" / "deploy" / "ocr.env",
            compose_file=root / "docker-compose.prod.yml",
            ocr_compose_file=root / "ocr-service" / "deploy" / "docker-compose.vm.yml",
            ocr_env_example_file=root / "ocr-service" / "deploy" / "ocr.env.example",
            env_example_file=root / "tools" / "sre" / "templates" / "env.prod.example",
            templates_dir=templates_dir,
            release_dir=root / ".release",
            backend_health_url="http://127.0.0.1:8080/actuator/health",
            ocr_health_url="http://127.0.0.1:8000/health",
        )

    def test_render_release_env_includes_image_refs(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            config = self._config(Path(tmp))
            with mock.patch.dict(
                os.environ,
                {
                    "OCI_REGISTRY": "registry.example.com",
                    "OCI_NAMESPACE": "team",
                },
                clear=False,
            ):
                rendered = render_release_env(config, "abc123")
            self.assertIn("BACKEND_IMAGE=registry.example.com/team/backend:abc123", rendered)
            self.assertIn("FRONTEND_IMAGE=registry.example.com/team/frontend:abc123", rendered)
            self.assertIn("RECEIPT_OCR_IMAGE=registry.example.com/team/receipt-ocr:abc123", rendered)
            self.assertIn("RELEASE_TAG=abc123", rendered)

    def test_write_release_env_creates_parent_directory(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            config = self._config(root)
            with mock.patch.dict(
                os.environ,
                {
                    "OCI_REGISTRY": "registry.example.com",
                    "OCI_NAMESPACE": "team",
                },
                clear=False,
            ):
                output = write_release_env(config, root / ".release" / "prod.env", "v1")
            self.assertTrue(output.exists())
            self.assertIn("RELEASE_TAG=v1", output.read_text())

    def test_render_ocr_release_env_includes_only_ocr_image_ref(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            config = self._config(Path(tmp))
            with mock.patch.dict(
                os.environ,
                {
                    "OCI_REGISTRY": "asia-docker.pkg.dev",
                    "OCI_NAMESPACE": "learn-java-beam/kakeibo",
                },
                clear=False,
            ):
                rendered = render_ocr_release_env(config, "abc123")
            self.assertEqual(
                rendered,
                "RECEIPT_OCR_IMAGE=asia-docker.pkg.dev/learn-java-beam/kakeibo/receipt-ocr:abc123\n"
                "RELEASE_TAG=abc123\n",
            )

    def test_write_ocr_release_env_creates_parent_directory(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            config = self._config(root)
            with mock.patch.dict(
                os.environ,
                {
                    "OCI_REGISTRY": "registry.example.com",
                    "OCI_NAMESPACE": "team",
                },
                clear=False,
            ):
                output = write_ocr_release_env(config, root / ".release" / "ocr.release.env", "v2")
            self.assertTrue(output.exists())
            self.assertEqual(
                output.read_text(),
                "RECEIPT_OCR_IMAGE=registry.example.com/team/receipt-ocr:v2\nRELEASE_TAG=v2\n",
            )
