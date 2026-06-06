import sys
import tempfile
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "src"))

from kakeibo_ops.deploy_ui import (
    build_attached_env_sync_commands,
    build_deploy_command,
    cleanup_job_paths,
    materialize_uploaded_ssh_key,
    render_manual_page,
    render_nav,
    render_config_page,
    render_page,
)
import kakeibo_ops.secure_config as secure_config


class DeployUiTest(unittest.TestCase):
    def test_build_deploy_command_supports_vm_use_cases(self) -> None:
        repo_root = Path("/repo")

        command = build_deploy_command(
            repo_root=repo_root,
            operation="update-vm",
            payload={
                "scope": "all",
                "remoteDir": "/opt/kakeibo",
                "envFileName": "prod.env",
                "secretsEnvName": ".env.prod",
                "remoteUser": "ubuntu",
                "remoteHost": "1.2.3.4",
                "sshKey": "~/.ssh/main.pem",
                "sudo": True,
                "dryRun": True,
            },
        )

        self.assertIn("update-vm", command)
        self.assertIn("--scope", command)
        self.assertIn("all", command)
        self.assertIn("--remote-dir", command)
        self.assertIn("/opt/kakeibo", command)
        self.assertIn("--remote-host", command)
        self.assertIn("1.2.3.4", command)
        self.assertIn("--sudo", command)
        self.assertIn("--dry-run", command)

    def test_build_deploy_command_rejects_removed_sync_src_use_case(self) -> None:
        with self.assertRaises(ValueError):
            build_deploy_command(
                repo_root=Path("/repo"),
                operation="sync-src",
                payload={"srcDir": "backend", "targetDir": "/tmp/backend"},
            )

    def test_build_deploy_command_supports_bootstrap(self) -> None:
        command = build_deploy_command(
            repo_root=Path("/repo"),
            operation="bootstrap-vm",
            payload={
                "remoteUser": "ubuntu",
                "remoteHost": "1.2.3.4",
                "dryRun": True,
            },
        )

        self.assertIn("bootstrap-vm", command)
        self.assertIn("--remote-host", command)
        self.assertIn("--dry-run", command)

    def test_render_page_includes_default_config(self) -> None:
        page = render_page(repo_root=Path("/repo"))

        self.assertIn("Deploy Console", page)
        self.assertIn('class="app-header"', page)
        self.assertIn('class="breadcrumb-bar"', page)
        self.assertIn('class="sidebar"', page)
        self.assertIn("Job History", page)
        self.assertIn("Dry run", page)
        self.assertIn("Update VM", page)
        self.assertIn("ALL", page)
        self.assertIn("OCR only", page)
        self.assertIn("https://cdn.jsdelivr.net/npm/bootstrap@5.3.8/dist/css/bootstrap.min.css", page)
        self.assertIn('link rel="stylesheet" href="/static/deploy-ui.css"', page)
        self.assertNotIn("<style>", page)
        self.assertNotIn("One-shot release", page)
        self.assertNotIn("Sync source", page)
        self.assertNotIn("Main sync assets", page)
        self.assertIn('id="scopeAll"', page)
        self.assertIn('id="scopeOcrOnly"', page)
        self.assertNotIn('id="operation-drop-zone"', page)
        self.assertNotIn('class="operation-item selected"', page)
        self.assertNotIn('draggable="true"', page)
        self.assertNotIn("<select", page)
        self.assertIn("Remote VM", page)
        self.assertIn("SSH user", page)
        self.assertIn("Deploy directory", page)
        self.assertIn("Review and run", page)
        self.assertIn("Preview commands", page)
        self.assertIn("Dry run - preview commands only, no changes", page)
        self.assertIn("This will restart services on the selected VM.", page)
        self.assertIn("Copy log", page)
        self.assertIn('aria-labelledby="operation-heading"', page)
        self.assertIn('aria-labelledby="remote-vm-heading"', page)
        self.assertLess(page.index('id="operation-heading"'), page.index('id="remote-vm-heading"'))
        self.assertIn("Host", page)
        self.assertIn('type="file"', page)
        self.assertIn("Attach file", page)
        self.assertIn('id="sshKeyFile"', page)
        self.assertNotIn('id="sshKey"', page)
        self.assertNotIn("key.pem or attach", page)
        self.assertNotIn('id="envFile"', page)
        self.assertNotIn('id="secretsEnvFile"', page)
        self.assertIn('id="updateEnvFromConfig"', page)
        self.assertIn("Update .env from Config page settings", page)
        self.assertNotIn('id="envFileName"', page)
        self.assertNotIn('id="secretsEnvName"', page)
        self.assertNotIn("Release env file", page)
        self.assertNotIn("Secrets env file", page)
        self.assertIn("Environment config", page)
        self.assertIn('class="attachment-label-row"', page)
        self.assertIn('class="required-marker"', page)
        self.assertIn('class="help-inline"', page)
        self.assertIn('class="field-hint"', page)
        self.assertIn('class="file-state"', page)
        self.assertNotIn("These values are reused across operations", page)
        self.assertIn('script src="/static/deploy-ui.js"', page)
        self.assertNotIn("const operationFields", page)
        self.assertIn('href="/home"', page)
        self.assertIn('href="/manual"', page)

    def test_materialize_uploaded_ssh_key_writes_temp_key_file(self) -> None:
        path = materialize_uploaded_ssh_key(
            {
                "sshKeyFileName": "../deploy.pem",
                "sshKeyFileContent": "-----BEGIN OPENSSH PRIVATE KEY-----\nkey\n-----END OPENSSH PRIVATE KEY-----",
            }
        )

        self.assertIsNotNone(path)
        assert path is not None
        self.assertTrue(path.exists())
        self.assertEqual(path.stat().st_mode & 0o777, 0o600)
        self.assertIn("deploy.pem", path.name)
        self.assertIn("OPENSSH PRIVATE KEY", path.read_text(encoding="utf-8"))
        cleanup_job_paths([path])
        self.assertFalse(path.exists())

    def test_build_attached_env_sync_commands_stages_env_files(self) -> None:
        commands, cleanup_paths = build_attached_env_sync_commands(
            repo_root=Path("/repo"),
            operation="update-vm",
            payload={
                "remoteDir": "/opt/kakeibo",
                "remoteUser": "ubuntu",
                "remoteHost": "1.2.3.4",
                "sshKey": "/tmp/key.pem",
                "envFileName": "prod.env",
                "envFileContent": "BACKEND_IMAGE=ghcr.io/acme/backend:sha",
                "secretsEnvName": ".env.prod",
                "secretsEnvContent": "JWT_SECRET=secret",
                "dryRun": True,
            },
        )

        self.assertEqual(len(commands), 3)
        self.assertEqual(commands[0][:3], [sys.executable, "-c", commands[0][2]])
        self.assertEqual(commands[1][0], "rsync")
        self.assertIn("--dry-run", commands[1])
        self.assertIn("ubuntu@1.2.3.4:/opt/kakeibo/prod.env", commands[1][-1])
        self.assertIn("ubuntu@1.2.3.4:/opt/kakeibo/.env.prod", commands[2][-1])
        self.assertEqual(len(cleanup_paths), 2)
        for path in cleanup_paths:
            self.assertTrue(path.exists())
        cleanup_job_paths(cleanup_paths)
        for path in cleanup_paths:
            self.assertFalse(path.exists())

    def test_build_attached_env_sync_commands_can_use_stored_env_settings(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            original_dir = secure_config.CONFIG_DIR
            original_db = secure_config.CONFIG_DB
            original_key = secure_config.CONFIG_KEY
            try:
                config_dir = Path(tmp) / "config"
                secure_config.CONFIG_DIR = config_dir
                secure_config.CONFIG_DB = config_dir / "config.sqlite3"
                secure_config.CONFIG_KEY = config_dir / "config.key"
                secure_config.save_env_settings(
                    {
                        "DB_URL": "jdbc:postgresql://db:5432/kakeibo",
                        "JWT_SECRET": "secret",
                    },
                    source=".env",
                )

                commands, cleanup_paths = build_attached_env_sync_commands(
                    repo_root=Path("/repo"),
                    operation="update-vm",
                    payload={
                        "remoteDir": "/opt/kakeibo",
                        "remoteUser": "ubuntu",
                        "remoteHost": "1.2.3.4",
                        "secretsEnvName": ".env.prod",
                        "updateEnvFromConfig": True,
                        "dryRun": True,
                    },
                )

                self.assertEqual(len(commands), 2)
                self.assertIn("ubuntu@1.2.3.4:/opt/kakeibo/.env.prod", commands[1][-1])
                self.assertEqual(len(cleanup_paths), 1)
                generated = cleanup_paths[0].read_text(encoding="utf-8")
                self.assertIn("DB_URL=jdbc:postgresql://db:5432/kakeibo", generated)
                self.assertIn("JWT_SECRET=secret", generated)
                cleanup_job_paths(cleanup_paths)
            finally:
                secure_config.CONFIG_DIR = original_dir
                secure_config.CONFIG_DB = original_db
                secure_config.CONFIG_KEY = original_key

    def test_render_manual_page_includes_operator_guidance(self) -> None:
        page = render_manual_page(repo_root=Path("/repo"))

        self.assertIn("Deploy Manual", page)
        self.assertIn('class="app-header"', page)
        self.assertIn('class="breadcrumb-bar"', page)
        self.assertIn('class="sidebar"', page)
        self.assertIn("Tổng hợp nghiệp vụ deploy tool", page)
        self.assertIn("Main VM", page)
        self.assertIn("OCR VM", page)
        self.assertIn("Checklist trước deploy thật", page)
        self.assertIn("CLI/TUI cơ bản vẫn giữ nguyên", page)
        self.assertIn("Remote VM", page)
        self.assertIn("https://cdn.jsdelivr.net/npm/bootstrap@5.3.8/dist/css/bootstrap.min.css", page)
        self.assertIn('link rel="stylesheet" href="/static/deploy-ui.css"', page)
        self.assertNotIn("<style>", page)
        self.assertIn('href="/home"', page)
        self.assertIn('href="/manual"', page)

    def test_render_config_page_includes_github_token_form(self) -> None:
        page = render_config_page(repo_root=Path("/repo"))

        self.assertIn("Deploy Config", page)
        self.assertIn("GitHub access token", page)
        self.assertIn('id="github-token-form"', page)
        self.assertIn('id="githubToken"', page)
        self.assertIn("VM .env settings", page)
        self.assertIn('id="env-settings-form"', page)
        self.assertIn('id="envSettingsFile"', page)
        self.assertIn('id="env-settings-filter"', page)
        self.assertIn('id="env-version-select"', page)
        self.assertIn('id="env-version-rollback"', page)
        self.assertIn('id="env-settings"', page)
        self.assertIn('id="env-setting-modal"', page)
        self.assertIn('id="env-setting-modal-value"', page)
        self.assertIn('id="env-setting-modal-save"', page)
        self.assertIn("Filter param", page)
        self.assertIn("Rollback version", page)
        self.assertIn("YYYY_MM_DD_HH_MM_SS", page)
        self.assertNotIn("<th>Source</th>", page)
        self.assertIn("docker-compose files are intentionally not remembered", page)
        self.assertIn('script src="/static/deploy-config-ui.js"', page)
        self.assertIn('href="/config"', page)

    def test_render_nav_marks_active_page(self) -> None:
        home_nav = render_nav(active="home")
        manual_nav = render_nav(active="manual")
        config_nav = render_nav(active="config")

        self.assertIn('href="/home" class="side-link active"', home_nav)
        self.assertIn('href="/manual" class="side-link active"', manual_nav)
        self.assertIn('href="/config" class="side-link active"', config_nav)
