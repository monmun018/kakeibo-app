"""Check preview isolation without starting services or printing resolved credentials."""

import importlib.util
import io
import json
import os
from pathlib import Path
import shutil
import subprocess
import tarfile
import tempfile
import unittest
from unittest.mock import patch

SKILL = Path(__file__).resolve().parents[2] / ".agents/skills/staging-preview"
SPEC = importlib.util.spec_from_file_location("preview", SKILL / "preview.py")
preview = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(preview)


class PreviewTest(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory(prefix="target with spaces ")
        self.addCleanup(tmp.cleanup)
        self.target = Path(tmp.name).resolve()
        subprocess.run(["git", "init", "-q", str(self.target)], check=True)
        for name in ("backend", "frontend"):
            (self.target / name).mkdir()
            (self.target / name / "Dockerfile").touch()
        nginx = self.target / "deploy/nginx"
        nginx.mkdir(parents=True)
        (nginx / "default.conf.template").write_text("server {}")
        self.addCleanup(os.chdir, Path.cwd())
        os.chdir(self.target / "frontend")

    def init(self, port, https=False):
        run = preview.initialize(294, port, "127.0.0.1", https, None)
        self.addCleanup(shutil.rmtree, run, ignore_errors=True)
        return run

    @unittest.skipUnless(shutil.which("docker"), "Docker Compose required")
    def test_compose_config_ignores_shell_and_resolves_target_without_skill(self):
        version = subprocess.run(
            ["docker", "--context", "server9", "compose", "version"], capture_output=True
        )
        if version.returncode:
            self.skipTest("Docker Compose plugin unavailable")
        keys = ("JWT_SECRET", "BFF_SHARED_SECRET", "AUTH_TOKEN_ENCRYPTION_KEY", "DB_PASSWORD",
                "MONGO_INITDB_ROOT_PASSWORD", "RABBITMQ_PASSWORD")
        inherited = {
            **dict.fromkeys(keys, "inherited"),
            "APP_ORIGIN": "http://wrong.invalid",
            "REPO_WORKTREE": "/wrong",
            "SESSION_COOKIE_NAME": "inherited",
            "COMPOSE_PROJECT_NAME": "wrong",
            "COMPOSE_FILE": "/wrong.yml",
            "COMPOSE_PROFILES": "mail",
        }
        with patch.dict(os.environ, inherited):
            configs = []
            for port, https in [(3294, False), (3394, True)]:
                run = self.init(port, https)
                result = preview.compose(run, "config", "--format", "json", stdout=subprocess.PIPE)
                config = json.loads(result.stdout)
                configs.append(config)
                self.assertEqual(config["name"], run.name)
                services = config["services"]
                self.assertFalse("mailpit" in services)
                for name in ("frontend", "backend"):
                    self.assertEqual(Path(services[name]["build"]["context"]), self.target / name)
                env = services["frontend"]["environment"]
                self.assertEqual(env["SESSION_COOKIE_NAME"], run.name + "_session")
                self.assertEqual(env["APP_ORIGIN"], f"{'https' if https else 'http'}://127.0.0.1:{port}")
                self.assertTrue(b"inherited" not in result.stdout)
                self.assertTrue(env["BFF_SHARED_SECRET"] == services["backend"]["environment"]["BFF_SHARED_SECRET"])
                if https:
                    self.assertFalse(services["frontend"].get("ports"))
                    gateway = services["gateway"]
                    self.assertNotIn("build", gateway)
                    self.assertTrue(gateway["volumes"][0]["read_only"])
                    self.assertEqual(gateway["ports"][0]["published"], str(port))
            first, second = configs
            self.assertNotEqual(first["name"], second["name"])
            self.assertTrue(first["services"]["backend"]["environment"]["JWT_SECRET"]
                            != second["services"]["backend"]["environment"]["JWT_SECRET"])
            names = [{v["name"] for v in c["volumes"].values()} for c in configs]
            self.assertTrue(names[0].isdisjoint(names[1]))

    def test_only_runtime_material_reaches_gateway(self):
        run = self.init(3294, True)
        with tarfile.open(fileobj=io.BytesIO(preview.gateway_archive(run))) as archive:
            self.assertEqual(set(archive.getnames()), {"server.crt", "server.key", "default.conf.template"})
            self.assertEqual(archive.getmember("server.key").mode & 0o777, 0o600)
        self.assertFalse((run / "tls/ca.key").exists())
        with patch.object(preview.subprocess, "run") as docker:
            preview.operate(run, "up")
            _, seed, start = docker.call_args_list
            self.assertEqual(seed.args[0][-1], "gateway-init")
            self.assertTrue(seed.kwargs["input"] == preview.gateway_archive(run))
            self.assertEqual(start.args[0][-3:], ["up", "-d", "--build"])

    def test_never_started_run_only_cleans_local_state(self):
        run = self.init(3294)
        with patch.object(preview.subprocess, "run") as docker:
            preview.operate(run, "down")
            self.assertEqual(docker.call_count, 0)
        self.assertFalse(run.exists())

    def test_cleanup_only_targets_owner_and_preserves_state_on_failure(self):
        first, second = self.init(3294), self.init(3394)
        with patch.object(preview.subprocess, "run") as docker:
            preview.operate(first, "up")
            preview.operate(second, "up")
            preview.operate(first, "down")
            args = docker.call_args.args[0]
            self.assertEqual(args[:4], ["docker", "--context", "server9", "compose"])
            self.assertEqual(args[args.index("-p") + 1], first.name)
            self.assertNotIn("--remove-orphans", args)
            self.assertTrue(second.exists())
            self.assertFalse(first.exists())
            docker.side_effect = subprocess.CalledProcessError(1, "docker")
            with self.assertRaises(subprocess.CalledProcessError):
                preview.operate(second, "down")
            self.assertTrue((second / ".env").exists())
            with self.assertRaises(ValueError):
                preview.operate(self.target, "down")

    def test_partial_startup_remains_recoverable(self):
        run = self.init(3294)
        with patch.object(preview.subprocess, "run") as docker:
            docker.side_effect = [None, subprocess.CalledProcessError(1, "docker"), None]
            with self.assertRaises(subprocess.CalledProcessError):
                preview.operate(run, "up")
            preview.operate(run, "down")
            self.assertIn("down", docker.call_args.args[0])
            self.assertFalse(run.exists())
