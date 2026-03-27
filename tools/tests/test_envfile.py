import tempfile
import unittest
from pathlib import Path
import sys

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "src"))

from kakeibo_ops.config import AppConfig
from kakeibo_ops.ops.envfile import ensure_env_prod, parse_env_file, render_deploy_env_prod


class EnvFileTest(unittest.TestCase):
    def make_config(self, root: Path) -> AppConfig:
        templates = root / "tools" / "templates"
        templates.mkdir(parents=True)
        (templates / "env.prod.example").write_text("HOST_IP=__HOST_IP__\nVALUE=test\n")
        return AppConfig(
            root_dir=root,
            env_file=root / ".env.prod",
            ocr_env_file=root / "ocr-service" / "deploy" / "ocr.env",
            compose_file=root / "docker-compose.prod.yml",
            ocr_compose_file=root / "ocr-service" / "deploy" / "docker-compose.vm.yml",
            ocr_env_example_file=root / "ocr-service" / "deploy" / "ocr.env.example",
            env_example_file=root / "tools" / "templates" / "env.prod.example",
            templates_dir=templates,
            release_dir=root / ".release",
            backend_health_url="http://127.0.0.1:8080/actuator/health",
            ocr_health_url="http://127.0.0.1:8000/health",
        )

    def test_generates_env_file_from_template(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            config = self.make_config(root)
            path, created = ensure_env_prod(config, host_ip="1.2.3.4")
            self.assertTrue(created)
            self.assertEqual(path.read_text(), "HOST_IP=1.2.3.4\nVALUE=test\n")

    def test_parse_env_file_ignores_comments(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            env_path = Path(tmp) / ".env.prod"
            env_path.write_text("# comment\nFOO=bar\nEMPTY=\n")
            self.assertEqual(parse_env_file(env_path)["FOO"], "bar")
            self.assertEqual(parse_env_file(env_path)["EMPTY"], "")

    def test_render_deploy_env_prod_updates_host_ip_and_cors(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            config = self.make_config(root)
            config.env_file.write_text(
                "HOST_IP=34.84.213.34\n"
                "CORS_ALLOWED_ORIGINS=http://localhost:3000,http://34.84.213.34:3000\n"
                "JWT_SECRET=test\n"
            )
            rendered = render_deploy_env_prod(config, "34.21.159.7")
            self.assertIn("HOST_IP=34.21.159.7\n", rendered)
            self.assertIn("CORS_ALLOWED_ORIGINS=http://localhost:3000,http://34.21.159.7:3000\n", rendered)
            self.assertIn("JWT_SECRET=test\n", rendered)

    def test_render_deploy_env_prod_falls_back_to_template_when_missing(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            config = self.make_config(root)
            rendered = render_deploy_env_prod(config, "10.0.0.1")
            self.assertEqual(rendered, "HOST_IP=10.0.0.1\nVALUE=test\nCORS_ALLOWED_ORIGINS=http://localhost:3000,http://10.0.0.1:3000\n")
