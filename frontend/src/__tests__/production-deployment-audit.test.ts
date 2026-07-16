import fs from "node:fs";
import path from "node:path";

import { describe, expect, it } from "vitest";

const repositoryRoot = path.resolve(__dirname, "../../..");
const composePath = path.join(repositoryRoot, "docker-compose.prod.yml");
const nginxPath = path.join(repositoryRoot, "deploy/nginx/default.conf.template");
const observabilityComposePath = path.join(repositoryRoot, "deploy/observability/docker-compose.yml");
const observabilityEnvExamplePath = path.join(repositoryRoot, "deploy/observability/.env.example");

function serviceBlock(compose: string, service: string): string {
  const match = compose.match(new RegExp(`^  ${service}:\\n[\\s\\S]*?(?=^  [a-zA-Z0-9_-]+:\\n|^volumes:\\n|\\Z)`, "m"));
  return match?.[0] ?? "";
}

describe("production HTTPS deployment", () => {
  const compose = fs.readFileSync(composePath, "utf8");
  const nginx = fs.existsSync(nginxPath) ? fs.readFileSync(nginxPath, "utf8") : "";
  const observabilityCompose = fs.readFileSync(observabilityComposePath, "utf8");
  const observabilityEnvExample = fs.readFileSync(observabilityEnvExamplePath, "utf8");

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

  it("mounts host-only TLS material read-only", () => {
    const nginxService = serviceBlock(compose, "nginx");

    expect(nginxService).toContain("./runtime/tls:/etc/nginx/tls:ro");
  });

  it("defaults backend CORS to the exact public HTTPS origin", () => {
    const backendService = serviceBlock(compose, "backend");

    expect(backendService).toContain("CORS_ALLOWED_ORIGINS: ${CORS_ALLOWED_ORIGINS:?Set CORS_ALLOWED_ORIGINS to the exact public frontend origin}");
  });

  it("preserves loopback-only PostgreSQL access for SSH tunnels", () => {
    const databaseService = serviceBlock(compose, "db");

    expect(databaseService).toContain('127.0.0.1:${POSTGRES_PORT:-5432}:5432');
  });

  it("redirects HTTP and forwards the original HTTPS scheme", () => {
    const nginxService = serviceBlock(compose, "nginx");

    expect(nginxService).toContain("PUBLIC_HOST: ${PUBLIC_HOST:?Set PUBLIC_HOST to the public IP or hostname}");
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
    expect(grafanaService).toContain("GF_SECURITY_ADMIN_PASSWORD: ${GRAFANA_ADMIN_PASSWORD:?Set GRAFANA_ADMIN_PASSWORD}");
    expect(grafanaService).toContain("grafana/grafana:13.1.0");
    expect(grafanaService).toContain('GF_SERVER_ROOT_URL: ${GRAFANA_ROOT_URL:?Set GRAFANA_ROOT_URL to the tunnel origin}');
    expect(grafanaService).toContain('GF_SERVER_SERVE_FROM_SUB_PATH: "false"');
    expect(grafanaService).toContain('GF_SECURITY_COOKIE_SECURE: "false"');
    expect(observabilityCompose).not.toContain("kakeibo-observability-proxy");
    expect(observabilityEnvExample).toContain("GRAFANA_ADMIN_PASSWORD=set-a-strong-password");
    expect(observabilityEnvExample).toContain("GRAFANA_ROOT_URL=http://your-tunnel-host:3001/");
    expect(observabilityEnvExample).toContain("GRAFANA_IMAGE=grafana/grafana:13.1.0");
    expect(grafanaService).toContain('127.0.0.1}:${GRAFANA_PORT:-3001}:3000');
  });
});
