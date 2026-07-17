import subprocess
import unittest
from pathlib import Path


SCRIPT = Path(__file__).parents[1] / "check-network-overlap.py"


class CheckNetworkOverlapTest(unittest.TestCase):
    def run_check(self, networks: str) -> subprocess.CompletedProcess[str]:
        return subprocess.run(
            [
                "python3",
                str(SCRIPT),
                "172.30.0.0/24",
                "--ignore-name",
                "kakeibo-observability_metrics_host",
            ],
            input=networks,
            text=True,
            capture_output=True,
            check=False,
        )

    def test_accepts_non_overlapping_networks(self):
        result = self.run_check("bridge 172.17.0.0/16\nkakeibo_default 172.20.0.0/16\n")

        self.assertEqual(0, result.returncode, result.stderr)

    def test_rejects_exact_subnet(self):
        result = self.run_check("existing 172.30.0.0/24\n")

        self.assertNotEqual(0, result.returncode)
        self.assertIn("existing 172.30.0.0/24", result.stderr)

    def test_rejects_broader_overlap(self):
        result = self.run_check("existing 172.30.0.0/16\n")

        self.assertNotEqual(0, result.returncode)

    def test_rejects_narrower_overlap(self):
        result = self.run_check("existing 172.30.0.128/25\n")

        self.assertNotEqual(0, result.returncode)

    def test_ignores_own_existing_network_for_repeat_deploys(self):
        result = self.run_check("kakeibo-observability_metrics_host 172.30.0.0/24\n")

        self.assertEqual(0, result.returncode, result.stderr)


if __name__ == "__main__":
    unittest.main()
