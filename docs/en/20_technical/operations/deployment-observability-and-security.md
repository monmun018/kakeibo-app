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
- PostgreSQL as the primary business data store and Redis 7 as the Next.js web-session store
- Current PoC runtime is split into:
  - one main app VM running `frontend`, `backend`, `db`, `rabbitmq`, and `redis` via Docker Compose
  - one OCR VM running only `receipt-ocr`
- OCR calls use the fixed internal endpoint `http://10.148.0.4:8000/ocr/image`
- Production deploy flow is artifact-first:
  1. GitHub Actions builds and publishes container images to GHCR/GitHub Packages
  2. VM release env files point at the image refs to run
  3. The deploy tool pulls and restarts the VM stacks without rebuilding from source

## CI/CD Summary
- Build and test backend/frontend
- Build deployable artifacts
- Deploy to staging
- Run smoke or E2E checks
- Promote to production with controlled rollout

## Security Summary
- Spring-owned JWT authentication behind a Next.js BFF; browsers receive only an opaque `__Host-kakeibo_session` cookie
- Redis session keys contain only a SHA-256 hash of the opaque ID and expire no later than the refresh token.
- Production requires `BFF_SHARED_SECRET`, `APP_ORIGIN`, `REDIS_URL`, and `SESSION_STORE_DRIVER=redis`; the BFF secret must never use a `NEXT_PUBLIC_*` name or Docker build argument.
- Google Sign-In can be enabled by configuring both `GOOGLE_CLIENT_ID` for backend token verification and `NEXT_PUBLIC_GOOGLE_CLIENT_ID` for the frontend button.
- The Google OAuth web app must include the frontend origin in Authorized JavaScript Origins; popup sign-in still exchanges into the app's own JWT pair before protected API calls.
- Input validation and authorization in backend
- Env-based secret handling locally, managed secret storage in cloud environments
- TLS and managed infrastructure hardening in deployed environments

## Observability Summary
- Structured JSON logs
- Health/info/prometheus endpoints
- Metrics for requests, errors, latency, and business signals
- Alerts and deeper tracing remain areas for continued hardening

## Production Tooling
- Canonical operations tooling now lives under `tools/`.
- Main CLI surfaces:
  - `python3 -m kakeibo_ops deploy bootstrap-vm`
  - `python3 -m kakeibo_ops deploy update-vm --scope all`
  - `python3 -m kakeibo_ops deploy update-vm --scope ocr-only`
  - `python3 -m kakeibo_ops deploy ui`
- `scripts/` has been removed. `tools/` is the only supported operational entrypoint.
- Image build/publish is handled by GitHub Actions, not the VM deploy tool.

## Release Flow
The recommended path is now GitHub Actions artifact publishing plus VM pull/restart:

1. GitHub Actions publishes container images to GHCR/GitHub Packages.
2. Confirm the VM release env files point at the image tags to run.
3. Start the local Deploy UI:

```bash
PYTHONPATH=tools/src python3 -m kakeibo_ops deploy ui
```

Deploy UI flow:
1. Select Update VM scope: `ALL` or `OCR only`.
2. Run dry-run first.
3. Run the selected operation against the target VM.

Manual fallback remains available:

1. Bootstrap each VM once:

```bash
export REMOTE_USER=gcp-vm
export SSH_KEY=~/.ssh/dev_env

export REMOTE_HOST=<vm-public-ip>
PYTHONPATH=tools/src python3 -m kakeibo_ops deploy bootstrap-vm
```

2. Update the main VM with `python3 -m kakeibo_ops deploy update-vm --scope all --remote-dir /opt/kakeibo`.
3. Update OCR only with `python3 -m kakeibo_ops deploy update-vm --scope ocr-only --remote-dir /opt/kakeibo-ocr`.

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
- GitHub Actions is the source of published images; the VM deploy path pulls from GHCR.
- On the main app VM, `.env.prod` also stores the fixed OCR endpoint `http://10.148.0.4:8000/ocr/image`.
- When Google Sign-In is enabled, `.env.prod` should also carry matching `GOOGLE_CLIENT_ID` and `NEXT_PUBLIC_GOOGLE_CLIENT_ID` values.
- `.env.prod` must provide a strong shared `BFF_SHARED_SECRET` to both frontend and backend plus the public `APP_ORIGIN`; Redis defaults to the private Compose address `redis://redis:6379`.
- On the OCR VM, `ocr.env` stores only OCR runtime settings.

## Need Confirmation
- Whether VM release env updates should eventually be managed by a separate GitHub Actions workflow or remain manual.

## Related Documents
- [system-overview.md](../architecture/system-overview.md)
- [document-map.md](../../00_overview/document-map.md)
