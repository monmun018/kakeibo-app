import subprocess
import unittest
import xml.etree.ElementTree as ET
from pathlib import Path


ROOT = Path(__file__).resolve().parents[3]
JENKINSFILE = ROOT / "deploy/jenkins/kakeibo-prod-observability.Jenkinsfile"
RENDERER = ROOT / "deploy/jenkins/render_observability_job_config.py"
TRIGGER = ROOT / "deploy/jenkins/trigger_observability_rollout.groovy"
WORKFLOW = ROOT / ".github/workflows/docker-build-check.yml"


class ObservabilityJobContractTest(unittest.TestCase):
    def test_pipeline_exposes_safe_manual_actions(self):
        text = JENKINSFILE.read_text()

        self.assertIn("name: 'ACTION', choices: ['status', 'deploy', 'restart']", text)
        self.assertIn("disableConcurrentBuilds()", text)
        self.assertIn("kakeibo-prod-observability-deploy", text)

    def test_pipeline_preserves_secrets_and_volumes(self):
        text = JENKINSFILE.read_text()

        self.assertIn("--exclude=.env", text)
        self.assertIn("jenkins-observability-", text)
        self.assertNotIn("docker compose down", text)
        self.assertNotIn("docker volume rm", text)

    def test_pipeline_enforces_metrics_boundaries(self):
        text = JENKINSFILE.read_text()

        self.assertIn("check-network-overlap.py 172.30.0.0/24", text)
        self.assertIn("/actuator/prometheus", text)
        self.assertIn("up -d prometheus node-exporter", text)
        self.assertIn("up -d --no-deps grafana", text)
        self.assertIn("127.0.0.1:9090", text)
        self.assertIn("172.30.0.1:9100", text)
        self.assertIn("KAKEIBO_APP_NETWORK", text)
        self.assertNotIn("KAKAKEIBO_APP_NETWORK", text)
        self.assertNotIn("up -d loki", text)
        self.assertNotIn("up -d alloy", text)

    def test_renderer_embeds_pipeline_in_sandboxed_job_xml(self):
        result = subprocess.run(
            ["python3", str(RENDERER), str(JENKINSFILE)],
            text=True,
            capture_output=True,
            check=True,
        )

        root = ET.fromstring(result.stdout)
        self.assertEqual("flow-definition", root.tag)
        self.assertEqual("true", root.findtext("definition/sandbox"))
        self.assertEqual(JENKINSFILE.read_text(), root.findtext("definition/script"))

    def test_startup_hook_is_marker_gated_and_self_clears_marker(self):
        text = TRIGGER.read_text()

        self.assertIn("kakeibo-observability-rollout.trigger", text)
        self.assertIn("kakeibo-prod-deploy", text)
        self.assertIn("kakeibo-prod-observability-deploy", text)
        self.assertIn("observability-status", text)
        self.assertIn("observability-restart", text)
        self.assertIn("marker.delete()", text)

    def test_ci_runs_the_jenkins_contract_for_jenkins_changes(self):
        text = WORKFLOW.read_text()

        self.assertGreaterEqual(text.count('"deploy/jenkins/**"'), 2)
        self.assertIn(
            "python3 -m unittest deploy/jenkins/tests/test_observability_job.py",
            text,
        )


if __name__ == "__main__":
    unittest.main()
