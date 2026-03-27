import tempfile
import unittest
from pathlib import Path
from unittest import mock
import sys

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "src"))

from kakeibo_ops.config import AppConfig
from kakeibo_ops.ops.compose import compose_env, detect_compose_command


class ComposeHelpersTest(unittest.TestCase):
    def test_detect_prefers_docker_compose(self) -> None:
        with mock.patch("shutil.which", side_effect=lambda name: "/usr/bin/docker" if name == "docker" else None):
            with mock.patch("subprocess.run") as run:
                run.return_value.returncode = 0
                self.assertEqual(detect_compose_command(), ["/usr/bin/docker", "compose"])

    def test_compose_env_loads_env_file(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            env_file = root / ".env.prod"
            env_file.write_text("FOO=bar\n")
            config = AppConfig(
                root_dir=root,
                env_file=env_file,
                ocr_env_file=root / "ocr-service" / "deploy" / "ocr.env",
                compose_file=root / "docker-compose.prod.yml",
                ocr_compose_file=root / "ocr-service" / "deploy" / "docker-compose.vm.yml",
                ocr_env_example_file=root / "ocr-service" / "deploy" / "ocr.env.example",
                env_example_file=root / "tools" / "sre" / "templates" / "env.prod.example",
                templates_dir=root,
                release_dir=root / ".release",
                backend_health_url="http://127.0.0.1:8080/actuator/health",
                ocr_health_url="http://127.0.0.1:8000/health",
            )
            self.assertEqual(compose_env(config)["FOO"], "bar")
