import fs from "node:fs";
import path from "node:path";

import { describe, expect, it } from "vitest";

const repositoryRoot = path.resolve(__dirname, "../../..");
const composePath = path.join(repositoryRoot, "docker-compose.prod.yml");
const developmentComposePath = path.join(repositoryRoot, "docker-compose.yml");
const envExamplePath = path.join(repositoryRoot, ".env.example");
const nginxPath = path.join(repositoryRoot, "deploy/nginx/default.conf.template");
const operationsPath = path.join(repositoryRoot, "knowledge/operations/deployment-and-security.md");
const infrastructureWorkflowPath = path.join(
  repositoryRoot,
  ".github/workflows/production-infrastructure-check.yml",
);
const observabilityComposePath = path.join(repositoryRoot, "deploy/observability/docker-compose.yml");
const observabilityEnvExamplePath = path.join(repositoryRoot, "deploy/observability/.env.example");

function serviceBlock(compose: string, service: string): string {
  const match = compose.match(
    new RegExp(`^  ${service}:\\n[\\s\\S]*?(?=^  [a-zA-Z0-9_-]+:\\n|^volumes:\\n|\\Z)`, "m"),
  );
  return match?.[0] ?? "";
}

describe("production HTTPS deployment", () => {
  const compose = fs.readFileSync(composePath, "utf8");
  const developmentCompose = fs.readFileSync(developmentComposePath, "utf8");
  const nginx = fs.existsSync(nginxPath) ? fs.readFileSync(nginxPath, "utf8") : "";
  const observabilityCompose = fs.readFileSync(observabilityComposePath, "utf8");
  const observabilityEnvExample = fs.readFileSync(observabilityEnvExamplePath, "utf8");
  const infrastructureWorkflow = fs.readFileSync(infrastructureWorkflowPath, "utf8");

  it("requires refresh replay encryption only in the backend runtime", () => {
    const backendService = serviceBlock(compose, "backend");
    const frontendService = serviceBlock(compose, "frontend");
    const developmentBackend = serviceBlock(developmentCompose, "backend");

    expect(backendService).toContain(
      "AUTH_TOKEN_ENCRYPTION_KEY: ${AUTH_TOKEN_ENCRYPTION_KEY:?Set AUTH_TOKEN_ENCRYPTION_KEY}",
    );
    expect(backendService).toContain(
      "AUTH_TOKEN_ENCRYPTION_KEY_VERSION: ${AUTH_TOKEN_ENCRYPTION_KEY_VERSION:-v1}",
    );
    expect(frontendService).not.toContain("AUTH_TOKEN_ENCRYPTION_KEY");
    expect(developmentBackend).toContain("AUTH_TOKEN_ENCRYPTION_KEY:");
    expect(infrastructureWorkflow).toMatch(/AUTH_TOKEN_ENCRYPTION_KEY: [A-Za-z0-9+/]{43}=/);
  });

  it("documents a secret-free maintenance deployment and bounded key rotation", () => {
    const envExample = fs.readFileSync(envExamplePath, "utf8");
    const runbook = fs.readFileSync(operationsPath, "utf8");

    expect(envExample).toContain("AUTH_TOKEN_ENCRYPTION_KEY=");
    expect(envExample).toContain("AUTH_TOKEN_ENCRYPTION_KEY_VERSION=v1");
    expect(envExample).not.toMatch(/AUTH_TOKEN_ENCRYPTION_KEY=[A-Za-z0-9+/]{43}=/);
    expect(runbook).toContain("AUTH_TOKEN_ENCRYPTION_KEY");
    expect(runbook).toMatch(/PostgreSQL/i);
    expect(runbook).toMatch(/Redis/i);
    expect(runbook).toContain("120");
    expect(runbook).toMatch(/rollback/i);
    expect(runbook).toMatch(/smoke/i);
  });

  it("makes nginx the only public web entry point", () => {
    const nginxService = serviceBlock(compose, "nginx");
    const frontendService = serviceBlock(compose, "frontend");

    expect(nginxService).toContain('- "80:80"');
    expect(nginxService).toContain('- "443:443"');
    expect(frontendService).toContain("expose:");
    expect(frontendService).toContain('- "3000"');
    expect(frontendService).not.toContain("ports:");
    expect(frontendService).not.toContain('"3000:3000"');
  });

  it("overwrites the trusted client header at nginx instead of forwarding a browser value", () => {
    expect(nginx).toContain("proxy_set_header X-Real-IP $remote_addr;");
    expect(nginx).toContain("proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;");
    expect(nginx).not.toMatch(/proxy_set_header\s+X-Real-IP\s+\$http_x_real_ip/);
  });

  it("mounts host-only TLS material read-only", () => {
    const nginxService = serviceBlock(compose, "nginx");

    expect(nginxService).toContain("./runtime/tls:/etc/nginx/tls:ro");
  });

  it("defaults backend CORS to the exact public HTTPS origin", () => {
    const backendService = serviceBlock(compose, "backend");

    expect(backendService).toContain(
      "CORS_ALLOWED_ORIGINS: ${CORS_ALLOWED_ORIGINS:?Set CORS_ALLOWED_ORIGINS to the exact public frontend origin}",
    );
  });

  it("preserves loopback-only PostgreSQL access for SSH tunnels and PostgreSQL 18 volume layout", () => {
    const databaseService = serviceBlock(compose, "db");
    const developmentDatabaseService = serviceBlock(developmentCompose, "db");

    expect(databaseService).toContain("image: postgres:18-alpine");
    expect(databaseService).toContain("- db_data:/var/lib/postgresql");
    expect(databaseService).not.toContain("/var/lib/postgresql/data");
    expect(databaseService).toContain("127.0.0.1:${POSTGRES_PORT:-5432}:5432");
    expect(developmentDatabaseService).toContain("image: postgres:18-alpine");
    expect(developmentDatabaseService).toContain("- db_data:/var/lib/postgresql");
    expect(developmentDatabaseService).not.toContain("/var/lib/postgresql/data");
  });

  it("redirects HTTP and forwards the original HTTPS scheme", () => {
    const nginxService = serviceBlock(compose, "nginx");

    expect(nginxService).toContain(
      "PUBLIC_HOST: ${PUBLIC_HOST:?Set PUBLIC_HOST to the public IP or hostname}",
    );
    expect(nginxService).toContain("NGINX_ENVSUBST_FILTER: ^PUBLIC_HOST$");
    expect(nginx).toContain("server_name ${PUBLIC_HOST};");
    expect(nginx).toContain("return 308 https://${PUBLIC_HOST}$request_uri;");
    expect(nginx).toContain("proxy_set_header X-Forwarded-Proto https;");
  });

  it("does not cache authenticated responses or enable HSTS during rollout", () => {
    expect(nginx).not.toMatch(/\\bproxy_cache(?:_path|_bypass|_valid|_use_stale)?\\b/);
    expect(nginx).not.toMatch(/Strict-Transport-Security/i);
  });

  it("keeps Grafana on the loopback-only tunnel endpoint", () => {
    const nginxService = serviceBlock(compose, "nginx");
    const grafanaService = serviceBlock(observabilityCompose, "grafana");

    expect(nginx).not.toContain("GRAFANA_PROXY_PATH");
    expect(nginx).not.toContain("observability-grafana");
    expect(nginxService).not.toContain("GRAFANA_PROXY_PATH");
    expect(nginxService).not.toContain("observability_proxy");
    expect(compose).not.toContain("kakeibo-observability-proxy");
    expect(grafanaService).toContain("GF_SECURITY_ADMIN_USER: mao.daoquy");
    expect(grafanaService).toContain(
      "GF_SECURITY_ADMIN_PASSWORD: ${GRAFANA_ADMIN_PASSWORD:?Set GRAFANA_ADMIN_PASSWORD}",
    );
    expect(grafanaService).toContain("grafana/grafana:13.1.0");
    expect(grafanaService).toContain(
      "GF_SERVER_ROOT_URL: ${GRAFANA_ROOT_URL:?Set GRAFANA_ROOT_URL to the tunnel origin}",
    );
    expect(grafanaService).toContain('GF_SERVER_SERVE_FROM_SUB_PATH: "false"');
    expect(grafanaService).toContain('GF_SECURITY_COOKIE_SECURE: "false"');
    expect(observabilityCompose).not.toContain("kakeibo-observability-proxy");
    expect(observabilityEnvExample).toContain("GRAFANA_ADMIN_PASSWORD=set-a-strong-password");
    expect(observabilityEnvExample).toContain("GRAFANA_ROOT_URL=http://your-tunnel-host:3001/");
    expect(observabilityEnvExample).toContain("GRAFANA_IMAGE=grafana/grafana:13.1.0");
    expect(grafanaService).toContain("127.0.0.1}:${GRAFANA_PORT:-3001}:3000");
  });

  it("configures Mongo with safe credential-free default URI and explicit authentication parameters", () => {
    const backendService = serviceBlock(compose, "backend");

    expect(backendService).toContain("MONGODB_URI: ${MONGODB_URI:-mongodb://mongo:27017}");
    expect(backendService).not.toMatch(/MONGODB_URI:.*\$\{MONGO_INITDB_ROOT_PASSWORD/);
    expect(backendService).toContain("MONGODB_USER: ${MONGODB_USER:-${MONGO_INITDB_ROOT_USERNAME:-kakeibo}}");
    expect(backendService).toContain("MONGODB_PASSWORD: ${MONGODB_PASSWORD:-${MONGO_INITDB_ROOT_PASSWORD}}");
    expect(backendService).toContain("MONGODB_AUTH_SOURCE: ${MONGODB_AUTH_SOURCE:-admin}");
  });

  it("streams receipt BFF requests without trailing-slash 301 redirect loops", () => {
    expect(nginx).toContain("location ~ ^/api/bff/receipts(/|$) {");
    expect(nginx).not.toContain("location ^~ /api/bff/receipts/");
    expect(nginx).toContain("proxy_request_buffering off;");
    expect(nginx).toContain("proxy_buffering off;");
  });
});
