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
        self.assertIn("deploy", result.stdout)
        self.assertNotIn("compose", result.stdout)
        self.assertNotIn("env", result.stdout)
        self.assertNotIn("health", result.stdout)
        self.assertNotIn("ocr", result.stdout)
        self.assertNotIn("service", result.stdout)
        self.assertNotIn("image", result.stdout)
        self.assertNotIn("release", result.stdout)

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

    def test_deploy_ui_help(self) -> None:
        root = Path(__file__).resolve().parents[1]
        env = os.environ.copy()
        env["PYTHONPATH"] = str(root / "src")
        result = subprocess.run(
            [sys.executable, "-m", "kakeibo_ops", "deploy", "ui", "--help"],
            env=env,
            check=False,
            capture_output=True,
            text=True,
        )
        self.assertEqual(result.returncode, 0)
        self.assertIn("localhost web UI", result.stdout)
        self.assertIn("--port", result.stdout)

    def test_deploy_update_vm_help(self) -> None:
        root = Path(__file__).resolve().parents[1]
        env = os.environ.copy()
        env["PYTHONPATH"] = str(root / "src")
        result = subprocess.run(
            [sys.executable, "-m", "kakeibo_ops", "deploy", "update-vm", "--help"],
            env=env,
            check=False,
            capture_output=True,
            text=True,
        )
        self.assertEqual(result.returncode, 0)
        self.assertIn("--scope", result.stdout)
        self.assertIn("ocr-only", result.stdout)
        self.assertIn("--sudo", result.stdout)

    def test_removed_deploy_commands_are_not_available(self) -> None:
        root = Path(__file__).resolve().parents[1]
        env = os.environ.copy()
        env["PYTHONPATH"] = str(root / "src")
        for command in ("sync-src", "sync-assets", "pull-up", "ocr-sync-assets", "ocr-pull-up"):
            with self.subTest(command=command):
                result = subprocess.run(
                    [sys.executable, "-m", "kakeibo_ops", "deploy", command, "--help"],
                    env=env,
                    check=False,
                    capture_output=True,
                    text=True,
                )
                self.assertNotEqual(result.returncode, 0)
