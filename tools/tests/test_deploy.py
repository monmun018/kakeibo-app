import sys
import unittest
from argparse import Namespace
from pathlib import Path
from unittest import mock

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "src"))

from kakeibo_ops.commands import deploy


class DeployCommandTest(unittest.TestCase):
    def test_update_vm_all_runs_remote_compose_command(self) -> None:
        events: list[tuple[str, object]] = []

        def fake_run_remote_command(**kwargs: object) -> None:
            events.append(("remote", kwargs["remote_host"], kwargs["remote_command"], kwargs["dry_run"]))

        with mock.patch("kakeibo_ops.commands.deploy.run_remote_command", side_effect=fake_run_remote_command):
            deploy.handle_update_vm(
                Namespace(
                    scope="all",
                    remote_dir=None,
                    env_file_name=None,
                    secrets_env_name=None,
                    remote_user="ubuntu",
                    remote_host="1.2.3.4",
                    ssh_key="~/.ssh/main.pem",
                    sudo=False,
                    dry_run=True,
                )
            )

        self.assertEqual(len(events), 1)
        self.assertEqual(events[0][1], "1.2.3.4")
        self.assertIn("docker compose -f docker-compose.prod.yml pull", str(events[0][2]))
        self.assertTrue(events[0][3])

    def test_update_vm_with_sudo_prepares_remote_dir_first(self) -> None:
        events: list[str] = []

        def fake_run_remote_command(**kwargs: object) -> None:
            events.append(str(kwargs["remote_command"]))

        with mock.patch("kakeibo_ops.commands.deploy.run_remote_command", side_effect=fake_run_remote_command):
            deploy.handle_update_vm(
                Namespace(
                    scope="all",
                    remote_dir=None,
                    env_file_name=None,
                    secrets_env_name=None,
                    remote_user="ubuntu",
                    remote_host="1.2.3.4",
                    ssh_key=None,
                    sudo=True,
                    dry_run=True,
                )
            )

        self.assertEqual(len(events), 2)
        self.assertIn("sudo mkdir -p /opt/kakeibo", events[0])
        self.assertIn("docker compose -f docker-compose.prod.yml up -d --remove-orphans", events[1])

    def test_update_vm_ocr_only_uses_ocr_compose_defaults(self) -> None:
        events: list[str] = []

        def fake_run_remote_command(**kwargs: object) -> None:
            events.append(str(kwargs["remote_command"]))

        with mock.patch("kakeibo_ops.commands.deploy.run_remote_command", side_effect=fake_run_remote_command):
            deploy.handle_update_vm(
                Namespace(
                    scope="ocr-only",
                    remote_dir=None,
                    env_file_name=None,
                    secrets_env_name=None,
                    remote_user="ubuntu",
                    remote_host="5.6.7.8",
                    ssh_key="~/.ssh/ocr.pem",
                    sudo=False,
                    dry_run=True,
                )
            )

        self.assertEqual(len(events), 1)
        self.assertIn("docker-compose.vm.yml", events[0])
        self.assertIn(". ./ocr.release.env", events[0])
