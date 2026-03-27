import tempfile
import unittest
from pathlib import Path
import sys

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "src"))

from kakeibo_ops.config import DeployConfigError, load_deploy_targets


class DeployTargetsConfigTest(unittest.TestCase):
    def test_load_deploy_targets_applies_defaults_and_expands_ssh_key(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            config_file = Path(tmp) / "deploy.targets.yaml"
            config_file.write_text(
                "oci:\n"
                "  registry: asia-docker.pkg.dev\n"
                "  namespace: learn-java-beam\n"
                "  repository_prefix: kakeibo\n"
                "  service_account_key_file: ~/.ssh/key.json\n"
                "main:\n"
                "  host: 1.2.3.4\n"
                "  user: ubuntu\n"
                "  ssh_key: ~/.ssh/main.pem\n"
                "ocr:\n"
                "  host: 5.6.7.8\n"
                "  user: ubuntu\n"
            )

            loaded = load_deploy_targets(config_file)

            self.assertIsNotNone(loaded.oci)
            self.assertEqual(loaded.oci.registry, "asia-docker.pkg.dev")
            self.assertEqual(loaded.oci.namespace, "learn-java-beam")
            self.assertEqual(loaded.oci.repository_prefix, "kakeibo")
            self.assertTrue(loaded.oci.service_account_key_file.endswith(".ssh/key.json"))
            self.assertEqual(loaded.main.remote_dir, "/opt/kakeibo")
            self.assertEqual(loaded.main.env_file_name, "prod.env")
            self.assertEqual(loaded.main.secrets_env_name, ".env.prod")
            self.assertTrue(loaded.main.ssh_key.endswith(".ssh/main.pem"))
            self.assertEqual(loaded.ocr.remote_dir, "/opt/kakeibo-ocr")
            self.assertEqual(loaded.ocr.env_file_name, "ocr.release.env")
            self.assertEqual(loaded.ocr.secrets_env_name, "ocr.env")
            self.assertIsNone(loaded.ocr.ssh_key)

    def test_load_deploy_targets_requires_sections(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            config_file = Path(tmp) / "deploy.targets.yaml"
            config_file.write_text(
                "main:\n"
                "  host: 1.2.3.4\n"
                "  user: ubuntu\n"
            )

            with self.assertRaisesRegex(DeployConfigError, "must define an 'ocr' section"):
                load_deploy_targets(config_file)

    def test_load_deploy_targets_requires_host_and_user(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            config_file = Path(tmp) / "deploy.targets.yaml"
            config_file.write_text(
                "main:\n"
                "  host: 1.2.3.4\n"
                "ocr:\n"
                "  host: 5.6.7.8\n"
                "  user: ubuntu\n"
            )

            with self.assertRaisesRegex(DeployConfigError, "requires a non-empty 'user'"):
                load_deploy_targets(config_file)
