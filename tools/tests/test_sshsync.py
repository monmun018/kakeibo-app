import unittest
from pathlib import Path
import tempfile
from unittest import mock
import sys

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "src"))

from kakeibo_ops.ops.sshsync import (
    _friendly_ssh_error,
    build_remote_compose_command,
    build_remote_prepare_dir_command,
    build_rsync_command,
    build_ssh_command,
    check_remote_connection,
    sync_assets,
)


class RsyncCommandTest(unittest.TestCase):
    def test_builds_rsync_command_with_dry_run(self) -> None:
        command = build_rsync_command(
            src_dir="./frontend",
            target_dir="/data/workspace/frontend",
            remote_user="alice",
            remote_host="example.com",
            ssh_key="/tmp/id_rsa",
            dry_run=True,
        )
        self.assertIn("--dry-run", command)
        self.assertEqual(command[-1], "alice@example.com:/data/workspace/frontend")

    def test_builds_rsync_command_without_explicit_ssh_key(self) -> None:
        command = build_rsync_command(
            src_dir="./frontend",
            target_dir="/data/workspace/frontend",
            remote_user="alice",
            remote_host="example.com",
            ssh_key=None,
        )
        self.assertEqual(command[:4], ["rsync", "-az", "-e", "ssh -o StrictHostKeyChecking=accept-new"])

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

    def test_friendly_ssh_error_explains_known_hosts_issue(self) -> None:
        message = _friendly_ssh_error(
            host="35.240.129.182",
            ssh_key="/home/mun/.ssh/dev_env",
            stderr="Host key verification failed.\n",
        )
        self.assertIn("ssh-keygen -R 35.240.129.182", message)

    def test_check_remote_connection_raises_friendly_error(self) -> None:
        with mock.patch("subprocess.run", return_value=mock.Mock(returncode=255, stderr="Permission denied (publickey).\n")):
            with self.assertRaisesRegex(RuntimeError, "ssh-add"):
                check_remote_connection(
                    remote_user="alice",
                    remote_host="example.com",
                    ssh_key="/tmp/id_rsa",
                    dry_run=False,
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

    def test_sync_assets_stages_only_compose_and_env(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            compose_file = root / "docker-compose.prod.yml"
            env_file = root / "prod.env"
            example_file = root / "env.prod.example"
            secrets_file = root / ".env.prod"
            compose_file.write_text("services: {}\n")
            env_file.write_text("BACKEND_IMAGE=example/backend:v1\n")
            example_file.write_text("HOST_IP=1.2.3.4\n")
            secrets_file.write_text("CORS_ALLOWED_ORIGINS=http://1.2.3.4:3000\n")

            captured: dict[str, object] = {}

            def fake_sync_dir(**kwargs: object) -> None:
                src_dir = Path(str(kwargs["src_dir"]).rstrip("/"))
                captured["files"] = sorted(path.name for path in src_dir.iterdir())
                captured["target_dir"] = kwargs["target_dir"]

            with mock.patch("kakeibo_ops.ops.sshsync.sync_dir", side_effect=fake_sync_dir):
                sync_assets(
                    root_dir=root,
                    compose_file=compose_file,
                    env_file=env_file,
                    extra_files=[example_file, secrets_file],
                    remote_dir="/opt/kakeibo",
                    remote_user="alice",
                    remote_host="example.com",
                    ssh_key="/tmp/id_rsa",
                    dry_run=True,
                )

            self.assertEqual(captured["files"], [".env.prod", "docker-compose.prod.yml", "env.prod.example", "prod.env"])
            self.assertEqual(captured["target_dir"], "/opt/kakeibo")

    def test_sync_assets_can_stage_ocr_vm_compose(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            compose_file = root / "docker-compose.vm.yml"
            env_file = root / "ocr.release.env"
            example_file = root / "ocr.env.example"
            secrets_file = root / "ocr.env"
            compose_file.write_text("services: {receipt-ocr: {}}\n")
            env_file.write_text("RECEIPT_OCR_IMAGE=example/ocr:v1\n")
            example_file.write_text("RECEIPT_OCR_IMAGE=example/ocr:prod\n")
            secrets_file.write_text("OCR_SERVICE_WORKERS=1\n")

            captured: dict[str, object] = {}

            def fake_sync_dir(**kwargs: object) -> None:
                src_dir = Path(str(kwargs["src_dir"]).rstrip("/"))
                captured["files"] = sorted(path.name for path in src_dir.iterdir())
                captured["target_dir"] = kwargs["target_dir"]

            with mock.patch("kakeibo_ops.ops.sshsync.sync_dir", side_effect=fake_sync_dir):
                sync_assets(
                    root_dir=root,
                    compose_file=compose_file,
                    env_file=env_file,
                    extra_files=[example_file, secrets_file],
                    remote_dir="/opt/kakeibo-ocr",
                    remote_user="alice",
                    remote_host="example.com",
                    ssh_key="/tmp/id_rsa",
                    dry_run=True,
                )

            self.assertEqual(captured["files"], ["docker-compose.vm.yml", "ocr.env", "ocr.env.example", "ocr.release.env"])
            self.assertEqual(captured["target_dir"], "/opt/kakeibo-ocr")
