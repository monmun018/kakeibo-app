import os
import tempfile
import unittest
from pathlib import Path
from unittest import mock
import sys

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "src"))

from kakeibo_ops.config import AppConfig
from kakeibo_ops.ops.images import (
    ImageConfigError,
    authenticate_registry_if_needed,
    build_image_command,
    image_ref,
    publish_image_commands,
    push_image_command,
    resolve_buildx_command,
    select_targets,
    should_use_buildx,
)


class ImageHelpersTest(unittest.TestCase):
    def _config(self, root: Path) -> AppConfig:
        templates_dir = root / "tools" / "templates"
        templates_dir.mkdir(parents=True, exist_ok=True)
        return AppConfig(
            root_dir=root,
            env_file=root / ".env.prod",
            ocr_env_file=root / "ocr-service" / "deploy" / "ocr.env",
            compose_file=root / "docker-compose.prod.yml",
            ocr_compose_file=root / "ocr-service" / "deploy" / "docker-compose.vm.yml",
            ocr_env_example_file=root / "ocr-service" / "deploy" / "ocr.env.example",
            env_example_file=root / "tools" / "templates" / "env.prod.example",
            templates_dir=templates_dir,
            release_dir=root / ".release",
            backend_health_url="http://127.0.0.1:8080/actuator/health",
            ocr_health_url="http://127.0.0.1:8000/health",
        )

    def test_image_ref_uses_registry_namespace_and_prefix(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            config = self._config(Path(tmp))
            with mock.patch.dict(
                os.environ,
                {
                    "OCI_REGISTRY": "asia-northeast1-docker.pkg.dev",
                    "OCI_NAMESPACE": "my-project/my-repo",
                    "OCI_REPOSITORY_PREFIX": "kakeibo",
                },
                clear=False,
            ):
                self.assertEqual(
                    image_ref(config, "backend", "abc123"),
                    "asia-northeast1-docker.pkg.dev/my-project/my-repo/kakeibo/backend:abc123",
                )

    def test_build_and_push_commands_use_image_ref_on_linux(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            config = self._config(root)
            with mock.patch("platform.system", return_value="Linux"), mock.patch(
                "shutil.which",
                side_effect=lambda name: "docker",
            ), mock.patch.dict(
                os.environ,
                {
                    "OCI_REGISTRY": "registry.example.com",
                    "OCI_NAMESPACE": "team",
                },
                clear=False,
            ):
                build_command = build_image_command(config, "frontend", "v1")
                push_command = push_image_command(config, "frontend", "v1")
            self.assertEqual(
                build_command[:4],
                ["docker", "build", "-t", "registry.example.com/team/frontend:v1"],
            )
            self.assertEqual(build_command[-1], str(root / "frontend"))
            self.assertEqual(push_command, ["docker", "push", "registry.example.com/team/frontend:v1"])

    def test_build_command_uses_buildx_on_macos(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            config = self._config(root)
            with mock.patch("platform.system", return_value="Darwin"), mock.patch(
                "shutil.which",
                side_effect=lambda name: "docker-buildx" if name == "docker-buildx" else "docker",
            ), mock.patch.dict(
                os.environ,
                {
                    "OCI_REGISTRY": "registry.example.com",
                    "OCI_NAMESPACE": "team",
                },
                clear=False,
            ):
                build_command = build_image_command(config, "backend", "v2")
            self.assertEqual(build_command[:6], ["docker-buildx", "build", "--platform", "linux/amd64", "--load", "-t"])

    def test_build_command_can_override_target_platform_on_macos(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            config = self._config(root)
            with mock.patch("platform.system", return_value="Darwin"), mock.patch(
                "shutil.which",
                side_effect=lambda name: "docker-buildx" if name == "docker-buildx" else "docker",
            ), mock.patch.dict(
                os.environ,
                {
                    "OCI_REGISTRY": "registry.example.com",
                    "OCI_NAMESPACE": "team",
                    "OCI_TARGET_PLATFORM": "linux/arm64",
                },
                clear=False,
            ):
                build_command = build_image_command(config, "backend", "v2")
            self.assertEqual(build_command[2:4], ["--platform", "linux/arm64"])

    def test_publish_commands_use_buildx_push_on_macos(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            config = self._config(root)
            with mock.patch("platform.system", return_value="Darwin"), mock.patch(
                "shutil.which",
                side_effect=lambda name: "docker-buildx" if name == "docker-buildx" else "docker",
            ), mock.patch.dict(
                os.environ,
                {
                    "OCI_REGISTRY": "registry.example.com",
                    "OCI_NAMESPACE": "team",
                },
                clear=False,
            ):
                publish_commands = publish_image_commands(config, "receipt-ocr", "v3")
            self.assertEqual(len(publish_commands), 1)
            self.assertEqual(
                publish_commands[0][:7],
                ["docker-buildx", "build", "--platform", "linux/amd64", "--provenance=false", "--push", "-t"],
            )
            self.assertEqual(publish_commands[0][7], "registry.example.com/team/receipt-ocr:v3")

    def test_publish_commands_use_buildx_for_lambda_ocr_on_linux(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            config = self._config(root)
            with mock.patch("platform.system", return_value="Linux"), mock.patch(
                "shutil.which",
                side_effect=lambda name: "docker-buildx" if name == "docker-buildx" else "docker",
            ), mock.patch.dict(
                os.environ,
                {
                    "OCI_REGISTRY": "registry.example.com",
                    "OCI_NAMESPACE": "team",
                },
                clear=False,
            ):
                publish_commands = publish_image_commands(config, "receipt-ocr", "v3")
            self.assertEqual(
                publish_commands,
                [
                    [
                        "docker-buildx",
                        "build",
                        "--platform",
                        "linux/amd64",
                        "--provenance=false",
                        "--push",
                        "-t",
                        "registry.example.com/team/receipt-ocr:v3",
                        "-f",
                        str(root / "ocr-service" / "Dockerfile"),
                        str(root / "ocr-service"),
                    ],
                ],
            )

    def test_publish_commands_use_docker_build_then_push_on_linux_for_non_lambda(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            config = self._config(root)
            with mock.patch("platform.system", return_value="Linux"), mock.patch(
                "shutil.which",
                side_effect=lambda name: "docker",
            ), mock.patch.dict(
                os.environ,
                {
                    "OCI_REGISTRY": "registry.example.com",
                    "OCI_NAMESPACE": "team",
                },
                clear=False,
            ):
                publish_commands = publish_image_commands(config, "frontend", "v3")
            self.assertEqual(
                publish_commands,
                [
                    [
                        "docker",
                        "build",
                        "-t",
                        "registry.example.com/team/frontend:v3",
                        "-f",
                        str(root / "frontend" / "Dockerfile"),
                        str(root / "frontend"),
                    ],
                    ["docker", "push", "registry.example.com/team/frontend:v3"],
                ],
            )

    def test_resolve_buildx_command_prefers_standalone_binary(self) -> None:
        with mock.patch(
            "shutil.which",
            side_effect=lambda name: "docker-buildx" if name == "docker-buildx" else "docker",
        ):
            self.assertEqual(resolve_buildx_command(), ["docker-buildx"])

    def test_should_use_buildx_only_on_macos(self) -> None:
        with mock.patch("platform.system", return_value="Darwin"):
            self.assertTrue(should_use_buildx())
        with mock.patch("platform.system", return_value="Linux"):
            self.assertFalse(should_use_buildx())

    def test_authenticate_registry_if_needed_uses_json_key_login(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            key_file = Path(tmp) / "key.json"
            key_file.write_text('{"type":"service_account"}')
            with mock.patch.dict(
                os.environ,
                {
                    "OCI_REGISTRY": "asia-docker.pkg.dev",
                    "OCI_NAMESPACE": "learn-java-beam",
                    "OCI_SERVICE_ACCOUNT_KEY_FILE": str(key_file),
                },
                clear=False,
            ), mock.patch("subprocess.run", return_value=mock.Mock(returncode=0, stderr="", stdout="")) as run_mock, mock.patch("shutil.which", return_value="docker"):
                authenticate_registry_if_needed(dry_run=False)

            run_mock.assert_called_once()
            args, kwargs = run_mock.call_args
            self.assertEqual(
                args[0],
                ["docker", "login", "-u", "_json_key", "--password-stdin", "https://asia-docker.pkg.dev"],
            )
            self.assertEqual(kwargs["input"], '{"type":"service_account"}')
            self.assertTrue(kwargs["text"])
            self.assertFalse(kwargs["check"])

    def test_authenticate_registry_if_needed_skips_when_unset(self) -> None:
        with mock.patch.dict(os.environ, {}, clear=True), mock.patch("subprocess.run") as run_mock:
            authenticate_registry_if_needed(dry_run=False)
        run_mock.assert_not_called()

    def test_select_targets_rejects_unknown_service(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            config = self._config(Path(tmp))
            with self.assertRaises(ImageConfigError):
                select_targets(config, ["api"])
