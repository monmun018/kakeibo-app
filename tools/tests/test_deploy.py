import tempfile
import unittest
from argparse import Namespace
from pathlib import Path
from unittest import mock
import os
import sys

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "src"))

from kakeibo_ops.commands import deploy
from kakeibo_ops.config import AppConfig


class DeployCommandTest(unittest.TestCase):
    def test_release_runs_build_push_then_deploy_in_order(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            config_file = root / "deploy.targets.yaml"
            config_file.write_text(
                "oci:\n"
                "  registry: asia-docker.pkg.dev\n"
                "  namespace: learn-java-beam\n"
                "  service_account_key_file: ~/.ssh/key.json\n"
                "main:\n"
                "  host: 1.2.3.4\n"
                "  user: ubuntu\n"
                "ocr:\n"
                "  host: 5.6.7.8\n"
                "  user: ubuntu\n"
            )
            args = Namespace(config=str(config_file), tag="v1", dry_run=True, stream_build_logs=False, repo_root=str(root))
            app_config = AppConfig(
                root_dir=root,
                env_file=root / ".env.prod",
                ocr_env_file=root / "ocr-service" / "deploy" / "ocr.env",
                compose_file=root / "docker-compose.prod.yml",
                ocr_compose_file=root / "ocr-service" / "deploy" / "docker-compose.vm.yml",
                ocr_env_example_file=root / "ocr-service" / "deploy" / "ocr.env.example",
                env_example_file=root / "tools" / "templates" / "env.prod.example",
                templates_dir=root / "tools" / "templates",
                release_dir=root / ".release",
                backend_health_url="http://127.0.0.1:8080/actuator/health",
                ocr_health_url="http://127.0.0.1:8000/health",
            )

            events: list[tuple[str, object]] = []

            def fake_preflight(targets: object, *, dry_run: bool) -> None:
                events.append(("preflight", dry_run))

            def fake_build_images(config: object, *, tag: str, services: object = None, dry_run: bool, stream_logs: bool = False, show_command: bool = True) -> None:
                events.append(("build", tuple(services or []), tag, dry_run, stream_logs, show_command))

            def fake_push_images(config: object, *, tag: str, services: object = None, dry_run: bool, stream_logs: bool = False, show_command: bool = True) -> None:
                events.append(("push", tuple(services or []), tag, dry_run, stream_logs, show_command))

            def fake_run_deploy_ocr_phase(target: object, oci: object, tag: str, call_args: Namespace) -> None:
                events.append(("deploy-ocr", target.host, getattr(oci, "registry", None), tag, call_args.dry_run))

            def fake_run_deploy_main_phase(target: object, oci: object, tag: str, call_args: Namespace) -> None:
                events.append(("deploy-main", target.host, getattr(oci, "registry", None), tag, call_args.dry_run))

            with mock.patch("kakeibo_ops.commands.deploy._app_config", return_value=app_config), mock.patch(
                "kakeibo_ops.commands.deploy._run_release_preflight",
                side_effect=fake_preflight,
            ), mock.patch(
                "kakeibo_ops.commands.deploy.build_images",
                side_effect=fake_build_images,
            ), mock.patch(
                "kakeibo_ops.commands.deploy.push_images",
                side_effect=fake_push_images,
            ), mock.patch(
                "kakeibo_ops.commands.deploy.authenticate_registry_if_needed_with_options",
            ), mock.patch(
                "kakeibo_ops.commands.deploy._run_deploy_ocr_phase",
                side_effect=fake_run_deploy_ocr_phase,
            ), mock.patch(
                "kakeibo_ops.commands.deploy._run_deploy_main_phase",
                side_effect=fake_run_deploy_main_phase,
            ):
                deploy.handle_release(args)

            self.assertEqual(
                events,
                [
                    ("preflight", True),
                    ("build", ("backend",), "v1", True, False, False),
                    ("build", ("frontend",), "v1", True, False, False),
                    ("build", ("receipt-ocr",), "v1", True, False, False),
                    ("push", ("backend",), "v1", True, False, False),
                    ("push", ("frontend",), "v1", True, False, False),
                    ("push", ("receipt-ocr",), "v1", True, False, False),
                    ("deploy-ocr", "5.6.7.8", "asia-docker.pkg.dev", "v1", True),
                    ("deploy-main", "1.2.3.4", "asia-docker.pkg.dev", "v1", True),
                ],
            )

    def test_run_release_preflight_checks_registry_and_both_hosts(self) -> None:
        targets = deploy.DeployTargetsConfig(
            main=deploy.DeployTargetConfig(
                host="1.2.3.4",
                user="ubuntu",
                ssh_key="~/.ssh/main.pem",
                remote_dir="/opt/kakeibo",
                sudo=False,
                env_file_name="prod.env",
                secrets_env_name=".env.prod",
            ),
            ocr=deploy.DeployTargetConfig(
                host="5.6.7.8",
                user="ubuntu",
                ssh_key="~/.ssh/ocr.pem",
                remote_dir="/opt/kakeibo-ocr",
                sudo=False,
                env_file_name="ocr.release.env",
                secrets_env_name="ocr.env",
            ),
        )
        events: list[tuple[str, object]] = []

        def fake_authenticate_registry_if_needed_with_options(*, dry_run: bool, show_progress: bool, show_command: bool) -> None:
            events.append(("auth", dry_run, show_progress, show_command))

        def fake_check_remote_connection(
            *,
            remote_user: str | None = None,
            remote_host: str | None = None,
            ssh_key: str | None = None,
            dry_run: bool = False,
            show_progress: bool = True,
            show_command: bool = True,
        ) -> None:
            events.append(("ssh", remote_host, remote_user, ssh_key, dry_run))

        with mock.patch(
            "kakeibo_ops.commands.deploy.authenticate_registry_if_needed_with_options",
            side_effect=fake_authenticate_registry_if_needed_with_options,
        ), mock.patch(
            "kakeibo_ops.commands.deploy.check_remote_connection",
            side_effect=fake_check_remote_connection,
        ):
            deploy._run_release_preflight(targets, dry_run=True)

        self.assertEqual(
            events,
            [
                ("auth", True, False, False),
                ("ssh", "5.6.7.8", "ubuntu", "~/.ssh/ocr.pem", True),
                ("ssh", "1.2.3.4", "ubuntu", "~/.ssh/main.pem", True),
            ],
        )

    def test_apply_oci_config_temporarily_sets_environment(self) -> None:
        previous = {
            "OCI_REGISTRY": os.environ.get("OCI_REGISTRY"),
            "OCI_NAMESPACE": os.environ.get("OCI_NAMESPACE"),
            "OCI_REPOSITORY_PREFIX": os.environ.get("OCI_REPOSITORY_PREFIX"),
            "OCI_TARGET_PLATFORM": os.environ.get("OCI_TARGET_PLATFORM"),
        }
        try:
            oci = deploy.OciConfig(
                registry="asia-docker.pkg.dev",
                namespace="learn-java-beam",
                repository_prefix="kakeibo",
                target_platform="linux/amd64",
                service_account_key_file="~/.ssh/key.json",
            )
            with deploy._apply_oci_config(oci):
                self.assertEqual(os.environ.get("OCI_REGISTRY"), "asia-docker.pkg.dev")
                self.assertEqual(os.environ.get("OCI_NAMESPACE"), "learn-java-beam")
                self.assertEqual(os.environ.get("OCI_REPOSITORY_PREFIX"), "kakeibo")
                self.assertEqual(os.environ.get("OCI_TARGET_PLATFORM"), "linux/amd64")
                self.assertEqual(os.environ.get("OCI_SERVICE_ACCOUNT_KEY_FILE"), "~/.ssh/key.json")
        finally:
            for key, value in previous.items():
                if value is None:
                    os.environ.pop(key, None)
                else:
                    os.environ[key] = value

    def test_login_registry_on_vm_syncs_key_then_logins_and_cleans_up(self) -> None:
        target = deploy.DeployTargetConfig(
            host="5.6.7.8",
            user="ubuntu",
            ssh_key="~/.ssh/ocr.pem",
            remote_dir="/opt/kakeibo-ocr",
            sudo=False,
            env_file_name="ocr.release.env",
            secrets_env_name="ocr.env",
        )
        oci = deploy.OciConfig(
            registry="asia-docker.pkg.dev",
            namespace="learn-java-beam",
            repository_prefix="kakeibo",
            target_platform="linux/amd64",
            service_account_key_file="~/.ssh/key.json",
        )
        events: list[tuple[str, object]] = []

        def fake_sync_registry_key_to_vm(target_arg: object, oci_arg: object, *, dry_run: bool, quiet: bool) -> None:
            events.append(("sync-key", target_arg.host, oci_arg.registry, dry_run, quiet))

        def fake_run_remote_command(*, remote_command: str, remote_user: str | None = None, remote_host: str | None = None, ssh_key: str | None = None, dry_run: bool = False, show_progress: bool = True, show_command: bool = True) -> None:
            events.append(("remote", remote_host, remote_user, ssh_key, dry_run, show_progress, show_command, remote_command))

        with mock.patch(
            "kakeibo_ops.commands.deploy._sync_registry_key_to_vm",
            side_effect=fake_sync_registry_key_to_vm,
        ), mock.patch(
            "kakeibo_ops.commands.deploy.run_remote_command",
            side_effect=fake_run_remote_command,
        ):
            deploy._login_registry_on_vm(target, oci, dry_run=True, quiet=True)

        self.assertEqual(events[0], ("sync-key", "5.6.7.8", "asia-docker.pkg.dev", True, True))
        self.assertIn("docker login -u _json_key --password-stdin", events[1][7])
        self.assertEqual(events[2][7], "rm -f /tmp/kakeibo-oci-key.json")
