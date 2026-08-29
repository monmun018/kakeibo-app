import json
import stat
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path


WORKTREE = Path(__file__).resolve().parents[2]
WRAPPER = WORKTREE / "tools" / "agy-worker"


class AgyWorkerContractTests(unittest.TestCase):
    def run_wrapper(self, *arguments, cwd=None):
        return subprocess.run(
            [str(WRAPPER), *arguments],
            cwd=cwd or WORKTREE,
            capture_output=True,
            text=True,
            check=False,
        )

    def write_provider(self, directory, exit_code=0):
        provider = Path(directory) / "provider.py"
        provider.write_text(
            "#!" + sys.executable + "\n"
            "import json\n"
            "import os\n"
            "import pathlib\n"
            "import sys\n"
            "request_path = pathlib.Path(sys.argv[1])\n"
            "request = json.loads(request_path.read_text())\n"
            "print(json.dumps({'request': request, 'input': os.environ['AGY_WORKER_INPUT'], "
            "'logs': os.environ.get('AGY_WORKER_LOGS_DIR')}))\n"
            f"sys.exit({exit_code})\n"
        )
        provider.chmod(provider.stat().st_mode | stat.S_IXUSR)
        return str(provider)

    def write_request(self, directory, **overrides):
        request = {
            "operation": "implement",
            "task": "Do the bounded work.",
            "workspace": str(WORKTREE),
            "acceptanceCriteria": ["focused test passes"],
            "timeoutMs": 900000,
            "metadata": {"change": "issue-106"},
        }
        request.update(overrides)
        path = Path(directory) / "request.json"
        path.write_text(json.dumps(request))
        return path

    def test_delegates_request_and_preserves_provider_environment(self):
        with tempfile.TemporaryDirectory() as temporary_directory:
            provider = self.write_provider(temporary_directory)
            request = self.write_request(temporary_directory)

            result = self.run_wrapper(
                "run",
                "--input",
                str(request),
                "--worker-command",
                provider,
            )

            self.assertEqual(result.returncode, 0, result.stderr)
            self.assertEqual(
                json.loads(result.stdout)["request"]["metadata"], {"change": "issue-106"}
            )
            self.assertEqual(json.loads(result.stdout)["input"], str(request.resolve()))
            self.assertIsNone(json.loads(result.stdout)["logs"])

    def test_rejects_missing_required_request_fields(self):
        with tempfile.TemporaryDirectory() as temporary_directory:
            provider = self.write_provider(temporary_directory)
            request = self.write_request(temporary_directory, operation=None)
            payload = json.loads(request.read_text())
            del payload["operation"]
            request.write_text(json.dumps(payload))

            result = self.run_wrapper(
                "run", "--input", str(request), "--worker-command", provider
            )

            self.assertNotEqual(result.returncode, 0)
            self.assertIn("operation", result.stderr)

    def test_rejects_relative_or_nonexistent_workspace(self):
        with tempfile.TemporaryDirectory() as temporary_directory:
            provider = self.write_provider(temporary_directory)
            for workspace in ("relative/workspace", str(Path(temporary_directory) / "missing")):
                request = self.write_request(temporary_directory, workspace=workspace)
                result = self.run_wrapper(
                    "run", "--input", str(request), "--worker-command", provider
                )
                self.assertNotEqual(result.returncode, 0)
                self.assertIn("workspace", result.stderr)

    def test_rejects_unsupported_operation(self):
        with tempfile.TemporaryDirectory() as temporary_directory:
            provider = self.write_provider(temporary_directory)
            request = self.write_request(temporary_directory, operation="deploy")

            result = self.run_wrapper(
                "run", "--input", str(request), "--worker-command", provider
            )

            self.assertNotEqual(result.returncode, 0)
            self.assertIn("operation", result.stderr)

    def test_rejects_missing_input_file_and_provider_command(self):
        missing_input = self.run_wrapper(
            "run",
            "--input",
            "/does/not/exist",
            "--worker-command",
            "python3",
        )
        self.assertNotEqual(missing_input.returncode, 0)
        self.assertIn("input", missing_input.stderr)

        with tempfile.TemporaryDirectory() as temporary_directory:
            request = self.write_request(temporary_directory)
            missing_provider = self.run_wrapper("run", "--input", str(request))
            self.assertNotEqual(missing_provider.returncode, 0)
            self.assertIn("worker-command", missing_provider.stderr)

    def test_propagates_provider_exit_code(self):
        with tempfile.TemporaryDirectory() as temporary_directory:
            provider = self.write_provider(temporary_directory, exit_code=17)
            request = self.write_request(temporary_directory)

            result = self.run_wrapper(
                "run", "--input", str(request), "--worker-command", provider
            )

            self.assertEqual(result.returncode, 17)

    def test_creates_optional_log_directory_and_passes_it_to_provider(self):
        with tempfile.TemporaryDirectory() as temporary_directory:
            provider = self.write_provider(temporary_directory)
            request = self.write_request(temporary_directory)
            logs_directory = Path(temporary_directory) / "nested" / "logs"

            result = self.run_wrapper(
                "run",
                "--input",
                str(request),
                "--worker-command",
                provider,
                "--logs-dir",
                str(logs_directory),
            )

            self.assertEqual(result.returncode, 0, result.stderr)
            self.assertTrue(logs_directory.is_dir())
            self.assertEqual(
                json.loads(result.stdout)["logs"], str(logs_directory.resolve())
            )


if __name__ == "__main__":
    unittest.main()
