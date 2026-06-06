import unittest
from pathlib import Path
import sys

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "src"))

from kakeibo_ops.ops.bootstrap import build_bootstrap_vm_command


class BootstrapCommandTest(unittest.TestCase):
    def test_bootstrap_command_installs_required_packages(self) -> None:
        command = build_bootstrap_vm_command()
        self.assertIn("sudo apt-get install -y rsync ca-certificates curl", command)
        self.assertIn(
            "sudo apt-get install -y docker-ce docker-ce-cli containerd.io docker-compose-plugin",
            command,
        )
        self.assertNotIn("docker-buildx-plugin", command)
        self.assertIn("sudo systemctl enable --now docker", command)

    def test_bootstrap_command_rejects_unsupported_distributions(self) -> None:
        command = build_bootstrap_vm_command()
        self.assertIn('if [ "${ID:-}" != "ubuntu" ] && [ "${ID:-}" != "debian" ]; then', command)
        self.assertIn('echo "Unsupported Linux distribution: ${ID:-unknown}" >&2', command)
