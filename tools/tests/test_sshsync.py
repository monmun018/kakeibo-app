import sys
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "src"))

from kakeibo_ops.ops.sshsync import (
    build_remote_compose_command,
    build_remote_prepare_dir_command,
    build_ssh_command,
)


class SshCommandTest(unittest.TestCase):
    def test_build_ssh_command_uses_accept_new_host_keys(self) -> None:
        command = build_ssh_command(
            remote_user="alice",
            remote_host="example.com",
            ssh_key="/tmp/id_rsa",
            remote_command="true",
            batch_mode=True,
            connect_timeout_seconds=10,
        )
        self.assertEqual(
            command,
            [
                "ssh",
                "-o",
                "StrictHostKeyChecking=accept-new",
                "-o",
                "BatchMode=yes",
                "-o",
                "ConnectTimeout=10",
                "-i",
                "/tmp/id_rsa",
                "alice@example.com",
                "true",
            ],
        )

    def test_build_remote_compose_command_sources_secrets_and_release_env(self) -> None:
        command = build_remote_compose_command(
            "/opt/kakeibo",
            "prod.env",
            ".env.prod",
            bootstrap_secrets_from_example_name="env.prod.example",
        )
        self.assertIn("cd /opt/kakeibo", command)
        self.assertIn("if [ ! -f ./.env.prod ] && [ -f ./env.prod.example ]; then cp ./env.prod.example ./.env.prod; fi", command)
        self.assertIn("if [ -f ./.env.prod ]; then . ./.env.prod; fi", command)
        self.assertIn(". ./prod.env", command)
        self.assertIn("docker compose -f docker-compose.prod.yml pull", command)
        self.assertIn("docker compose -f docker-compose.prod.yml up -d --remove-orphans", command)

    def test_build_remote_compose_command_supports_custom_compose_and_env_names(self) -> None:
        command = build_remote_compose_command(
            "/opt/kakeibo-ocr",
            "ocr.release.env",
            "ocr.env",
            "docker-compose.vm.yml",
            ensure_remote_dir=True,
            bootstrap_secrets_from_example_name="ocr.env.example",
        )
        self.assertIn("mkdir -p /opt/kakeibo-ocr", command)
        self.assertIn("cd /opt/kakeibo-ocr", command)
        self.assertIn("if [ ! -f ./ocr.env ] && [ -f ./ocr.env.example ]; then cp ./ocr.env.example ./ocr.env; fi", command)
        self.assertIn("if [ -f ./ocr.env ]; then . ./ocr.env; fi", command)
        self.assertIn(". ./ocr.release.env", command)
        self.assertIn("docker compose -f docker-compose.vm.yml pull", command)
        self.assertIn("docker compose -f docker-compose.vm.yml up -d --remove-orphans", command)

    def test_build_remote_prepare_dir_command_without_sudo(self) -> None:
        command = build_remote_prepare_dir_command("/opt/kakeibo-ocr")
        self.assertEqual(command, "mkdir -p /opt/kakeibo-ocr")

    def test_build_remote_prepare_dir_command_with_sudo(self) -> None:
        command = build_remote_prepare_dir_command("/opt/kakeibo-ocr", use_sudo=True)
        self.assertEqual(
            command,
            'sudo mkdir -p /opt/kakeibo-ocr && sudo chown -R "$(id -un):$(id -gn)" /opt/kakeibo-ocr',
        )
