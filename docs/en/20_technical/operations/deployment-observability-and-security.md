# Deployment, Observability, And Security

## Purpose
- Consolidate operational and platform-oriented guidance from the old architecture set.

## Scope
- Deployment model
- CI/CD summary
- Security posture
- Observability summary
- Production tooling guidance

## Deployment Model
- Separate frontend and backend deployables
- Spring Boot backend artifact/container
- Next.js frontend artifact
- PostgreSQL as the primary data store and Redis 7 as the production BFF session store
- Current PoC runtime is split into:
  - one main app VM running `frontend`, `backend`, `db`, `rabbitmq`, and `redis` via Docker Compose
  - one OCR VM running only `receipt-ocr`
- OCR calls use the fixed internal endpoint `http://10.148.0.4:8000/ocr/image`
- Production deploy flow is artifact-first:
  1. Jenkins builds and publishes container images
  2. VM release env files point at the image refs to run
  3. Jenkins deploys the selected images with the checked-in Compose runtime manifests

## CI/CD Summary
- Build and test backend/frontend
- Build deployable artifacts
- Deploy to staging
- Run smoke or E2E checks
- Promote to production with controlled rollout

## Security Summary
- Spring remains the credential, JWT, authorization, and business-API authority. Next.js is the public BFF: browser opaque cookie -> Next BFF/Redis session -> private Bearer request -> Spring.
- JWT access and refresh tokens are server-only. They must not be placed in browser storage, auth responses, `NEXT_PUBLIC_*` variables, Docker build arguments, or image environment layers.
- Google Sign-In can be enabled by configuring both `GOOGLE_CLIENT_ID` for backend token verification and `NEXT_PUBLIC_GOOGLE_CLIENT_ID` for the frontend button.
- The Google OAuth web app must include the frontend origin in Authorized JavaScript Origins; popup sign-in still exchanges into the app's own JWT pair before protected API calls.
- Input validation and authorization in backend
- Env-based secret handling locally, managed secret storage in cloud environments
- TLS and managed infrastructure hardening in deployed environments
- CSRF protection requires an exact `Origin` match to `APP_ORIGIN` for mutations. Keep Spring private to the Compose network so browsers cannot bypass the BFF.

## Session Operations
- Production requires healthy Redis, `SESSION_STORE_DRIVER=redis`, `REDIS_URL`, the exact public `APP_ORIGIN`, and the same strong `BFF_SHARED_SECRET` in frontend and backend. There is deliberately no production default for the shared secret.
- Redis persistence uses append-only storage on the `redis_data` volume. The frontend starts only after Redis is healthy; backend startup is independent because Spring does not consume Redis.
- `ACCESS_TOKEN_REFRESH_SKEW_SECONDS`, `BACKEND_REQUEST_TIMEOUT_MS`, and `REFRESH_REQUEST_TIMEOUT_MS` are runtime settings owned by deployment, with Compose defaults of 60, 10000, and 10000 respectively. The distributed refresh-lock lease is derived centrally as `REFRESH_REQUEST_TIMEOUT_MS + 1000 ms`; the extra second is a safety margin for scheduling, Redis, and cleanup latency.
- Rotate `BFF_SHARED_SECRET` as one coordinated backend/frontend release. Existing sessions may fail token exchange during a mismatched rollout, so drain or replace both services together and require login again if necessary.
- `401` means the browser session is absent or no longer valid: expire the cookie and redirect once. `503` means Redis, Spring, or refresh infrastructure is unavailable: show recoverable in-page status and do not log the user out.
- Health gates must verify Redis `PING`, frontend readiness, and backend health before promotion. Alert on Redis persistence/capacity, BFF `503` rates, refresh failures, and repeated `401` redirects.
- Cutover order is Redis, compatible Spring backend, then BFF frontend. Legacy browser JWTs are not migrated; every user signs in once after cutover.

## Refresh Rotation Maintenance Release

- Production requires backend-only `AUTH_TOKEN_ENCRYPTION_KEY` containing exactly 32 random bytes encoded as base64 and `AUTH_TOKEN_ENCRYPTION_KEY_VERSION` (initially `v1`). Store both as Jenkins-managed runtime secrets; never use `NEXT_PUBLIC_*`, a Docker build argument, image ENV, logs, shell history, or the repository.
- Prefer generating the value directly in the managed secret store. If an operator must use OpenSSL, redirect `openssl rand -base64 32` directly into a mode-`600` staging file with `umask 077`, import it as a Jenkins secret-text credential without displaying it, and securely remove the staging file. Do not copy the value through the terminal or clipboard.
- Before the maintenance window, back up PostgreSQL with a verified `pg_dump` and snapshot the persistent Redis AOF/`redis_data` volume. Confirm both backups can be restored and record the image digests and the pre-migration database version.
- This release is a maintenance deployment, not a rolling deployment. Close public traffic, stop the old BFF/frontend refresh writer, and stop the old backend before applying Flyway V29 from the approved new artifact. Never let the old backend write to the migrated schema.
- After V29 succeeds, start only the new backend and require database migration plus backend health to pass. Then start the new BFF/frontend, verify Redis health, and run smoke checks for login, protected reload, one refresh, exact retry of the same rotation request, concurrent refresh, logout, and a second device remaining signed in after the first device family is revoked. Reopen Nginx/public traffic only after every gate passes.
- Rollback to the old images is supported only before V29 starts. After schema migration, do not start the old backend; keep traffic closed and roll forward with a corrected new backend or restore both PostgreSQL and Redis from the coordinated pre-release backups.
- To rotate the encryption key, first enter maintenance and stop every refresh writer. Wait at least the full 120-second encrypted replay TTL so no row still requires the old key, then replace the key, increment `AUTH_TOKEN_ENCRYPTION_KEY_VERSION`, start the backend and BFF in the order above, and repeat the smoke checks.

### Authentication Throttling

Login and registration throttling is process-local. Each backend instance keeps independent 10-minute counters, so a multi-instance deployment permits the configured allowance per instance and a request routed to another instance can enter a fresh bucket. This release does not provide cluster-wide enforcement; use a shared limiter store in a separate hardening change when aggregate limits are required.

Production registration client throttling depends on Nginx being the only public web entry point. The production Compose file exposes frontend port 3000 only to the internal network, while Nginx publishes ports 80/443 and overwrites `X-Real-IP` with `$remote_addr`. If that trusted header is missing, the BFF logs a PII-free warning and uses the shared `unknown` bucket; 20 unresolved registration attempts in 10 minutes can therefore throttle unrelated unresolved clients on that backend instance. Treat this warning as an ingress configuration fault and verify that port 3000 has not been published publicly.

## Observability Summary
- Grafana reads metrics from Prometheus and logs from Loki.
- Prometheus scrapes a host-aware node_exporter container for VM CPU, memory,
  load, pressure, filesystem, disk, network, and uptime metrics.
- Prometheus scrapes the private Spring `/actuator/prometheus` endpoint for
  HTTP histograms, JVM/process metrics, and Kakeibo business metrics.
- Alloy continues forwarding Docker logs to Loki; backend JSON queries select
  `container="kakeibo-backend"` before using the JSON parser.
- `Kakeibo VM / Node Exporter` and `Kakeibo Backend` are provisioned dashboards.
- Prometheus retention is bounded by `15d` and `5GB`; Loki retention is `336h`.
- Grafana is tunnel-only, Prometheus is loopback-only, and node_exporter listens
  only on the dedicated `172.30.0.1:9100` metrics bridge gateway.
- cAdvisor, Alertmanager, outbound notifications, and tracing are not part of
  this basic production stack.

## Production Tooling
- Jenkins is the only supported build and deployment orchestrator.
- `docker-compose.yml`, `docker-compose.prod.yml`, and the OCR VM Compose file remain checked-in runtime manifests consumed by the deployment process.
- Runtime configuration and secrets are supplied through the Jenkins-managed deployment environment; they are not committed to the repository.

## Main VM HTTPS And Runtime Layout
- The public application endpoint is `https://${PUBLIC_HOST}`; Nginx in the app Compose project redirects port 80 to 443 and proxies to the internal-only frontend service on port 3000.
- Production must set `PUBLIC_HOST` to the public IP, then set `APP_ORIGIN=https://<public-host>` and `CORS_ALLOWED_ORIGINS=https://<public-host>` exactly. Do not include the old `:3000` HTTP origin.
- The IP certificate is signed by a private OpenSSL CA. Browsers show a trust warning until `/opt/kakeibo/runtime/tls/ca.crt` is installed as a trusted CA; bypassing the warning is acceptable only for controlled testing.
- Nginx terminates TLS and forwards the original scheme. It does not cache HTML, BFF, authentication, or API responses, and HSTS stays disabled during the private-CA rollout.
- All main-VM runtime configuration lives below `/opt/kakeibo`: the app manifest is `/opt/kakeibo/docker-compose.prod.yml`, Nginx assets are under `/opt/kakeibo/deploy/nginx`, certificates are under `/opt/kakeibo/runtime/tls`, and observability is deployed from `/opt/kakeibo/observability`.
- The app and observability remain separate Compose projects to retain their existing project names and persistent volumes. Never use `docker compose down --volumes` during relocation or rollback.
- Regenerate an expired certificate with `sudo /opt/kakeibo/deploy/nginx/generate-ip-cert.sh "$PUBLIC_HOST" /opt/kakeibo/runtime/tls` only after moving the previous TLS directory aside, then validate with `nginx -t` and recreate only the Nginx service.

## Release Flow
The supported release path is Jenkins-owned artifact publishing and deployment:

1. Jenkins runs the required build and test stages and publishes the selected container images.
2. Jenkins supplies the release environment, including image references and runtime secrets.
3. Jenkins deploys the main application and OCR stacks from the checked-in Compose manifests.
4. The pipeline runs the required smoke checks before promotion is considered complete.
5. Jenkins records login/cookie, protected-route reload, backend-outage `503`, deleted-session `401`, concurrent refresh, and cross-origin mutation `403` smoke evidence. These checks are not replaced by local source tests.

## PoC Infrastructure
- Main app VM:
  - recommended machine type: `e2-standard-4`
  - 4 vCPU / 16 GB RAM
  - 80-100 GB SSD
- OCR VM:
  - recommended machine type: `n4-standard-4`
  - 4 vCPU / 16 GB RAM
  - 50-100 GB SSD
- Main app compose source: [docker-compose.prod.yml](../../../docker-compose.prod.yml)
- OCR VM compose source: [docker-compose.vm.yml](../../../ocr-service/deploy/docker-compose.vm.yml)
- OCR VM env template: [ocr.env.example](../../../ocr-service/deploy/ocr.env.example)

## Environment Split
- `.env.prod` stores stable runtime settings and secrets.
- The VM release env stores mutable image refs such as `BACKEND_IMAGE`, `FRONTEND_IMAGE`, and `RECEIPT_OCR_IMAGE`.
- Jenkins is the source of published images and owns deployment of those images.
- On the main app VM, `.env.prod` also stores the fixed OCR endpoint `http://10.148.0.4:8000/ocr/image`.
- When Google Sign-In is enabled, `.env.prod` should also carry matching `GOOGLE_CLIENT_ID` and `NEXT_PUBLIC_GOOGLE_CLIENT_ID` values.
- The Jenkins-managed runtime environment also supplies `APP_ORIGIN`, `BFF_SHARED_SECRET`, `REDIS_URL`, refresh skew, and request timeouts. Secrets remain runtime-only; Jenkins does not bake them into frontend images.
- On the OCR VM, `ocr.env` stores only OCR runtime settings.

## Related Documents
- [system-overview.md](../architecture/system-overview.md)
- [document-map.md](../../00_overview/document-map.md)
