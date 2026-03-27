import os
import subprocess
import sys
import unittest
from pathlib import Path


class CliSmokeTest(unittest.TestCase):
    def test_module_help(self) -> None:
        root = Path(__file__).resolve().parents[1]
        env = os.environ.copy()
        env["PYTHONPATH"] = str(root / "src")
        result = subprocess.run(
            [sys.executable, "-m", "kakeibo_ops", "--help"],
            env=env,
            check=False,
            capture_output=True,
            text=True,
        )
        self.assertEqual(result.returncode, 0)
        self.assertIn("kakeiboctl", result.stdout)
        self.assertIn("image", result.stdout)
        self.assertIn("release", result.stdout)

    def test_image_help(self) -> None:
        root = Path(__file__).resolve().parents[1]
        env = os.environ.copy()
        env["PYTHONPATH"] = str(root / "src")
        result = subprocess.run(
            [sys.executable, "-m", "kakeibo_ops", "image", "--help"],
            env=env,
            check=False,
            capture_output=True,
            text=True,
        )
        self.assertEqual(result.returncode, 0)
        self.assertIn("publish", result.stdout)

    def test_release_help(self) -> None:
        root = Path(__file__).resolve().parents[1]
        env = os.environ.copy()
        env["PYTHONPATH"] = str(root / "src")
        result = subprocess.run(
            [sys.executable, "-m", "kakeibo_ops", "release", "--help"],
            env=env,
            check=False,
            capture_output=True,
            text=True,
        )
        self.assertEqual(result.returncode, 0)
        self.assertIn("write-env", result.stdout)

    def test_deploy_bootstrap_vm_help(self) -> None:
        root = Path(__file__).resolve().parents[1]
        env = os.environ.copy()
        env["PYTHONPATH"] = str(root / "src")
        result = subprocess.run(
            [sys.executable, "-m", "kakeibo_ops", "deploy", "bootstrap-vm", "--help"],
            env=env,
            check=False,
            capture_output=True,
            text=True,
        )
        self.assertEqual(result.returncode, 0)
        self.assertIn("Docker Engine", result.stdout)

    def test_deploy_release_help(self) -> None:
        root = Path(__file__).resolve().parents[1]
        env = os.environ.copy()
        env["PYTHONPATH"] = str(root / "src")
        result = subprocess.run(
            [sys.executable, "-m", "kakeibo_ops", "deploy", "release", "--help"],
            env=env,
            check=False,
            capture_output=True,
            text=True,
        )
        self.assertEqual(result.returncode, 0)
        self.assertIn("--config", result.stdout)
        self.assertIn("bootstrap OCR/main VMs", result.stdout)

    def test_deploy_ocr_sync_assets_help(self) -> None:
        root = Path(__file__).resolve().parents[1]
        env = os.environ.copy()
        env["PYTHONPATH"] = str(root / "src")
        result = subprocess.run(
            [sys.executable, "-m", "kakeibo_ops", "deploy", "ocr-sync-assets", "--help"],
            env=env,
            check=False,
            capture_output=True,
            text=True,
        )
        self.assertEqual(result.returncode, 0)
        self.assertIn("/opt/kakeibo-ocr", result.stdout)
        self.assertIn("--sudo", result.stdout)

    def test_deploy_ocr_pull_up_help(self) -> None:
        root = Path(__file__).resolve().parents[1]
        env = os.environ.copy()
        env["PYTHONPATH"] = str(root / "src")
        result = subprocess.run(
            [sys.executable, "-m", "kakeibo_ops", "deploy", "ocr-pull-up", "--help"],
            env=env,
            check=False,
            capture_output=True,
            text=True,
        )
        self.assertEqual(result.returncode, 0)
        self.assertIn("ocr.release.env", result.stdout)
        self.assertIn("--sudo", result.stdout)

    def test_deploy_ocr_release_help(self) -> None:
        root = Path(__file__).resolve().parents[1]
        env = os.environ.copy()
        env["PYTHONPATH"] = str(root / "src")
        result = subprocess.run(
            [sys.executable, "-m", "kakeibo_ops", "deploy", "ocr-release", "--help"],
            env=env,
            check=False,
            capture_output=True,
            text=True,
        )
        self.assertEqual(result.returncode, 0)
        self.assertIn("/opt/kakeibo-ocr", result.stdout)
        self.assertIn("--sudo", result.stdout)

    def test_deploy_main_release_help(self) -> None:
        root = Path(__file__).resolve().parents[1]
        env = os.environ.copy()
        env["PYTHONPATH"] = str(root / "src")
        result = subprocess.run(
            [sys.executable, "-m", "kakeibo_ops", "deploy", "main-release", "--help"],
            env=env,
            check=False,
            capture_output=True,
            text=True,
        )
        self.assertEqual(result.returncode, 0)
        self.assertIn("--remote-dir", result.stdout)
        self.assertIn("--tag", result.stdout)
