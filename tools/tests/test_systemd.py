import tempfile
import unittest
from pathlib import Path
import sys

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "src"))

from kakeibo_ops.config import AppConfig
from kakeibo_ops.ops.systemd import render_service_unit


class SystemdRenderTest(unittest.TestCase):
    def test_renders_expected_paths(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            templates = root / "tools" / "sre" / "templates"
            templates.mkdir(parents=True)
            (templates / "kakeibo.service.j2").write_text("WorkingDirectory=__ROOT_DIR__\nEnvironmentFile=__ENV_FILE__\n")
            config = AppConfig(
                root_dir=root,
                env_file=root / ".env.prod",
                ocr_env_file=root / "ocr-service" / "deploy" / "ocr.env",
                compose_file=root / "docker-compose.prod.yml",
                ocr_compose_file=root / "ocr-service" / "deploy" / "docker-compose.vm.yml",
                ocr_env_example_file=root / "ocr-service" / "deploy" / "ocr.env.example",
                env_example_file=root / "tools" / "sre" / "templates" / "env.prod.example",
                templates_dir=templates,
                release_dir=root / ".release",
                backend_health_url="http://127.0.0.1:8080/actuator/health",
                ocr_health_url="http://127.0.0.1:8000/health",
            )
            rendered = render_service_unit(config)
            self.assertIn(str(root), rendered)
            self.assertIn(str(root / ".env.prod"), rendered)
