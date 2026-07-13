# IP HTTPS and VM Compose Layout Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Serve Kakeibo at the runtime `https://${PUBLIC_HOST}` origin and move all production Compose runtime configuration under `/opt/kakeibo` without losing observability data.

**Architecture:** Add containerized Nginx to the existing app manifest at `/opt/kakeibo/docker-compose.prod.yml`. Keep observability as a separate Compose project so its existing named volumes remain attached, but deploy its checked-in files to `/opt/kakeibo/observability` instead of running from `/home/opc/dev/kakeibo-app`.

**Tech Stack:** Docker Compose, Nginx Alpine, OpenSSL, Next.js BFF, Vitest, GitHub Actions.

## Global Constraints

- Public origin: `https://${PUBLIC_HOST}`.
- Certificate SAN: the public IP supplied at deployment time.
- No private key, CA key, token, password, or application secret is committed or printed.
- Nginx does not cache HTML, BFF, authentication, or API responses.
- Do not enable HSTS during the private-certificate rollout.
- Preserve all existing app and `kakeibo-observability_*` volumes.
- Keep the checked-in runtime manifests `docker-compose.prod.yml` and `deploy/observability/docker-compose.yml`.

---

### Task 1: Add a failing production deployment audit

**Files:**
- Create: `frontend/src/__tests__/production-deployment-audit.test.ts`

**Interfaces:**
- Consumes: `docker-compose.prod.yml` and `deploy/nginx/default.conf.template`.
- Produces: regression checks for HTTPS topology and cache/security boundaries.

- [ ] Write tests that require an `nginx` service publishing `80:80` and `443:443`, require frontend to use `expose: 3000` without `ports: 3000:3000`, require a read-only `./runtime/tls` mount, require the exact HTTP-to-HTTPS redirect, require `X-Forwarded-Proto https`, and reject `proxy_cache` and HSTS.
- [ ] Run `cd frontend && npm test -- src/__tests__/production-deployment-audit.test.ts`.
- [ ] Confirm RED: the test fails because `deploy/nginx/default.conf.template` and the Nginx service do not exist.

### Task 2: Implement and locally validate the HTTPS gateway

**Files:**
- Create: `deploy/nginx/default.conf.template`
- Create: `deploy/nginx/generate-ip-cert.sh`
- Create: `deploy/nginx/tests/generate-ip-cert.test.sh`
- Modify: `docker-compose.prod.yml`
- Modify: `.gitignore`
- Test: `frontend/src/__tests__/production-deployment-audit.test.ts`

**Interfaces:**
- Nginx consumes `frontend:3000` and `/etc/nginx/tls/server.{crt,key}`.
- Certificate script consumes `<ip> <output-directory>` and produces host-only `ca.key`, `ca.crt`, `server.key`, and `server.crt`.

- [ ] Add `deploy/nginx/default.conf.template` with port 80 redirect to `https://${PUBLIC_HOST}$request_uri`, TLS 1.2/1.3 on 443, 12 MB request limit, forwarded host/client/proto headers, WebSocket upgrade headers, buffering disabled, and no proxy cache or HSTS.
- [ ] Add Nginx to `docker-compose.prod.yml`, publish ports 80/443, mount `./deploy/nginx/default.conf.template` and `./runtime/tls` read-only, and change frontend from public `ports` to internal `expose`.
- [ ] Write the certificate test first; it generates into `mktemp -d`, verifies the configured IP SAN, verifies key mode `0600`, and removes the temporary directory.
- [ ] Confirm the certificate test fails because the generator is missing.
- [ ] Implement the generator with IP validation, RSA 3072, SHA-256, CA constraints, `serverAuth`, IP SAN, non-overwrite protection, key mode `0600`, certificate mode `0644`, and no key output.
- [ ] Ignore `runtime/tls/` and any local generated runtime directory.
- [ ] Run the deployment audit and certificate test; confirm GREEN.
- [ ] Render the production model using dummy required values:

```bash
PUBLIC_HOST=192.0.2.10 APP_ORIGIN=https://192.0.2.10 \
CORS_ALLOWED_ORIGINS=https://192.0.2.10 \
JWT_SECRET=dummy BFF_SHARED_SECRET=dummy \
RECEIPT_OCR_IMAGE_ADAPTER_URL=http://example.invalid \
AWS_ACCESS_KEY_ID=dummy AWS_SECRET_ACCESS_KEY=dummy \
docker compose -f docker-compose.prod.yml config
```

- [ ] Validate Nginx syntax with a temporary generated certificate and the configured Nginx Docker image.

### Task 3: Align CI, docs, and the checked-in deployment contract

**Files:**
- Modify: `.github/workflows/docker-build-check.yml`
- Modify: `deploy/observability/README.md`
- Modify: `docs/en/20_technical/operations/deployment-observability-and-security.md`
- Modify: `docs/vi/20_technical/operations/deployment-observability-and-security.md`
- Modify: `docs/superpowers/specs/2026-07-13-ip-https-and-compose-layout.md`

**Interfaces:**
- CI consumes both checked-in Compose manifests plus Nginx/observability assets.
- Operators deploy both projects from `/opt/kakeibo`.

- [ ] Make infra CI trigger for `docker-compose.prod.yml`, `deploy/nginx/**`, and `deploy/observability/**`.
- [ ] Validate production Compose with dummy required variables, observability Compose with a dummy Grafana password, the Grafana JSON/YAML assets, the certificate test, and Nginx syntax.
- [ ] Document the actual VM layout: `/opt/kakeibo/docker-compose.prod.yml`, `/opt/kakeibo/observability/docker-compose.yml`, `/opt/kakeibo/deploy/nginx`, and `/opt/kakeibo/runtime/tls`.
- [ ] Document the private-CA warning, runtime `APP_ORIGIN`, exact CORS origin, CA installation/bypass behavior, certificate renewal, and rollback.
- [ ] Correct the design spec so observability remains a separate project during this change and all runtime files live below `/opt/kakeibo`.

### Task 4: Verify repository changes before touching production

**Files:**
- Verify all changed files.

**Interfaces:**
- Produces a deployable repository state with no production mutation yet.

- [ ] Run `cd frontend && npm test -- src/__tests__/production-deployment-audit.test.ts src/__tests__/auth-source-audit.test.ts`.
- [ ] Run `cd frontend && npm run lint`.
- [ ] Run `bash deploy/nginx/tests/generate-ip-cert.test.sh`.
- [ ] Run both Compose render checks and Nginx syntax validation.
- [ ] Run `git diff --check` and inspect `git status --short`.
- [ ] Commit the repository implementation with scoped Conventional Commits.

### Task 5: Deploy HTTPS and relocate observability configuration on the VM

**Files on VM:**
- Update: `/opt/kakeibo/docker-compose.prod.yml`
- Copy: `/opt/kakeibo/deploy/nginx/**`
- Generate: `/opt/kakeibo/runtime/tls/**`
- Copy: `/opt/kakeibo/observability/**`
- Update non-secret values only: `/opt/kakeibo/.env`

**Interfaces:**
- App remains Compose project `kakeibo`.
- Observability remains Compose project `kakeibo-observability` with unchanged volumes.

- [ ] Back up the current app manifest, observability config, and `.env` to a root-readable timestamped release directory without printing their contents.
- [ ] Copy and validate new files in a staging directory under `/opt/kakeibo`.
- [ ] Generate the private CA and IP certificate on the VM; verify SAN and permissions without displaying keys.
- [ ] Update only `PUBLIC_HOST`, `APP_ORIGIN=https://<public-host>`, and `CORS_ALLOWED_ORIGINS=https://<public-host>` in `.env`, preserving all secrets and file permissions.
- [ ] Copy observability assets to `/opt/kakeibo/observability`.
- [ ] Stop the old observability project without `--volumes`; start it from `/opt/kakeibo/observability`; confirm the same three named volumes remain attached.
- [ ] Start the updated app project from `/opt/kakeibo`; wait for health checks.
- [ ] Verify port 80 returns 308, port 443 serves the frontend with the IP SAN certificate, port 3000 is no longer public, and Grafana/Loki remain loopback-only.
- [ ] Verify the BFF cookie through login if browser interaction is available; otherwise verify the HTTPS transport and report browser login as the only manual gate.
- [ ] If any gate fails, restore the backed-up manifest and `.env`, restart the previous app/observability definitions, and do not delete any volume.

### Task 6: Final verification and handoff

**Files:**
- Verify repository and VM state.

**Interfaces:**
- Produces evidence for the final completion report.

- [ ] Run the full frontend test suite, lint, and build.
- [ ] Re-run Compose and Nginx validation.
- [ ] Re-check VM containers, health, listeners, HTTP redirect, HTTPS response, certificate SAN, and observability continuity.
- [ ] Provide the user the public HTTPS URL and the safe command to copy `/opt/kakeibo/runtime/tls/ca.crt` for optional device trust.
