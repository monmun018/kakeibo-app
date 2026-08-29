"""Tests for pull-request issue-link validation."""

import json
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path


SCRIPT = Path(__file__).parents[1] / "check_pr_issue_link.py"


class CheckPrIssueLinkTests(unittest.TestCase):
    """Verify accepted and rejected pull-request issue references."""

    def run_validator(self, *arguments):
        """Run the validator and return its completed process."""
        return subprocess.run(
            [sys.executable, str(SCRIPT), *arguments],
            capture_output=True,
            text=True,
            check=False,
        )

    def test_accepts_exact_closes_reference(self):
        result = self.run_validator("--body", "Please review. Closes #106")

        self.assertEqual(result.returncode, 0)

    def test_accepts_case_insensitive_closes_reference(self):
        result = self.run_validator("--body", "closes #106")

        self.assertEqual(result.returncode, 0)

    def test_rejects_missing_issue_number(self):
        result = self.run_validator("--body", "Closes #")

        self.assertNotEqual(result.returncode, 0)
        self.assertIn("Closes #<positive-number>", result.stderr)

    def test_rejects_zero_issue_number(self):
        result = self.run_validator("--body", "Closes #0")

        self.assertNotEqual(result.returncode, 0)

    def test_rejects_negative_issue_number(self):
        result = self.run_validator("--body", "Closes #-106")

        self.assertNotEqual(result.returncode, 0)

    def test_rejects_unrelated_issue_reference(self):
        result = self.run_validator("--body", "Refs #106")

        self.assertNotEqual(result.returncode, 0)

    def test_reads_pull_request_body_from_event_json(self):
        event = {"pull_request": {"body": "Closes #106"}}
        with tempfile.NamedTemporaryFile(mode="w", suffix=".json") as event_file:
            json.dump(event, event_file)
            event_file.flush()

            result = self.run_validator("--event", event_file.name)

        self.assertEqual(result.returncode, 0)

    def test_rejects_multiple_body_sources(self):
        result = self.run_validator("--body", "Closes #106", "--event", "event.json")

        self.assertNotEqual(result.returncode, 0)
        self.assertIn("not allowed", result.stderr)


if __name__ == "__main__":
    unittest.main()
