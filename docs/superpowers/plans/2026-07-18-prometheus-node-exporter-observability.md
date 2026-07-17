# Prometheus And Node Exporter Observability Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Add production VM and backend metrics to the existing Grafana/Loki/Alloy stack with Prometheus, a host-aware node_exporter container, Node Exporter Full dashboard 1860, and a polished Kakeibo backend metrics/log dashboard.

**Architecture:** node_exporter runs with host PID/network namespaces and listens only on the dedicated `metrics_host` bridge gateway `172.30.0.1:9100`. Prometheus joins that bridge, the observability network, and the external `kakeibo_default` application network; Grafana queries Prometheus internally while Loki/Alloy continue handling logs unchanged.

**Tech Stack:** Docker Compose, Prometheus 3.12.0, node_exporter 1.11.1, Grafana 13.1.0, Loki 3.7.0, Spring Boot 3.3.2 Actuator/Micrometer, Vitest, JUnit 5.

## Global Constraints

- Grafana remains tunnel-only at `http://192.168.1.9:3001/`; do not add an Nginx route.
- Prometheus binds only to host loopback at `127.0.0.1:9090`.
- node_exporter listens only on `172.30.0.1:9100`; do not expose port 9100 on public or LAN interfaces.
- Prometheus retention is bounded by both `15d` and `5GB`.
- Loki retention remains `336h` and existing Loki, Alloy, Grafana, application, and database volumes must be preserved.
- Do not add cAdvisor, Alertmanager, outbound notifications, or tracing.
- Keep broad Loki streams raw; use `| json | __error__ = ""` only after selecting `container="kakeibo-backend"`.
- Never run `docker compose down --volumes` during deploy or rollback.

---

## File Map

- `backend/src/main/resources/application.yml`: enable HTTP request histogram buckets and exclude Prometheus scrapes from completion logs.
- `backend/src/main/java/com/example/kakeibo/platform/config/SecurityConfig.java`: permit the exact Prometheus actuator endpoint.
- `backend/src/test/java/com/example/kakeibo/platform/observability/PrometheusActuatorIntegrationTest.java`: prove endpoint access, protected-route behavior, and exported HTTP buckets.
- `deploy/observability/docker-compose.yml`: define Prometheus, node_exporter, volumes, and networks.
- `deploy/observability/prometheus/prometheus.yml`: define the `node` and `kakeibo-backend` scrape jobs.
- `deploy/observability/grafana/provisioning/datasources/prometheus.yml`: provision the Prometheus datasource.
- `deploy/observability/grafana/dashboards/kakeibo-node-exporter.json`: vendored dashboard 1860 revision 45.
- `deploy/observability/grafana/dashboards/kakeibo-backend.json`: combined backend metrics and logs dashboard.
- `deploy/observability/grafana/dashboards/kakeibo-logs.json`: remove after the replacement dashboard exists.
- `frontend/src/__tests__/observability-contract.test.ts`: regression contracts for Compose, Prometheus, datasources, and dashboards.
- `.github/workflows/docker-build-check.yml`: run promtool and validate every dashboard/config file.
- `deploy/observability/.env.example`: document pinned images and runtime network/port variables.
- `deploy/observability/README.md`: document architecture, access, validation, and safe operations.
- `docs/en/20_technical/operations/deployment-observability-and-security.md`: update the operational summary.
- `docs/vi/20_technical/operations/deployment-observability-and-security.md`: mirror the operational summary in Vietnamese.

### Task 1: Expose backend Prometheus metrics safely

**Files:**
- Create: `backend/src/test/java/com/example/kakeibo/platform/observability/PrometheusActuatorIntegrationTest.java`
- Modify: `backend/src/main/java/com/example/kakeibo/platform/config/SecurityConfig.java`
- Modify: `backend/src/main/resources/application.yml`

**Interfaces:**
- Produces: anonymous `GET /actuator/prometheus`, Prometheus histogram series `http_server_requests_seconds_bucket`, and no completion log for scrape requests.
- Preserves: all non-health/non-metrics application endpoints remain authenticated.

- [ ] **Step 1: Write the failing actuator integration test**

Create the test with a minimal application context so it does not initialize the database, JPA, Flyway, or RabbitMQ:

```java
package com.example.kakeibo.platform.observability;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.kakeibo.platform.config.SecurityConfig;
import com.example.kakeibo.platform.security.JwtAuthenticationFilter;
import com.example.kakeibo.platform.security.JwtService;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.autoconfigure.amqp.RabbitAutoConfiguration;
import org.springframework.boot.autoconfigure.flyway.FlywayAutoConfiguration;
import org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration;
import org.springframework.boot.autoconfigure.orm.jpa.HibernateJpaAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@SpringBootTest(
        classes = PrometheusActuatorIntegrationTest.TestApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class PrometheusActuatorIntegrationTest {

    @Autowired
    private TestRestTemplate restTemplate;

    @Test
    void exposesPrometheusHistogramWithoutOpeningProtectedRoutes() {
        ResponseEntity<String> probe = restTemplate.getForEntity("/health/probe", String.class);
        assertThat(probe.getStatusCode()).isEqualTo(HttpStatus.OK);

        ResponseEntity<String> protectedResponse = restTemplate.getForEntity("/protected", String.class);
        assertThat(protectedResponse.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);

        ResponseEntity<String> metrics = restTemplate.getForEntity("/actuator/prometheus", String.class);
        assertThat(metrics.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(metrics.getBody()).contains("http_server_requests_seconds_bucket");
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration(exclude = {
            DataSourceAutoConfiguration.class,
            HibernateJpaAutoConfiguration.class,
            FlywayAutoConfiguration.class,
            RabbitAutoConfiguration.class
    })
    @Import({SecurityConfig.class, JwtAuthenticationFilter.class})
    static class TestApplication {

        @Bean
        JwtService jwtService() {
            return Mockito.mock(JwtService.class);
        }

        @RestController
        static class ProbeController {
            @GetMapping("/health/probe")
            String healthProbe() {
                return "ok";
            }
        }
    }
}
```

- [ ] **Step 2: Run the test and verify the red state**

Run:

```bash
cd backend
./gradlew test --tests '*PrometheusActuatorIntegrationTest'
```

Expected: FAIL because `/actuator/prometheus` returns `401`, and no HTTP histogram bucket is exported.

- [ ] **Step 3: Permit the exact endpoint and enable histogram buckets**

Change the matcher in `SecurityConfig` to:

```java
.requestMatchers(
        "/auth/**",
        "/internal/bff/auth/**",
        "/health/**",
        "/actuator/health/**",
        "/actuator/prometheus",
        "/receipts/*/preview/content")
.permitAll()
```

Change the observability skip-path default in `application.yml` to:

```yaml
      skip-path-prefixes: ${APP_OBSERVABILITY_HTTP_SKIP_PATH_PREFIXES:/health,/actuator/health,/actuator/prometheus}
```

Extend the existing `management.metrics` section with:

```yaml
  metrics:
    tags:
      application: ${spring.application.name}
    distribution:
      percentiles-histogram:
        http.server.requests: true
```

- [ ] **Step 4: Run backend verification**

Run:

```bash
cd backend
./gradlew test --tests '*PrometheusActuatorIntegrationTest'
./gradlew test
```

Expected: both commands finish with `BUILD SUCCESSFUL`.

- [ ] **Step 5: Commit the backend metrics contract**

```bash
git add backend/src/main/java/com/example/kakeibo/platform/config/SecurityConfig.java \
  backend/src/main/resources/application.yml \
  backend/src/test/java/com/example/kakeibo/platform/observability/PrometheusActuatorIntegrationTest.java
git commit -m "feat(backend): expose prometheus metrics internally"
```

### Task 2: Add Prometheus and host-aware node_exporter services

**Files:**
- Create: `frontend/src/__tests__/observability-contract.test.ts`
- Create: `deploy/observability/prometheus/prometheus.yml`
- Create: `deploy/observability/grafana/provisioning/datasources/prometheus.yml`
- Modify: `deploy/observability/docker-compose.yml`
- Modify: `deploy/observability/.env.example`

**Interfaces:**
- Produces: Prometheus datasource UID `prometheus`, scrape jobs `node` and `kakeibo-backend`, internal metrics gateway `172.30.0.1:9100`, loopback Prometheus endpoint `127.0.0.1:9090`.
- Consumes: external Docker network `${KAKEIBO_APP_NETWORK:-kakeibo_default}` and backend endpoint from Task 1.

- [ ] **Step 1: Write the failing infrastructure contract test**

Create `frontend/src/__tests__/observability-contract.test.ts`:

```ts
import fs from "node:fs";
import path from "node:path";

import { describe, expect, it } from "vitest";

const root = path.resolve(__dirname, "../../..");
const read = (relativePath: string) => fs.readFileSync(path.join(root, relativePath), "utf8");

function serviceBlock(compose: string, service: string): string {
  const match = compose.match(new RegExp(`^  ${service}:\\n[\\s\\S]*?(?=^  [a-zA-Z0-9_-]+:\\n|^volumes:\\n|^networks:\\n|\\Z)`, "m"));
  return match?.[0] ?? "";
}

describe("production metrics observability", () => {
  const compose = read("deploy/observability/docker-compose.yml");
  const prometheus = read("deploy/observability/prometheus/prometheus.yml");
  const datasource = read("deploy/observability/grafana/provisioning/datasources/prometheus.yml");
  const envExample = read("deploy/observability/.env.example");

  it("runs node_exporter against host namespaces without a public port", () => {
    const nodeExporter = serviceBlock(compose, "node-exporter");

    expect(nodeExporter).toContain("quay.io/prometheus/node-exporter:v1.11.1");
    expect(nodeExporter).toContain("network_mode: host");
    expect(nodeExporter).toContain("pid: host");
    expect(nodeExporter).toContain("--path.rootfs=/host");
    expect(nodeExporter).toContain("--web.listen-address=172.30.0.1:9100");
    expect(nodeExporter).toContain("/:/host:ro,rslave");
    expect(nodeExporter).not.toContain("ports:");
  });

  it("keeps Prometheus bounded and internal", () => {
    const service = serviceBlock(compose, "prometheus");

    expect(service).toContain("prom/prometheus:v3.12.0");
    expect(service).toContain("--storage.tsdb.retention.time=15d");
    expect(service).toContain("--storage.tsdb.retention.size=5GB");
    expect(service).toContain("127.0.0.1}:${PROMETHEUS_PORT:-9090}:9090");
    expect(service).toContain("metrics_host");
    expect(service).toContain("kakeibo_app");
    expect(compose).toContain("subnet: 172.30.0.0/24");
    expect(compose).toContain("gateway: 172.30.0.1");
    expect(compose).toContain("name: ${KAKEIBO_APP_NETWORK:-kakeibo_default}");
  });

  it("scrapes the VM and backend with stable job names", () => {
    expect(prometheus).toContain("job_name: node");
    expect(prometheus).toContain('targets: ["172.30.0.1:9100"]');
    expect(prometheus).toContain("job_name: kakeibo-backend");
    expect(prometheus).toContain("metrics_path: /actuator/prometheus");
    expect(prometheus).toContain('targets: ["backend:8080"]');
  });

  it("provisions Prometheus for Grafana", () => {
    expect(datasource).toContain("uid: prometheus");
    expect(datasource).toContain("type: prometheus");
    expect(datasource).toContain("url: http://prometheus:9090");
    expect(datasource).toContain("isDefault: false");
    expect(envExample).toContain("PROMETHEUS_IMAGE=prom/prometheus:v3.12.0");
    expect(envExample).toContain("NODE_EXPORTER_IMAGE=quay.io/prometheus/node-exporter:v1.11.1");
  });
});
```

- [ ] **Step 2: Run the contract test and verify it fails**

```bash
cd frontend
npm test -- src/__tests__/observability-contract.test.ts
```

Expected: FAIL because Prometheus, node_exporter, config, and datasource files do not exist.

- [ ] **Step 3: Add the Prometheus scrape configuration**

Create `deploy/observability/prometheus/prometheus.yml`:

```yaml
global:
  scrape_interval: 15s
  evaluation_interval: 15s

scrape_configs:
  - job_name: node
    static_configs:
      - targets: ["172.30.0.1:9100"]
        labels:
          env: prod
          host: kakeibo-prod

  - job_name: kakeibo-backend
    metrics_path: /actuator/prometheus
    static_configs:
      - targets: ["backend:8080"]
        labels:
          env: prod
          service: backend
```

- [ ] **Step 4: Add the Grafana Prometheus datasource**

Create `deploy/observability/grafana/provisioning/datasources/prometheus.yml`:

```yaml
apiVersion: 1

datasources:
  - name: Prometheus
    uid: prometheus
    type: prometheus
    access: proxy
    url: http://prometheus:9090
    isDefault: false
    editable: false
    jsonData:
      httpMethod: POST
      manageAlerts: false
      prometheusType: Prometheus
      prometheusVersion: 3.12.0
      timeInterval: 15s
```

- [ ] **Step 5: Add the Compose services, volumes, and networks**

Add these services before `grafana`:

```yaml
  prometheus:
    image: ${PROMETHEUS_IMAGE:-prom/prometheus:v3.12.0}
    container_name: observability-prometheus
    command:
      - --config.file=/etc/prometheus/prometheus.yml
      - --storage.tsdb.path=/prometheus
      - --storage.tsdb.retention.time=15d
      - --storage.tsdb.retention.size=5GB
    ports:
      - "${PROMETHEUS_BIND_ADDRESS:-127.0.0.1}:${PROMETHEUS_PORT:-9090}:9090"
    volumes:
      - ./prometheus/prometheus.yml:/etc/prometheus/prometheus.yml:ro
      - prometheus_data:/prometheus
    networks:
      - default
      - metrics_host
      - kakeibo_app
    restart: unless-stopped

  node-exporter:
    image: ${NODE_EXPORTER_IMAGE:-quay.io/prometheus/node-exporter:v1.11.1}
    container_name: observability-node-exporter
    network_mode: host
    pid: host
    command:
      - --path.rootfs=/host
      - --web.listen-address=172.30.0.1:9100
      - --collector.interrupts
      - --collector.processes
      - --collector.systemd
      - --collector.tcpstat
      - --collector.filesystem.mount-points-exclude=^/(dev|proc|sys|var/lib/docker/.+|var/lib/containers/.+)($$|/)
    volumes:
      - /:/host:ro,rslave
      - /run/dbus/system_bus_socket:/var/run/dbus/system_bus_socket:ro
    read_only: true
    security_opt:
      - no-new-privileges:true
    restart: unless-stopped
```

Add Prometheus to Grafana startup ordering:

```yaml
    depends_on:
      - loki
      - prometheus
```

Add the volume and networks at the end of the Compose file:

```yaml
volumes:
  alloy_data:
  grafana_data:
  loki_data:
  prometheus_data:

networks:
  metrics_host:
    ipam:
      config:
        - subnet: 172.30.0.0/24
          gateway: 172.30.0.1
  kakeibo_app:
    external: true
    name: ${KAKEIBO_APP_NETWORK:-kakeibo_default}
```

- [ ] **Step 6: Extend the environment example**

Append:

```dotenv
PROMETHEUS_BIND_ADDRESS=127.0.0.1
PROMETHEUS_PORT=9090
KAKEIBO_APP_NETWORK=kakeibo_default

PROMETHEUS_IMAGE=prom/prometheus:v3.12.0
NODE_EXPORTER_IMAGE=quay.io/prometheus/node-exporter:v1.11.1
```

- [ ] **Step 7: Run focused validation**

```bash
cd frontend
npm test -- src/__tests__/observability-contract.test.ts
cd ..
GRAFANA_ADMIN_PASSWORD=dummy GRAFANA_ROOT_URL=http://192.168.1.9:3001/ \
  docker compose -f deploy/observability/docker-compose.yml config -q
docker run --rm --entrypoint /bin/promtool \
  -v "$PWD/deploy/observability/prometheus:/etc/prometheus:ro" \
  prom/prometheus:v3.12.0 check config /etc/prometheus/prometheus.yml
```

Expected: Vitest passes, Compose exits `0`, and promtool prints `SUCCESS`.

- [ ] **Step 8: Commit the metrics stack**

```bash
git add frontend/src/__tests__/observability-contract.test.ts \
  deploy/observability/docker-compose.yml \
  deploy/observability/.env.example \
  deploy/observability/prometheus/prometheus.yml \
  deploy/observability/grafana/provisioning/datasources/prometheus.yml
git commit -m "feat(infra): add prometheus and node exporter"
```

### Task 3: Provision VM and backend dashboards

**Files:**
- Create: `deploy/observability/grafana/dashboards/kakeibo-node-exporter.json`
- Create: `deploy/observability/grafana/dashboards/kakeibo-backend.json`
- Delete: `deploy/observability/grafana/dashboards/kakeibo-logs.json`
- Modify: `frontend/src/__tests__/observability-contract.test.ts`

**Interfaces:**
- Consumes: datasource UIDs `prometheus` and `loki`, Prometheus jobs `node` and `kakeibo-backend`.
- Produces: dashboard UIDs `kakeibo-node-exporter` and `kakeibo-backend`.

- [ ] **Step 1: Add failing dashboard contract assertions**

Add these helpers and tests to `observability-contract.test.ts`:

```ts
function collectExpressions(value: unknown): string[] {
  if (Array.isArray(value)) return value.flatMap(collectExpressions);
  if (value && typeof value === "object") {
    const record = value as Record<string, unknown>;
    return [typeof record.expr === "string" ? record.expr : "", ...Object.values(record).flatMap(collectExpressions)]
      .filter(Boolean);
  }
  return [];
}

it("vendors Node Exporter Full revision 45 for the provisioned datasource", () => {
  const dashboard = JSON.parse(read("deploy/observability/grafana/dashboards/kakeibo-node-exporter.json"));
  expect(dashboard.gnetId).toBe(1860);
  expect(dashboard.uid).toBe("kakeibo-node-exporter");
  expect(dashboard.title).toBe("Kakeibo VM / Node Exporter");
  expect(JSON.stringify(dashboard)).not.toContain("${ds_prometheus}");
  expect(JSON.stringify(dashboard)).toContain('"uid":"prometheus"');
});

it("keeps backend metrics and JSON logs on their correct datasources", () => {
  const dashboard = JSON.parse(read("deploy/observability/grafana/dashboards/kakeibo-backend.json"));
  const expressions = collectExpressions(dashboard).join("\n");

  expect(dashboard.uid).toBe("kakeibo-backend");
  expect(expressions).toContain('up{job="kakeibo-backend"}');
  expect(expressions).toContain("http_server_requests_seconds_bucket");
  expect(expressions).toContain("jvm_memory_used_bytes");
  expect(expressions).toContain("kakeibo_mutation_total");
  expect(expressions).toContain('{container="kakeibo-backend"} | json | __error__ = ""');
  expect(expressions).not.toContain('{stack="kakeibo"} | json');
});
```

- [ ] **Step 2: Run the dashboard contract and verify it fails**

```bash
cd frontend
npm test -- src/__tests__/observability-contract.test.ts
```

Expected: FAIL because both new dashboard files are absent.

- [ ] **Step 3: Vendor and normalize Node Exporter Full revision 45**

Download to a temporary path, verify the pinned checksum, then perform the mechanical JSON normalization:

```bash
curl -fsSL https://grafana.com/api/dashboards/1860/revisions/45/download \
  -o /tmp/node-exporter-full-1860-r45.json
printf '%s  %s\n' \
  '184c6b7409f306da75525d7772f71945b10cea23ad16b5d78c4698ea0ea51986' \
  '/tmp/node-exporter-full-1860-r45.json' | shasum -a 256 -c -
jq '
  walk(if type == "string" then gsub("\\$\\{ds_prometheus\\}"; "prometheus") else . end)
  | .uid = "kakeibo-node-exporter"
  | .title = "Kakeibo VM / Node Exporter"
  | .id = null
  | .templating.list |= map(select(.name != "ds_prometheus"))
' /tmp/node-exporter-full-1860-r45.json \
  > deploy/observability/grafana/dashboards/kakeibo-node-exporter.json
```

Expected: checksum verification prints `OK`; `jq empty` accepts the normalized file.

- [ ] **Step 4: Replace the log-only dashboard with the backend dashboard**

Create `kakeibo-backend.json` with these exact panel contracts and Grafana layout:

| ID | Position | Type | Title | Datasource | Expression |
|---:|---|---|---|---|---|
| 1 | `0,0,6,4` | stat | Service | Prometheus | `up{job="kakeibo-backend"}` |
| 2 | `6,0,6,4` | stat | Request rate | Prometheus | `sum(rate(http_server_requests_seconds_count{job="kakeibo-backend"}[$__rate_interval]))` |
| 3 | `12,0,6,4` | stat | HTTP 5xx | Prometheus | `100 * sum(rate(http_server_requests_seconds_count{job="kakeibo-backend",status=~"5.."}[$__rate_interval])) / clamp_min(sum(rate(http_server_requests_seconds_count{job="kakeibo-backend"}[$__rate_interval])), 1e-9)` |
| 4 | `18,0,6,4` | stat | p95 latency | Prometheus | `histogram_quantile(0.95, sum by (le) (rate(http_server_requests_seconds_bucket{job="kakeibo-backend"}[$__rate_interval])))` |
| 5 | `0,4,12,8` | timeseries | HTTP status rate | Prometheus | `sum by (status) (rate(http_server_requests_seconds_count{job="kakeibo-backend"}[$__rate_interval]))` |
| 6 | `12,4,12,8` | timeseries | JVM heap | Prometheus | `sum by (id) (jvm_memory_used_bytes{job="kakeibo-backend",area="heap"})` |
| 7 | `0,12,12,8` | timeseries | JVM threads and GC | Prometheus | `jvm_threads_live_threads{job="kakeibo-backend"}` and `rate(jvm_gc_pause_seconds_count{job="kakeibo-backend"}[$__rate_interval])` |
| 8 | `12,12,12,8` | timeseries | Mutation rate | Prometheus | `sum by (action,result) (rate(kakeibo_mutation_total{job="kakeibo-backend"}[$__rate_interval]))` |
| 9 | `0,20,24,8` | timeseries | Backend log volume | Loki | `sum by (level) (count_over_time({container="kakeibo-backend"} | json | __error__ = "" | level=~"$level" [$__auto]))` |
| 10 | `0,28,24,12` | logs | Backend JSON logs | Loki | `{container="kakeibo-backend"} | json | __error__ = "" | level=~"$level" | requestId=~"$requestId" |~ "(?i)$search"` |

Use UID `kakeibo-backend`, schema version `41`, refresh `15s`, default time
range `now-1h`, and tags `kakeibo`, `backend`, `metrics`, `logs`. Define these
variables exactly:

```json
{
  "templating": {
    "list": [
      {
        "name": "level",
        "label": "Log level",
        "type": "custom",
        "query": ".*,INFO,WARN,ERROR",
        "current": {"text": "All", "value": ".*"}
      },
      {
        "name": "requestId",
        "label": "Request ID regex",
        "type": "textbox",
        "query": ".*",
        "current": {"text": ".*", "value": ".*"}
      },
      {
        "name": "search",
        "label": "Log search regex",
        "type": "textbox",
        "query": ".*",
        "current": {"text": ".*", "value": ".*"}
      }
    ]
  }
}
```

For stat ID 1, map `1` to `UP` in green and `0` to `DOWN` in red; set no-data
text to `NO DATA`. Use `percent` for ID 3, `s` for ID 4, `reqps` for IDs 2
and 5, `bytes` for ID 6, and short units elsewhere. Every Prometheus panel
uses datasource `{"type":"prometheus","uid":"prometheus"}` and every Loki
panel uses `{"type":"loki","uid":"loki"}`.

Delete `kakeibo-logs.json` only after the replacement file passes `jq empty`.

- [ ] **Step 5: Run dashboard verification**

```bash
find deploy/observability/grafana/dashboards -name '*.json' -print0 \
  | xargs -0 -n1 jq empty
cd frontend
npm test -- src/__tests__/observability-contract.test.ts
```

Expected: every JSON file parses and the contract test passes.

- [ ] **Step 6: Commit both dashboards**

```bash
git add frontend/src/__tests__/observability-contract.test.ts \
  deploy/observability/grafana/dashboards
git commit -m "feat(infra): provision vm and backend dashboards"
```

### Task 4: Extend CI validation and operations documentation

**Files:**
- Modify: `.github/workflows/docker-build-check.yml`
- Modify: `deploy/observability/README.md`
- Modify: `docs/en/20_technical/operations/deployment-observability-and-security.md`
- Modify: `docs/vi/20_technical/operations/deployment-observability-and-security.md`

**Interfaces:**
- Consumes: all configuration and dashboard files from Tasks 1-3.
- Produces: CI rejection for invalid Prometheus config, dashboard JSON, YAML, or Compose configuration.

- [ ] **Step 1: Make CI validate Prometheus and every dashboard**

Replace the single-dashboard JSON command with:

```yaml
      - name: Validate Grafana dashboard JSON
        run: |
          find deploy/observability/grafana/dashboards -name '*.json' -print0 \
            | xargs -0 -n1 jq empty

      - name: Validate Prometheus config
        run: |
          docker run --rm --entrypoint /bin/promtool \
            -v "$PWD/deploy/observability/prometheus:/etc/prometheus:ro" \
            prom/prometheus:v3.12.0 check config /etc/prometheus/prometheus.yml
```

Add these files to the existing Ruby YAML validation list:

```text
deploy/observability/prometheus/prometheus.yml
deploy/observability/grafana/provisioning/datasources/prometheus.yml
```

- [ ] **Step 2: Update the observability README**

Document:

- the five-service stack and two data flows;
- the dedicated `172.30.0.0/24` metrics bridge;
- commands to check Prometheus readiness and targets;
- dashboard names and datasource roles;
- node_exporter host namespace/root mount security implications;
- preflight overlap check:

```bash
docker network inspect $(docker network ls -q) \
  --format '{{range .IPAM.Config}}{{$.Name}} {{.Subnet}}{{println}}{{end}}' \
  | python3 deploy/observability/check-network-overlap.py 172.30.0.0/24 \
      --ignore-name kakeibo-observability_metrics_host
```

- safe lifecycle commands that never remove volumes.

- [ ] **Step 3: Update bilingual operations docs**

Add matching concise sections to both technical operations documents covering:

```text
Grafana <- Prometheus <- node_exporter / Spring Actuator
Grafana <- Loki <- Alloy <- Docker JSON logs
```

Record the loopback/tunnel-only ports, 15-day/5GB Prometheus retention, 14-day
Loki retention, dashboard names, and the cAdvisor/Alertmanager exclusions.

- [ ] **Step 4: Run complete repository verification**

```bash
cd backend
./gradlew test
cd ../frontend
npm run lint
npm test
npm run build
cd ..
GRAFANA_ADMIN_PASSWORD=dummy GRAFANA_ROOT_URL=http://192.168.1.9:3001/ \
  docker compose -f deploy/observability/docker-compose.yml config -q
docker run --rm --entrypoint /bin/promtool \
  -v "$PWD/deploy/observability/prometheus:/etc/prometheus:ro" \
  prom/prometheus:v3.12.0 check config /etc/prometheus/prometheus.yml
find deploy/observability/grafana/dashboards -name '*.json' -print0 \
  | xargs -0 -n1 jq empty
git diff --check
```

Expected: Gradle, lint, Vitest, and Next build pass; Compose/promtool/jq exit `0`;
`git diff --check` prints nothing.

- [ ] **Step 5: Commit CI and documentation**

```bash
git add .github/workflows/docker-build-check.yml \
  deploy/observability/README.md \
  docs/en/20_technical/operations/deployment-observability-and-security.md \
  docs/vi/20_technical/operations/deployment-observability-and-security.md
git commit -m "docs(infra): document production metrics observability"
```

### Task 5: Publish, deploy, and verify production safely

**Files:**
- No repository file changes expected.

**Interfaces:**
- Consumes: merged branch, green CI, Jenkins-published backend image, production `.env`, existing named volumes.
- Produces: healthy Prometheus/node_exporter services and populated Grafana dashboards without public metrics ports.

- [ ] **Step 1: Complete branch review before publishing**

Run the `superpowers:requesting-code-review` and
`superpowers:verification-before-completion` workflows. Confirm:

```bash
git status --short --branch
git log --oneline origin/master..HEAD
```

Expected: only `.superpowers/brainstorm/` may remain untracked locally; all
deliverable files are committed and the commit list matches Tasks 1-4.

- [ ] **Step 2: Push and open a draft PR**

Use the `github:yeet` workflow with:

```text
Branch: feat/infra-prometheus-node-exporter
Title: feat(infra): add prometheus vm and backend observability
```

The PR body must list backend tests, frontend lint/test/build, Compose render,
promtool, jq validation, new images/ports/networks, and the production rollback
boundary.

- [ ] **Step 3: Wait for merge and Jenkins backend image publication**

Do not deploy the backend metrics scrape until the merged backend image includes
Task 1. Trigger the existing manual Jenkins job `kakeibo-prod-deploy` only after
the merge and confirm its HTTPS health check succeeds. Do not read or reproduce
raw Jenkins secrets or credentials.

- [ ] **Step 4: Capture live state and create a recoverable backup**

On `kakeibo`:

```bash
cd /opt/kakeibo/observability
docker compose ps
docker volume ls --format '{{.Name}}' | grep '^kakeibo-observability_'
backup_dir="/opt/kakeibo/backups/prometheus-node-exporter-$(date -u +%Y%m%dT%H%M%SZ)"
sudo install -d -m 0750 -o opc -g opc "$backup_dir"
cp docker-compose.yml .env "$backup_dir"/
cp -R grafana alloy prometheus "$backup_dir"/ 2>/dev/null || true
```

Expected: backup directory is owned by `opc`, mode `0750`, and no secret value
is printed to the terminal.

- [ ] **Step 5: Run the network and listener preflight**

```bash
docker network inspect $(docker network ls -q) \
  --format '{{range .IPAM.Config}}{{$.Name}} {{.Subnet}}{{println}}{{end}}' \
  | python3 deploy/observability/check-network-overlap.py 172.30.0.0/24 \
      --ignore-name kakeibo-observability_metrics_host
ss -lnt | grep -E ':(9090|9100)[[:space:]]' && exit 1 || true
docker network inspect kakeibo_default >/dev/null
```

Expected: no subnet overlap, no current 9090/9100 listener, and
`kakeibo_default` exists.

- [ ] **Step 6: Stage config without overwriting production secrets**

Confirm Jenkins has synchronized `/opt/kakeibo/observability` from the merged
commit. Preserve the existing `.env`, then add only missing non-secret values:

```dotenv
PROMETHEUS_BIND_ADDRESS=127.0.0.1
PROMETHEUS_PORT=9090
KAKEIBO_APP_NETWORK=kakeibo_default
PROMETHEUS_IMAGE=prom/prometheus:v3.12.0
NODE_EXPORTER_IMAGE=quay.io/prometheus/node-exporter:v1.11.1
```

Render before mutation:

```bash
cd /opt/kakeibo/observability
docker compose config -q
docker run --rm --entrypoint /bin/promtool \
  -v "$PWD/prometheus:/etc/prometheus:ro" \
  prom/prometheus:v3.12.0 check config /etc/prometheus/prometheus.yml
```

- [ ] **Step 7: Start only the new metrics services and reload Grafana**

```bash
cd /opt/kakeibo/observability
docker compose up -d prometheus node-exporter
docker compose up -d --no-deps grafana
docker compose ps
```

Expected: Prometheus and node_exporter are newly running; Grafana is recreated;
Loki and Alloy retain their original containers and uptime.

- [ ] **Step 8: Verify targets, datasources, dashboards, and exposure**

```bash
curl -fsS http://127.0.0.1:9090/-/ready
curl -fsS http://127.0.0.1:9090/api/v1/targets \
  | jq -e '.data.activeTargets | length == 2 and all(.health == "up")'
curl -fsS http://127.0.0.1:3100/ready
curl -fsS http://127.0.0.1:3001/api/health | jq -e '.database == "ok"'
ss -lnt | grep -E '127\.0\.0\.1:9090|172\.30\.0\.1:9100'
ss -lnt | grep -E '0\.0\.0\.0:(9090|9100)|\[::\]:(9090|9100)' && exit 1 || true
curl -kfsS https://127.0.0.1/ >/dev/null
```

Through the existing tunnel at `http://192.168.1.9:3001/`, verify:

- `Kakeibo VM / Node Exporter` shows CPU, RAM, disk, and network series;
- `Kakeibo Backend` shows service UP, request/JVM metrics, and live JSON logs;
- no panel shows datasource-not-found or JSON parser errors.

- [ ] **Step 9: Roll back only if validation fails**

Restore the backed-up observability files and run:

```bash
cd /opt/kakeibo/observability
docker compose stop prometheus node-exporter
docker compose rm -f prometheus node-exporter
docker compose up -d --no-deps grafana
```

Do not remove `prometheus_data`, `grafana_data`, `loki_data`, or `alloy_data`.
Re-run Grafana, Loki, and application health checks after rollback.
