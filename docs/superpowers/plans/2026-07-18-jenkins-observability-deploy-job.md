# Jenkins Observability Deploy Job Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Install and run a separate manual Jenkins job that safely deploys, restarts, and inspects the Kakeibo production Prometheus/node_exporter/Grafana stack.

**Architecture:** The repository owns a reviewed Jenkinsfile, a deterministic XML renderer, a one-time startup scheduler, and contract tests. Jenkins stores a revision-marked non-secret copy of `deploy/observability`; the job stages that bundle on production, preserves `.env` and named volumes, backs up live configuration, synchronizes with `rsync`, deploys only metrics services plus Grafana, and verifies private exposure and both Prometheus targets.

**Tech Stack:** Jenkins Declarative Pipeline/Groovy, Python 3 standard library, Docker Compose, SSH/SCP, rsync, Prometheus 3.12.0, node_exporter 1.11.1.

## Global Constraints

- Job name is exactly `kakeibo-prod-observability-deploy`.
- Supported actions are exactly `status`, `deploy`, and `restart`; default is `status`.
- The source bundle revision for the initial rollout is exactly `d35a6d2ba6f3bb5bdb5d93aaa6c86d26d80302ca`.
- Never copy a production `.env` into Jenkins or include `.env` in the source bundle.
- Preserve `/opt/kakeibo/observability/.env` and every Docker named volume.
- Never run `docker compose down`, `docker compose down --volumes`, or delete a Docker volume.
- `deploy` must back up live configuration before synchronizing it.
- Recreate only Prometheus, node_exporter, and Grafana; do not recreate Loki or Alloy.
- Prometheus remains at `127.0.0.1:9090`; node_exporter remains at `172.30.0.1:9100`; neither may listen publicly.
- Do not print Jenkins credentials, SSH key contents, production `.env`, or secret values.
- Existing `kakeibo-prod-deploy` remains separate and unchanged.

---

### Task 1: Repository-owned Jenkins job and safety contracts

**Files:**
- Create: `deploy/jenkins/kakeibo-prod-observability.Jenkinsfile`
- Create: `deploy/jenkins/render_observability_job_config.py`
- Create: `deploy/jenkins/trigger_observability_rollout.groovy`
- Create: `deploy/jenkins/tests/test_observability_job.py`
- Modify: `deploy/observability/README.md`

**Interfaces:**
- Consumes: the checked-in `deploy/observability` directory and exact revision `d35a6d2ba6f3bb5bdb5d93aaa6c86d26d80302ca`.
- Produces: a Jenkinsfile, XML on stdout from `render_observability_job_config.py`, and a startup hook controlled by `/var/jenkins_home/kakeibo-observability-rollout.trigger`.

- [ ] **Step 1: Write failing contract tests**

Create `deploy/jenkins/tests/test_observability_job.py` with tests that read the three production files and assert:

```python
import subprocess
import unittest
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parents[3]
JENKINSFILE = ROOT / "deploy/jenkins/kakeibo-prod-observability.Jenkinsfile"
RENDERER = ROOT / "deploy/jenkins/render_observability_job_config.py"
TRIGGER = ROOT / "deploy/jenkins/trigger_observability_rollout.groovy"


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


if __name__ == "__main__":
    unittest.main()
```

- [ ] **Step 2: Run the contract tests and confirm RED**

Run:

```bash
python3 -m unittest deploy/jenkins/tests/test_observability_job.py
```

Expected: tests fail because the Jenkinsfile, renderer, and trigger do not exist.

- [ ] **Step 3: Implement the XML renderer**

Create `deploy/jenkins/render_observability_job_config.py` using only the Python standard library. It accepts one Jenkinsfile path, reads it as UTF-8, creates a `flow-definition` XML document with description, `disableConcurrentBuilds` job property, CPS inline definition, `sandbox=true`, no triggers, and `disabled=false`, then writes an XML declaration and document to stdout. XML escaping must be handled by `xml.etree.ElementTree`, never manual string replacement.

The command interface is:

```bash
python3 deploy/jenkins/render_observability_job_config.py \
  deploy/jenkins/kakeibo-prod-observability.Jenkinsfile \
  > /tmp/kakeibo-prod-observability-config.xml
```

- [ ] **Step 4: Implement the marker-gated startup scheduler**

Create `deploy/jenkins/trigger_observability_rollout.groovy`. It reads
`/var/jenkins_home/kakeibo-observability-rollout.trigger`; without that file it
returns without mutation. Marker value `app` schedules `kakeibo-prod-deploy`
with `IMAGE_TAG=latest` and `DRY_RUN=false`. Marker value `observability`
schedules `kakeibo-prod-observability-deploy` with `ACTION=deploy`. Marker
values `observability-status` and `observability-restart` schedule the same job
with the matching action. Any other value throws before deleting the marker.
After a successful schedule request, delete the marker and fail if deletion
returns false.

Use Jenkins APIs `Jenkins.get()`, `ParametersAction`, `StringParameterValue`,
`BooleanParameterValue`, and `Cause.UserIdCause`.

- [ ] **Step 5: Implement the Jenkins pipeline**

Create `deploy/jenkins/kakeibo-prod-observability.Jenkinsfile` with:

```groovy
pipeline {
  agent any
  options {
    timestamps()
    buildDiscarder(logRotator(numToKeepStr: '20'))
    disableConcurrentBuilds()
  }
  parameters {
    choice(name: 'ACTION', choices: ['status', 'deploy', 'restart'], description: 'Production observability action')
  }
  environment {
    JOB_NAME_EXPECTED = 'kakeibo-prod-observability-deploy'
    PROD_HOST = '138.2.70.245'
    PROD_USER = 'opc'
    PROD_SSH_KEY = '/var/jenkins_home/.ssh/kakeibo'
    PROD_DIR = '/opt/kakeibo/observability'
    SOURCE_DIR = '/var/jenkins_home/kakeibo-observability-source'
    SOURCE_REVISION = 'd35a6d2ba6f3bb5bdb5d93aaa6c86d26d80302ca'
  }
```

The `Validate` stage checks the job name, action allow-list, SSH key, source
directory, and exact `REVISION` file. `status` runs only remote read-only checks.
`deploy` waits for backend metrics HTTP 200, creates a unique remote stage,
copies the source with SCP, validates subnet/listeners from the staged script,
creates a `0750` backup, and synchronizes with:

```bash
rsync -a --delete --exclude=.env "$stage/" "$PROD_DIR/"
```

Append missing non-secret `.env` defaults without echoing current values:

```bash
ensure_default() {
  key="$1"
  value="$2"
  grep -q "^${key}=" .env || printf '%s=%s\n' "$key" "$value" >> .env
}
ensure_default PROMETHEUS_BIND_ADDRESS 127.0.0.1
ensure_default PROMETHEUS_PORT 9090
ensure_default KAKEIBO_APP_NETWORK kakeibo_default
ensure_default PROMETHEUS_IMAGE prom/prometheus:v3.12.0
ensure_default NODE_EXPORTER_IMAGE quay.io/prometheus/node-exporter:v1.11.1
```

Use the exact key `KAKEIBO_APP_NETWORK` shown above.

Before mutation run Compose render and pinned promtool. Deploy only:

```bash
docker compose --env-file .env up -d prometheus node-exporter
docker compose --env-file .env up -d --no-deps grafana
```

Verification requires Prometheus ready, two healthy active targets, Loki ready,
Grafana database `ok`, application HTTPS success, expected private listeners,
and no wildcard listener on 9090/9100. On post-mutation failure, restore the
backup with rsync, stop/remove only Prometheus and node_exporter when absent
from the previous Compose config, recreate Grafana from restored config, and
exit nonzero. Always remove the unique remote staging directory.

- [ ] **Step 6: Document the Jenkins control job**

Update `deploy/observability/README.md` with the job name, action meanings,
default `status`, source bundle path, revision marker, backup path pattern, and
the rule that `.env`/volumes remain production-only.

- [ ] **Step 7: Run tests and static validation**

Run:

```bash
python3 -m unittest deploy/jenkins/tests/test_observability_job.py
python3 deploy/jenkins/render_observability_job_config.py \
  deploy/jenkins/kakeibo-prod-observability.Jenkinsfile \
  > /tmp/kakeibo-prod-observability-config.xml
python3 -c 'import xml.etree.ElementTree as ET; ET.parse("/tmp/kakeibo-prod-observability-config.xml")'
git diff --check
```

Expected: all tests pass, XML parses, and diff check is empty.

- [ ] **Step 8: Commit Task 1**

```bash
git add deploy/jenkins deploy/observability/README.md
git commit -m "feat(infra): add Jenkins observability deploy job"
```

### Task 2: Install the Jenkins job and run the application deployment

**Files:**
- Runtime install only; no repository changes.

**Interfaces:**
- Consumes: Task 1 files and the persistent Jenkins home volume.
- Produces: live job `kakeibo-prod-observability-deploy`, source bundle revision `d35a6d2`, and a successful new `kakeibo-prod-deploy` build.

- [ ] **Step 1: Verify and package committed source**

Confirm the branch is clean except `.superpowers/brainstorm/`, render XML to a
temporary file, copy `deploy/observability` into a temporary package directory,
remove `.env` if present, write the exact `REVISION`, and assert no `.env` file
exists in the package.

- [ ] **Step 2: Back up Jenkins state before installation**

Inside persistent Jenkins home, create a UTC-stamped `0750` backup directory
and copy the existing `kakeibo-prod-deploy/config.xml`, any previous
observability job config, source bundle, and startup hook into it. Print only
the backup path.

- [ ] **Step 3: Install job, source bundle, and startup hook**

Copy the rendered XML, non-secret bundle, and Groovy hook into the Jenkins
container. Install them under:

```text
/var/jenkins_home/jobs/kakeibo-prod-observability-deploy/config.xml
/var/jenkins_home/kakeibo-observability-source
/var/jenkins_home/init.groovy.d/trigger_observability_rollout.groovy
```

Set ownership to the Jenkins runtime UID/GID and verify only file paths,
ownership, modes, and checksums; do not print file contents.

- [ ] **Step 4: Schedule and run app deployment through Jenkins**

Write marker value `app`, restart only the Jenkins container, wait for Jenkins
HTTP readiness, identify the new `kakeibo-prod-deploy` build number, and poll
its `build.xml` for a terminal result. Do not print its console log. Require
`<result>SUCCESS</result>`.

- [ ] **Step 5: Verify the deployed backend revision and metrics endpoint**

On production, inspect the running backend image label and require revision
`d35a6d2ba6f3bb5bdb5d93aaa6c86d26d80302ca`. From `kakeibo-nginx`, require
HTTP 200 from `http://backend:8080/actuator/prometheus`. Verify application
HTTPS remains successful.

### Task 3: Run observability deployment through Jenkins and verify production

**Files:**
- Runtime deployment only; no repository changes.

**Interfaces:**
- Consumes: successful Task 2 app build and installed observability job.
- Produces: successful observability Jenkins build and healthy production metrics/log stack.

- [ ] **Step 1: Schedule the observability deploy**

Write marker value `observability`, restart only Jenkins, wait for readiness,
identify the new observability build number, and poll `build.xml` until terminal.
Require `<result>SUCCESS</result>` without printing the console log.

- [ ] **Step 2: Verify containers and retained services**

Require running containers `observability-prometheus`,
`observability-node-exporter`, `observability-grafana`, `observability-loki`,
and `observability-alloy`. Confirm Loki and Alloy were not recreated by comparing
their pre-deploy and post-deploy start timestamps.

- [ ] **Step 3: Verify endpoints, targets, and exposure**

Run production checks:

```bash
curl -fsS http://127.0.0.1:9090/-/ready
curl -fsS http://127.0.0.1:9090/api/v1/targets
curl -fsS http://127.0.0.1:3100/ready
curl -fsS http://127.0.0.1:3001/api/health
curl -kfsS https://127.0.0.1/
```

Parse targets and require exactly `node` and `kakeibo-backend`, both healthy.
Require listeners `127.0.0.1:9090` and `172.30.0.1:9100`, and fail if wildcard
or public listeners exist for either port.

- [ ] **Step 4: Verify Grafana provisioning through the existing tunnel**

Use the tunnel origin `http://192.168.1.9:3001/` to verify Grafana health and
provisioned dashboard UIDs `kakeibo-node-exporter` and `kakeibo-backend`.
Datasource API checks must show Loki and Prometheus. Do not print Grafana
credentials; perform authenticated checks only server-side if authentication is
required.

- [ ] **Step 5: Run the Jenkins status action**

Write marker value `observability-status`, restart only Jenkins, wait for the
new build, and require a successful read-only result. Confirm no container
start timestamp changes.

- [ ] **Step 6: Final repository and production verification**

Run Task 1 tests, existing backend tests, frontend observability contract,
Compose render, promtool, dashboard JSON checks, `git diff --check`, and live
production health checks. Record Jenkins build numbers, backup paths, deployed
revision, and service health without secret values.

- [ ] **Step 7: Complete the feature branch**

Use `superpowers:requesting-code-review`,
`superpowers:verification-before-completion`, and
`superpowers:finishing-a-development-branch`. Do not merge or push without the
user's requested integration choice.
