import fs from "node:fs";
import path from "node:path";

import { describe, expect, it } from "vitest";

const root = path.resolve(__dirname, "../../..");
const read = (relativePath: string) => {
  const absolutePath = path.join(root, relativePath);
  return fs.existsSync(absolutePath) ? fs.readFileSync(absolutePath, "utf8") : "";
};

function serviceBlock(compose: string, service: string): string {
  const match = compose.match(
    new RegExp(`^  ${service}:\\n[\\s\\S]*?(?=^  [a-zA-Z0-9_-]+:\\n|^volumes:\\n|^networks:\\n|\\Z)`, "m"),
  );
  return match?.[0] ?? "";
}

function readJson(relativePath: string): Record<string, unknown> {
  const content = read(relativePath);
  return content ? (JSON.parse(content) as Record<string, unknown>) : {};
}

function collectExpressions(value: unknown): string[] {
  if (Array.isArray(value)) return value.flatMap(collectExpressions);
  if (value && typeof value === "object") {
    const record = value as Record<string, unknown>;
    return [
      typeof record.expr === "string" ? record.expr : "",
      ...Object.values(record).flatMap(collectExpressions),
    ].filter(Boolean);
  }
  return [];
}

describe("production metrics observability", () => {
  const compose = read("deploy/observability/docker-compose.yml");

  it("runs node_exporter against host namespaces without a public port", () => {
    const nodeExporter = serviceBlock(compose, "node-exporter");

    expect(nodeExporter).toContain("quay.io/prometheus/node-exporter:v1.11.1");
    expect(nodeExporter).toContain("network_mode: host");
    expect(nodeExporter).toContain("pid: host");
    expect(nodeExporter).toContain("--path.rootfs=/host");
    expect(nodeExporter).toContain("--web.listen-address=172.30.0.1:9100");
    expect(nodeExporter).toContain("--collector.interrupts");
    expect(nodeExporter).toContain("--collector.tcpstat");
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
    const prometheus = read("deploy/observability/prometheus/prometheus.yml");

    expect(prometheus).toContain("job_name: node");
    expect(prometheus).toContain('targets: ["172.30.0.1:9100"]');
    expect(prometheus).toContain("job_name: kakeibo-backend");
    expect(prometheus).toContain("metrics_path: /actuator/prometheus");
    expect(prometheus).toContain('targets: ["backend:8080"]');
  });

  it("provisions Prometheus for Grafana", () => {
    const datasource = read("deploy/observability/grafana/provisioning/datasources/prometheus.yml");
    const envExample = read("deploy/observability/.env.example");

    expect(datasource).toContain("uid: prometheus");
    expect(datasource).toContain("type: prometheus");
    expect(datasource).toContain("url: http://prometheus:9090");
    expect(datasource).toContain("isDefault: false");
    expect(envExample).toContain("PROMETHEUS_IMAGE=prom/prometheus:v3.12.0");
    expect(envExample).toContain("NODE_EXPORTER_IMAGE=quay.io/prometheus/node-exporter:v1.11.1");
  });

  it("vendors Node Exporter Full revision 45 for the provisioned datasource", () => {
    const dashboard = readJson("deploy/observability/grafana/dashboards/kakeibo-node-exporter.json");
    const serialized = JSON.stringify(dashboard);

    expect(dashboard.gnetId).toBe(1860);
    expect(dashboard.uid).toBe("kakeibo-node-exporter");
    expect(dashboard.title).toBe("Kakeibo VM / Node Exporter");
    expect(serialized).not.toContain("${ds_prometheus}");
    expect(serialized).toContain('"uid":"prometheus"');
  });

  it("keeps backend metrics and JSON logs on their correct datasources", () => {
    const dashboard = readJson("deploy/observability/grafana/dashboards/kakeibo-backend.json");
    const expressions = collectExpressions(dashboard).join("\n");

    expect(dashboard.uid).toBe("kakeibo-backend");
    expect(expressions).toContain('up{job="kakeibo-backend"}');
    expect(expressions).toContain("http_server_requests_seconds_bucket");
    expect(expressions).toContain("jvm_memory_used_bytes");
    expect(expressions).toContain("kakeibo_mutation_total");
    expect(expressions).toContain('{container="kakeibo-backend"} | json | __error__ = ""');
    expect(expressions).not.toContain('{stack="kakeibo"} | json');
  });

  it("validates every dashboard and Prometheus config in CI", () => {
    const workflow = read(".github/workflows/production-infrastructure-check.yml");
    const runbook = read("deploy/observability/README.md");

    expect(workflow).toContain("find deploy/observability/grafana/dashboards -name '*.json' -print0");
    expect(workflow).toContain("--entrypoint /bin/promtool");
    expect(workflow).toContain("prom/prometheus:v3.12.0 check config /etc/prometheus/prometheus.yml");
    expect(workflow).toContain("deploy/observability/prometheus/prometheus.yml");
    expect(workflow).toContain("deploy/observability/grafana/provisioning/datasources/prometheus.yml");
    expect(workflow).toContain("./gradlew test --tests '*PrometheusActuatorIntegrationTest'");
    expect(workflow).toContain("npm test -- src/__tests__/observability-contract.test.ts");
    expect(workflow).toContain("backend/src/main/java/kakeibo/platform/config/SecurityConfig.java");
    expect(runbook).toContain("python3 ./check-network-overlap.py 172.30.0.0/24");
  });
});
