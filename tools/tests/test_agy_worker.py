import os
import json
import signal
import stat
import subprocess
import sys
import tempfile
import time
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

    def write_provider(self, directory, exit_code=0, output=None):
        provider = Path(directory) / "provider.py"
        output_line = f"print({output!r})\n" if output is not None else ""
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
            + output_line
            + f"sys.exit({exit_code})\n"
        )
        provider.chmod(provider.stat().st_mode | stat.S_IXUSR)
        return str(provider)

    def write_hanging_provider(self, directory):
        provider = Path(directory) / "hanging_provider.py"
        provider.write_text(
            "#!" + sys.executable + "\n"
            "import time\n"
            "time.sleep(10)\n"
        )
        provider.chmod(provider.stat().st_mode | stat.S_IXUSR)
        return str(provider)

    def write_stubborn_provider(self, directory, close_child_output=False):
        directory_path = Path(directory)
        child_script = directory_path / "stubborn_child.py"
        child_pid_path = directory_path / "child.pid"
        provider_pid_path = directory_path / "provider.pid"
        signal_path = directory_path / "provider.signal"
        child_script.write_text(
            "#!" + sys.executable + "\n"
            "import os\n"
            "from pathlib import Path\n"
            "import signal\n"
            "import time\n"
            f"Path({str(child_pid_path)!r}).write_text(str(os.getpid()))\n"
            "signal.signal(signal.SIGTERM, signal.SIG_IGN)\n"
            "signal.signal(signal.SIGINT, signal.SIG_IGN)\n"
            "while True:\n"
            "    time.sleep(1)\n"
        )
        child_script.chmod(child_script.stat().st_mode | stat.S_IXUSR)

        provider = directory_path / "stubborn_provider.py"
        child_process_options = (
            ", stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL"
            if close_child_output
            else ""
        )
        provider.write_text(
            "#!" + sys.executable + "\n"
            "import os\n"
            "from pathlib import Path\n"
            "import signal\n"
            "import subprocess\n"
            "import sys\n"
            "import time\n"
            f"child = subprocess.Popen([{sys.executable!r}, {str(child_script)!r}]{child_process_options})\n"
            f"Path({str(provider_pid_path)!r}).write_text(str(os.getpid()))\n"
            "def handle_signal(signal_number, _frame):\n"
            f"    Path({str(signal_path)!r}).write_text(str(signal_number))\n"
            "    sys.exit(0)\n"
            "signal.signal(signal.SIGTERM, handle_signal)\n"
            "signal.signal(signal.SIGINT, handle_signal)\n"
            "while True:\n"
            "    time.sleep(1)\n"
        )
        provider.chmod(provider.stat().st_mode | stat.S_IXUSR)
        return str(provider), str(child_script), child_pid_path, provider_pid_path, signal_path

    def write_startup_cancellation_provider(self, directory):
        provider = Path(directory) / "startup_cancellation_provider.sh"
        provider_pid_path = Path(directory) / "startup_provider.pid"
        provider.write_text(
            "#!/bin/sh\n"
            f"printf '%s' \"$$\" > {str(provider_pid_path)!r}\n"
            "kill -STOP \"$PPID\"\n"
            "while :; do sleep 1; done\n"
        )
        provider.chmod(provider.stat().st_mode | stat.S_IXUSR)
        return str(provider), provider_pid_path

    def read_pid(self, pid_path, timeout=2):
        deadline = time.monotonic() + timeout
        while time.monotonic() < deadline:
            if pid_path.exists():
                return int(pid_path.read_text())
            time.sleep(0.01)
        self.fail(f"provider did not write its PID file: {pid_path}")

    def kill_pid_group(self, pid):
        try:
            process_group_id = os.getpgid(pid)
        except ProcessLookupError:
            return
        try:
            os.killpg(process_group_id, signal.SIGKILL)
        except ProcessLookupError:
            return

    def wait_for_process_termination(self, pid, timeout=2):
        deadline = time.monotonic() + timeout
        while time.monotonic() < deadline:
            proc_stat_path = Path(f"/proc/{pid}/stat")
            try:
                proc_stat = proc_stat_path.read_text()
            except FileNotFoundError:
                return

            # The first field after the closing command name is the process state.
            proc_stat_suffix = proc_stat.rsplit(")", 1)[1].strip()
            process_state = proc_stat_suffix.split(maxsplit=1)[0]
            if process_state == "Z":
                return
            time.sleep(0.01)

        self.fail(f"process {pid} did not terminate within {timeout} seconds")

    def wait_for_process_state(self, pid, expected_states, timeout=2):
        deadline = time.monotonic() + timeout
        while time.monotonic() < deadline:
            proc_stat_path = Path(f"/proc/{pid}/stat")
            try:
                proc_stat = proc_stat_path.read_text()
            except FileNotFoundError:
                return

            # The first field after the closing command name is the process state.
            proc_stat_suffix = proc_stat.rsplit(")", 1)[1].strip()
            process_state = proc_stat_suffix.split(maxsplit=1)[0]
            if process_state in expected_states:
                return
            time.sleep(0.01)

        self.fail(
            f"process {pid} did not reach one of {expected_states} "
            f"within {timeout} seconds"
        )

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
            logs_directory = Path(temporary_directory) / "logs"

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
            self.assertEqual(
                json.loads(result.stdout)["request"]["metadata"], {"change": "issue-106"}
            )
            self.assertEqual(json.loads(result.stdout)["input"], str(request.resolve()))
            self.assertEqual(json.loads(result.stdout)["logs"], str(logs_directory.resolve()))

    def test_rejects_missing_required_request_fields(self):
        with tempfile.TemporaryDirectory() as temporary_directory:
            provider = self.write_provider(temporary_directory)
            request = self.write_request(temporary_directory, operation=None)
            payload = json.loads(request.read_text())
            del payload["operation"]
            request.write_text(json.dumps(payload))

            result = self.run_wrapper(
                "run",
                "--input",
                str(request),
                "--worker-command",
                provider,
                "--logs-dir",
                str(Path(temporary_directory) / "logs"),
            )

            self.assertNotEqual(result.returncode, 0)
            self.assertIn("operation", result.stderr)

    def test_rejects_missing_or_empty_task(self):
        for task in (None, ""):
            with self.subTest(task=task), tempfile.TemporaryDirectory() as temporary_directory:
                provider = self.write_provider(temporary_directory)
                request = self.write_request(temporary_directory, task=task)
                logs_directory = Path(temporary_directory) / "logs"

                result = self.run_wrapper(
                    "run",
                    "--input",
                    str(request),
                    "--worker-command",
                    provider,
                    "--logs-dir",
                    str(logs_directory),
                )

                self.assertNotEqual(result.returncode, 0)
                self.assertIn("task", result.stderr)

    def test_rejects_relative_or_nonexistent_workspace(self):
        with tempfile.TemporaryDirectory() as temporary_directory:
            provider = self.write_provider(temporary_directory)
            for workspace in ("relative/workspace", str(Path(temporary_directory) / "missing")):
                request = self.write_request(temporary_directory, workspace=workspace)
                result = self.run_wrapper(
                    "run",
                    "--input",
                    str(request),
                    "--worker-command",
                    provider,
                    "--logs-dir",
                    str(Path(temporary_directory) / "logs"),
                )
                self.assertNotEqual(result.returncode, 0)
                self.assertIn("workspace", result.stderr)

    def test_rejects_unsupported_operation(self):
        with tempfile.TemporaryDirectory() as temporary_directory:
            provider = self.write_provider(temporary_directory)
            request = self.write_request(temporary_directory, operation="deploy")

            result = self.run_wrapper(
                "run",
                "--input",
                str(request),
                "--worker-command",
                provider,
                "--logs-dir",
                str(Path(temporary_directory) / "logs"),
            )

            self.assertNotEqual(result.returncode, 0)
            self.assertIn("operation", result.stderr)

    def test_rejects_missing_input_file_and_provider_command(self):
        with tempfile.TemporaryDirectory() as temporary_directory:
            missing_input = self.run_wrapper(
                "run",
                "--input",
                "/does/not/exist",
                "--worker-command",
                sys.executable,
                "--logs-dir",
                str(Path(temporary_directory) / "logs"),
            )
        self.assertNotEqual(missing_input.returncode, 0)
        self.assertIn("input", missing_input.stderr)

        with tempfile.TemporaryDirectory() as temporary_directory:
            request = self.write_request(temporary_directory)
            missing_provider = self.run_wrapper("run", "--input", str(request))
            self.assertNotEqual(missing_provider.returncode, 0)
            self.assertIn("worker-command", missing_provider.stderr)

    def test_rejects_missing_logs_directory(self):
        with tempfile.TemporaryDirectory() as temporary_directory:
            provider = self.write_provider(temporary_directory)
            request = self.write_request(temporary_directory)

            result = self.run_wrapper(
                "run", "--input", str(request), "--worker-command", provider
            )

            self.assertNotEqual(result.returncode, 0)
            self.assertIn("logs-dir", result.stderr)

    def test_rejects_relative_provider_command(self):
        with tempfile.TemporaryDirectory() as temporary_directory:
            provider = self.write_provider(temporary_directory)
            request = self.write_request(temporary_directory)
            logs_directory = Path(temporary_directory) / "logs"
            relative_provider = os.path.relpath(provider, WORKTREE)

            result = self.run_wrapper(
                "run",
                "--input",
                str(request),
                "--worker-command",
                relative_provider,
                "--logs-dir",
                str(logs_directory),
            )

            self.assertNotEqual(result.returncode, 0)
            self.assertIn("absolute executable", result.stderr)

    def test_propagates_provider_exit_code(self):
        with tempfile.TemporaryDirectory() as temporary_directory:
            provider = self.write_provider(temporary_directory, exit_code=17)
            request = self.write_request(temporary_directory)
            logs_directory = Path(temporary_directory) / "logs"

            result = self.run_wrapper(
                "run",
                "--input",
                str(request),
                "--worker-command",
                provider,
                "--logs-dir",
                str(logs_directory),
            )

            self.assertEqual(result.returncode, 17)

    def test_terminates_hanging_provider_when_timeout_is_reached(self):
        with tempfile.TemporaryDirectory() as temporary_directory:
            provider = self.write_hanging_provider(temporary_directory)
            request = self.write_request(temporary_directory, timeoutMs=100)
            logs_directory = Path(temporary_directory) / "logs"
            started_at = time.monotonic()

            result = self.run_wrapper(
                "run",
                "--input",
                str(request),
                "--worker-command",
                provider,
                "--logs-dir",
                str(logs_directory),
            )

            elapsed_seconds = time.monotonic() - started_at
            self.assertEqual(result.returncode, 124, result.stderr)
            self.assertIn("timed out", result.stderr)
            self.assertLess(elapsed_seconds, 3)

    def test_kills_stubborn_provider_group_on_timeout(self):
        with tempfile.TemporaryDirectory() as temporary_directory:
            provider, child_script, child_pid_path, _provider_pid_path, _signal_path = self.write_stubborn_provider(
                temporary_directory
            )
            request = self.write_request(temporary_directory, timeoutMs=100)
            logs_directory = Path(temporary_directory) / "logs"
            command = [
                str(WRAPPER),
                "run",
                "--input",
                str(request),
                "--worker-command",
                provider,
                "--logs-dir",
                str(logs_directory),
            ]
            process = subprocess.Popen(
                command,
                cwd=WORKTREE,
                stdout=subprocess.PIPE,
                stderr=subprocess.PIPE,
                text=True,
                start_new_session=True,
            )

            try:
                stdout, stderr = process.communicate(timeout=4)
            except subprocess.TimeoutExpired:
                os.killpg(os.getpgid(process.pid), signal.SIGKILL)
                process.communicate()
                self.kill_pid_group(self.read_pid(child_pid_path))
                self.fail(
                    "wrapper hung after the provider leader exited and its child "
                    f"kept the captured pipes open (child script: {child_script})"
                )

            self.assertEqual(process.returncode, 124, stderr)
            self.assertIn("timed out", stderr)
            self.assertEqual(stdout, "")

    def test_kills_surviving_provider_group_after_pipes_close_on_timeout(self):
        with tempfile.TemporaryDirectory() as temporary_directory:
            provider, _child_script, child_pid_path, _provider_pid_path, _signal_path = self.write_stubborn_provider(
                temporary_directory, close_child_output=True
            )
            request = self.write_request(temporary_directory, timeoutMs=2000)
            logs_directory = Path(temporary_directory) / "logs"
            command = [
                str(WRAPPER),
                "run",
                "--input",
                str(request),
                "--worker-command",
                provider,
                "--logs-dir",
                str(logs_directory),
            ]
            process = subprocess.Popen(
                command,
                cwd=WORKTREE,
                stdout=subprocess.PIPE,
                stderr=subprocess.PIPE,
                text=True,
                start_new_session=True,
            )
            child_pid = None
            try:
                child_pid = self.read_pid(child_pid_path, timeout=3)
                _stdout, stderr = process.communicate(timeout=5)
                self.assertEqual(process.returncode, 124, stderr)
                self.wait_for_process_termination(child_pid)
            finally:
                if process.poll() is None:
                    os.killpg(os.getpgid(process.pid), signal.SIGKILL)
                    process.wait()
                if child_pid is None and child_pid_path.exists():
                    child_pid = int(child_pid_path.read_text())
                if child_pid is not None:
                    self.kill_pid_group(child_pid)

    def test_cleans_provider_when_cancelled_during_startup(self):
        with tempfile.TemporaryDirectory() as temporary_directory:
            provider, provider_pid_path = self.write_startup_cancellation_provider(
                temporary_directory
            )
            request = self.write_request(temporary_directory)
            logs_directory = Path(temporary_directory) / "logs"
            command = [
                str(WRAPPER),
                "run",
                "--input",
                str(request),
                "--worker-command",
                provider,
                "--logs-dir",
                str(logs_directory),
            ]
            process = subprocess.Popen(
                command,
                cwd=WORKTREE,
                stdout=subprocess.DEVNULL,
                stderr=subprocess.DEVNULL,
                start_new_session=True,
            )
            provider_pid = None

            try:
                provider_pid = self.read_pid(provider_pid_path, timeout=3)
                self.wait_for_process_state(process.pid, {"T", "t"})
                process.send_signal(signal.SIGTERM)
                process.send_signal(signal.SIGCONT)
                process.wait(timeout=4)
                self.assertEqual(process.returncode, 143)
                self.wait_for_process_termination(provider_pid)
            finally:
                if process.poll() is None:
                    os.killpg(os.getpgid(process.pid), signal.SIGKILL)
                    process.wait()
                if provider_pid is None and provider_pid_path.exists():
                    provider_pid = int(provider_pid_path.read_text())
                if provider_pid is not None:
                    self.kill_pid_group(provider_pid)

    def test_forwards_cancellation_to_provider_group(self):
        for cancellation_signal in (signal.SIGTERM, signal.SIGINT):
            with self.subTest(cancellation_signal=cancellation_signal), tempfile.TemporaryDirectory() as temporary_directory:
                provider, _child_script, child_pid_path, _provider_pid_path, signal_path = self.write_stubborn_provider(
                    temporary_directory
                )
                request = self.write_request(temporary_directory)
                logs_directory = Path(temporary_directory) / "logs"
                command = [
                    str(WRAPPER),
                    "run",
                    "--input",
                    str(request),
                    "--worker-command",
                    provider,
                    "--logs-dir",
                    str(logs_directory),
                ]
                process = subprocess.Popen(
                    command,
                    cwd=WORKTREE,
                    stdout=subprocess.DEVNULL,
                    stderr=subprocess.DEVNULL,
                    start_new_session=True,
                )

                try:
                    time.sleep(0.2)
                    child_pid = self.read_pid(child_pid_path)
                    process.send_signal(cancellation_signal)
                    process.wait(timeout=4)
                finally:
                    if process.poll() is None:
                        os.killpg(os.getpgid(process.pid), signal.SIGKILL)
                        process.wait()
                    if child_pid_path.exists():
                        self.kill_pid_group(self.read_pid(child_pid_path))

                self.assertIsNotNone(process.returncode)
                expected_return_code = 128 + cancellation_signal
                self.assertEqual(process.returncode, expected_return_code)
                self.assertEqual(int(signal_path.read_text()), cancellation_signal)
                self.wait_for_process_termination(child_pid)

    def test_ignores_repeated_cancellation_signals_during_cleanup(self):
        with tempfile.TemporaryDirectory() as temporary_directory:
            (
                provider,
                _child_script,
                child_pid_path,
                _provider_pid_path,
                _signal_path,
            ) = self.write_stubborn_provider(temporary_directory)
            request = self.write_request(temporary_directory)
            logs_directory = Path(temporary_directory) / "logs"
            command = [
                str(WRAPPER),
                "run",
                "--input",
                str(request),
                "--worker-command",
                provider,
                "--logs-dir",
                str(logs_directory),
            ]
            process = subprocess.Popen(
                command,
                cwd=WORKTREE,
                stdout=subprocess.DEVNULL,
                stderr=subprocess.PIPE,
                text=True,
                start_new_session=True,
            )
            child_pid = None

            try:
                time.sleep(0.2)
                child_pid = self.read_pid(child_pid_path)
                process.send_signal(signal.SIGTERM)
                process.send_signal(signal.SIGINT)
                _stdout, stderr = process.communicate(timeout=4)
            finally:
                if process.poll() is None:
                    os.killpg(os.getpgid(process.pid), signal.SIGKILL)
                    process.communicate()
                if child_pid is None and child_pid_path.exists():
                    child_pid = int(child_pid_path.read_text())
                if child_pid is not None:
                    self.kill_pid_group(child_pid)

            self.assertIn(
                process.returncode,
                {128 + signal.SIGTERM, 128 + signal.SIGINT},
                stderr,
            )
            self.assertNotIn("Traceback", stderr)
            self.wait_for_process_termination(child_pid)

    def test_creates_required_log_directory_and_passes_it_to_provider(self):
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

    def test_rejects_secret_like_keys_recursively(self):
        with tempfile.TemporaryDirectory() as temporary_directory:
            provider = self.write_provider(temporary_directory)
            request = self.write_request(
                temporary_directory,
                metadata={"nested": [{"credentials": {"value": "must reject"}}]},
            )
            logs_directory = Path(temporary_directory) / "logs"

            result = self.run_wrapper(
                "run",
                "--input",
                str(request),
                "--worker-command",
                provider,
                "--logs-dir",
                str(logs_directory),
            )

            self.assertNotEqual(result.returncode, 0)
            self.assertIn("secret-like", result.stderr)

    def test_rejects_common_credential_formats_recursively(self):
        credential_values = [
            "-----BEGIN RSA PRIVATE KEY-----\\nprivate\\n-----END RSA PRIVATE KEY-----",
            "ghp_123456789012345678901234567890123456",
            "AKIAIOSFODNN7EXAMPLE",
            "Bearer eyJhbGciOiJIUzI1NiJ9.payload.signature",
        ]
        for credential_value in credential_values:
            with self.subTest(credential_value=credential_value), tempfile.TemporaryDirectory() as temporary_directory:
                provider = self.write_provider(temporary_directory)
                request = self.write_request(
                    temporary_directory, metadata={"nested": [{"value": credential_value}]}
                )
                logs_directory = Path(temporary_directory) / "logs"

                result = self.run_wrapper(
                    "run",
                    "--input",
                    str(request),
                    "--worker-command",
                    provider,
                    "--logs-dir",
                    str(logs_directory),
                )

                self.assertNotEqual(result.returncode, 0)
                self.assertIn("credential", result.stderr)

    def test_redacts_common_credentials_from_provider_output_and_logs(self):
        raw_values = [
            "-----BEGIN PRIVATE KEY-----\\nprivate\\n-----END PRIVATE KEY-----",
            "Bearer super-secret-token",
            "ghs_123456789012345678901234567890123456",
            "ASIAIOSFODNN7EXAMPLE",
            'password="plain-secret"',
        ]
        output = "\\n".join(raw_values)
        with tempfile.TemporaryDirectory() as temporary_directory:
            provider = self.write_provider(temporary_directory, output=output)
            request = self.write_request(temporary_directory)
            logs_directory = Path(temporary_directory) / "logs"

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
            stdout_log = (logs_directory / "provider.stdout.log").read_text()
            for raw_value in raw_values:
                self.assertNotIn(raw_value, result.stdout)
                self.assertNotIn(raw_value, stdout_log)
            self.assertIn("[REDACTED]", result.stdout)
            self.assertIn("[REDACTED]", stdout_log)


if __name__ == "__main__":
    unittest.main()
