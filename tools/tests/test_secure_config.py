import sys
import tempfile
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "src"))

import kakeibo_ops.secure_config as secure_config


class SecureConfigTest(unittest.TestCase):
    def test_github_token_is_encrypted_in_sqlite(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            original_dir = secure_config.CONFIG_DIR
            original_db = secure_config.CONFIG_DB
            original_key = secure_config.CONFIG_KEY
            try:
                config_dir = Path(tmp) / "config"
                secure_config.CONFIG_DIR = config_dir
                secure_config.CONFIG_DB = config_dir / "config.sqlite3"
                secure_config.CONFIG_KEY = config_dir / "config.key"

                status = secure_config.save_github_access_token("github_pat_secret_1234")

                self.assertTrue(status.configured)
                self.assertEqual(status.last4, "1234")
                self.assertEqual(secure_config.load_github_access_token(), "github_pat_secret_1234")
                self.assertNotIn("github_pat_secret_1234", secure_config.CONFIG_DB.read_text(errors="ignore"))
                self.assertEqual(secure_config.CONFIG_KEY.stat().st_mode & 0o777, 0o600)
            finally:
                secure_config.CONFIG_DIR = original_dir
                secure_config.CONFIG_DB = original_db
                secure_config.CONFIG_KEY = original_key

    def test_delete_github_token_clears_status(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            original_dir = secure_config.CONFIG_DIR
            original_db = secure_config.CONFIG_DB
            original_key = secure_config.CONFIG_KEY
            try:
                config_dir = Path(tmp) / "config"
                secure_config.CONFIG_DIR = config_dir
                secure_config.CONFIG_DB = config_dir / "config.sqlite3"
                secure_config.CONFIG_KEY = config_dir / "config.key"

                secure_config.save_github_access_token("token")
                secure_config.delete_github_access_token()

                self.assertFalse(secure_config.github_token_status().configured)
                self.assertIsNone(secure_config.load_github_access_token())
            finally:
                secure_config.CONFIG_DIR = original_dir
                secure_config.CONFIG_DB = original_db
                secure_config.CONFIG_KEY = original_key

    def test_import_env_settings_stores_key_values_encrypted(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            original_dir = secure_config.CONFIG_DIR
            original_db = secure_config.CONFIG_DB
            original_key = secure_config.CONFIG_KEY
            try:
                config_dir = Path(tmp) / "config"
                secure_config.CONFIG_DIR = config_dir
                secure_config.CONFIG_DB = config_dir / "config.sqlite3"
                secure_config.CONFIG_KEY = config_dir / "config.key"

                imported = secure_config.import_env_settings(
                    """
                    # prod settings
                    DB_URL=jdbc:postgresql://db:5432/kakeibo
                    export JWT_SECRET="super-secret-value"
                    RECEIPT_OCR_MODEL_NAME=gemini-2.5-flash
                    """,
                    source=".env",
                )

                self.assertEqual([setting.key for setting in imported], ["DB_URL", "JWT_SECRET", "RECEIPT_OCR_MODEL_NAME"])
                self.assertEqual(secure_config.load_env_setting("JWT_SECRET"), "super-secret-value")
                self.assertNotIn("super-secret-value", secure_config.CONFIG_DB.read_text(errors="ignore"))
                statuses = secure_config.list_env_settings()
                self.assertEqual([status.key for status in statuses], ["DB_URL", "JWT_SECRET", "RECEIPT_OCR_MODEL_NAME"])
                self.assertEqual(statuses[1].last4, "alue")
                self.assertEqual(statuses[1].source, ".env")
                self.assertEqual(
                    secure_config.render_env_settings_file(),
                    "DB_URL=jdbc:postgresql://db:5432/kakeibo\n"
                    "JWT_SECRET=super-secret-value\n"
                    "RECEIPT_OCR_MODEL_NAME=gemini-2.5-flash\n",
                )
            finally:
                secure_config.CONFIG_DIR = original_dir
                secure_config.CONFIG_DB = original_db
                secure_config.CONFIG_KEY = original_key

    def test_import_env_settings_rejects_invalid_lines(self) -> None:
        with self.assertRaises(secure_config.SecureConfigError):
            secure_config.parse_env_key_values("NOT A KEY")

    def test_env_settings_versions_keep_latest_20_and_support_rollback(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            original_dir = secure_config.CONFIG_DIR
            original_db = secure_config.CONFIG_DB
            original_key = secure_config.CONFIG_KEY
            try:
                config_dir = Path(tmp) / "config"
                secure_config.CONFIG_DIR = config_dir
                secure_config.CONFIG_DB = config_dir / "config.sqlite3"
                secure_config.CONFIG_KEY = config_dir / "config.key"

                first = secure_config.save_env_settings({"A_KEY": "first"}, source="manual")
                self.assertEqual(first[0].key, "A_KEY")
                first_version_id = secure_config.list_env_setting_versions()[0].id
                self.assertRegex(secure_config.list_env_setting_versions()[0].name, r"\d{4}_\d{2}_\d{2}_\d{2}_\d{2}_\d{2}")

                secure_config.save_env_settings({"A_KEY": "second"}, source="manual")
                secure_config.rollback_env_settings_version(first_version_id)

                self.assertEqual(secure_config.load_env_setting("A_KEY"), "first")

                for index in range(25):
                    secure_config.save_env_settings({"A_KEY": f"value-{index}"}, source="manual")

                versions = secure_config.list_env_setting_versions()
                self.assertEqual(len(versions), 20)
                self.assertEqual(secure_config.load_env_setting("A_KEY"), "value-24")
                self.assertNotIn("value-24", secure_config.CONFIG_DB.read_text(errors="ignore"))
            finally:
                secure_config.CONFIG_DIR = original_dir
                secure_config.CONFIG_DB = original_db
                secure_config.CONFIG_KEY = original_key
