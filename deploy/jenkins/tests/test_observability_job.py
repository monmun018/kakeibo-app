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
        self.assertIn("config_changed=false", text)
        self.assertIn('if [ "$config_changed" = true ]', text)

        stop_position = text.index("stop prometheus node-exporter")
        restore_position = text.index('rsync -a --delete "$backup_dir/" "$PROD_DIR/"')
        self.assertLess(stop_position, restore_position)

    def test_pipeline_enforces_metrics_boundaries(self):
        text = JENKINSFILE.read_text()

        self.assertIn("check-network-overlap.py 172.30.0.0/24", text)
        self.assertIn("/actuator/prometheus", text)
        self.assertIn("up -d --force-recreate prometheus node-exporter", text)
        self.assertIn("up -d --no-deps --force-recreate grafana", text)
        self.assertIn("127.0.0.1:9090", text)
        self.assertIn("172.30.0.1:9100", text)
        self.assertIn("KAKEIBO_APP_NETWORK", text)
        self.assertNotIn("KAKAKEIBO_APP_NETWORK", text)
        self.assertNotIn("up -d loki", text)
        self.assertNotIn("up -d alloy", text)

    def test_pipeline_rejects_appledouble_files_before_deploying(self):
        text = JENKINSFILE.read_text()

        self.assertIn("find \"$SOURCE_DIR\" -name '._*' -print -quit", text)
        self.assertIn("find \"$REMOTE_STAGE\" -name '._*' -print -quit", text)
        self.assertIn("AppleDouble metadata file detected", text)

    def test_pipeline_requires_stable_health_before_succeeding(self):
        text = JENKINSFILE.read_text()

        self.assertIn("required_consecutive_checks=5", text)
        self.assertIn("consecutive_checks=$((consecutive_checks + 1))", text)
        self.assertIn("consecutive_checks=0", text)
        self.assertIn(
            'test "$(docker inspect -f \'{{.State.Status}}\' observability-grafana)" = running',
            text,
        )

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
        parameter = root.find(
            "./properties/hudson.model.ParametersDefinitionProperty/"
            "parameterDefinitions/hudson.model.ChoiceParameterDefinition"
        )
        self.assertIsNotNone(parameter)
        self.assertEqual("ACTION", parameter.findtext("name"))
        choices = [
            item.text
            for item in parameter.findall("./choices/a/string")
        ]
        self.assertEqual(["status", "deploy", "restart"], choices)

    def test_stack_verification_propagates_each_failed_check(self):
        text = JENKINSFILE.read_text()
        function = text.split("verify_stack() {", 1)[1].split("\n          }", 1)[0]

        self.assertGreaterEqual(function.count("|| return 1"), 12)

    def test_startup_hook_is_marker_gated_and_self_clears_marker(self):
        text = TRIGGER.read_text()

        self.assertIn("kakeibo-observability-rollout.trigger", text)
        self.assertIn("kakeibo-prod-deploy", text)
        self.assertIn("kakeibo-prod-observability-deploy", text)
        self.assertIn("observability-status", text)
        self.assertIn("observability-restart", text)
        self.assertIn("new CauseAction(new Cause.UserIdCause())", text)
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
