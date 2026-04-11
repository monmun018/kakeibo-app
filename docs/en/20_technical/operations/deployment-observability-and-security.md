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
- PostgreSQL as the primary data store
- Current PoC runtime is split into:
  - one main app VM running `frontend`, `backend`, `db`, and `rabbitmq` via Docker Compose
  - one OCR VM running only `receipt-ocr`
- OCR calls use the fixed internal endpoint `http://10.148.0.4:8000/ocr/image`
- Production deploy flow is artifact-first:
  1. Build images locally
  2. Push them to an OCI-compatible registry
  3. Generate a release env file with immutable image refs
  4. Sync only deploy assets to the target VM
  5. Pull and start on the VM without rebuilding from source

## CI/CD Summary
- Build and test backend/frontend
- Build deployable artifacts
- Deploy to staging
- Run smoke or E2E checks
- Promote to production with controlled rollout

## Security Summary
- JWT-based auth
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
  - `python3 -m kakeibo_ops env init`
  - `python3 -m kakeibo_ops compose up|down|restart|rebuild|status|logs`
  - `python3 -m kakeibo_ops image build|push|publish`
  - `python3 -m kakeibo_ops deploy release --config tools/deploy.targets.yaml`
  - `python3 -m kakeibo_ops deploy bootstrap-vm`
  - `python3 -m kakeibo_ops release write-env`
  - `python3 -m kakeibo_ops deploy ocr-release`
  - `python3 -m kakeibo_ops deploy ocr-sync-assets`
  - `python3 -m kakeibo_ops deploy ocr-pull-up`
  - `python3 -m kakeibo_ops deploy main-release`
  - `python3 -m kakeibo_ops deploy sync-assets`
  - `python3 -m kakeibo_ops deploy pull-up`
  - `python3 -m kakeibo_ops deploy sync-src`
  - `python3 -m kakeibo_ops service install-systemd`
  - `python3 -m kakeibo_ops health check`
  - `python3 -m kakeibo_ops ocr ping`
- `scripts/` has been removed. `tools/` is the only supported operational entrypoint.
- `compose rebuild` remains available for local or maintenance scenarios, but it is not the recommended production path.

## Release Flow
The recommended path is now one-shot YAML-driven release:

1. Update `tools/deploy.targets.yaml` with `oci`, `main`, and `ocr` settings.
2. Run:

```bash
PYTHONPATH=tools/src python3 -m kakeibo_ops deploy release --config tools/deploy.targets.yaml
```

One-shot release flow:
1. Resolve the release tag.
2. Publish images.
3. Bootstrap the OCR VM if needed.
4. Deploy OCR.
5. Bootstrap the main VM if needed.
6. Deploy the main app stack.

Manual fallback remains available:

1. Bootstrap each VM once:

```bash
export REMOTE_USER=gcp-vm
export SSH_KEY=~/.ssh/dev_env

export REMOTE_HOST=<vm-public-ip>
PYTHONPATH=tools/src python3 -m kakeibo_ops deploy bootstrap-vm
```

2. Choose a release tag:

```bash
export TAG=$(git rev-parse --short HEAD)
```

3. Run `python3 -m kakeibo_ops image publish --tag <tag>`.
4. Run `python3 -m kakeibo_ops deploy ocr-release --tag <tag>`.
5. Run `python3 -m kakeibo_ops deploy main-release --tag <tag> --remote-dir /opt/kakeibo`.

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
- The generated release env stores mutable image refs such as `BACKEND_IMAGE`, `FRONTEND_IMAGE`, and `RECEIPT_OCR_IMAGE`.
- The local repository `.env.prod` is the source of truth for stable main app runtime config; `deploy main-release` syncs it to the VM on each release.
- During main app deploy, the staged `.env.prod` is normalized so `HOST_IP` matches `REMOTE_HOST`, and `CORS_ALLOWED_ORIGINS` is rebuilt from that `HOST_IP`.
- On the main app VM, `.env.prod` also stores the fixed OCR endpoint `http://10.148.0.4:8000/ocr/image`.
- When Google Sign-In is enabled, `.env.prod` should also carry matching `GOOGLE_CLIENT_ID` and `NEXT_PUBLIC_GOOGLE_CLIENT_ID` values.
- On the OCR VM, `ocr.env` stores only OCR runtime settings.
- If local `ocr-service/deploy/ocr.env` exists, `deploy ocr-release` syncs it to the OCR VM as the stable OCR runtime config.
- `deploy ocr-release` uses `.release/ocr.release.env` for OCR image tags, creates `/opt/kakeibo-ocr` if missing, and bootstraps `ocr.env` from `ocr.env.example` only as a fallback if no local `ocr.env` is synced and the VM has not been initialized yet.

## Need Confirmation
- Whether the project wants a future CI job to automate `image publish` and `release write-env`.
- Which OCI registry path convention should become the team standard.

## Related Documents
- [system-overview.md](../architecture/system-overview.md)
- [document-map.md](../../00_overview/document-map.md)
