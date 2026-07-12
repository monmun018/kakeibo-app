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
- Jenkins is the only supported build and deployment orchestrator.
- `docker-compose.yml`, `docker-compose.prod.yml`, and the OCR VM Compose file remain checked-in runtime manifests consumed by the deployment process.
- Runtime configuration and secrets are supplied through the Jenkins-managed deployment environment; they are not committed to the repository.

## Release Flow
The supported release path is Jenkins-owned artifact publishing and deployment:

1. Jenkins runs the required build and test stages and publishes the selected container images.
2. Jenkins supplies the release environment, including image references and runtime secrets.
3. Jenkins deploys the main application and OCR stacks from the checked-in Compose manifests.
4. The pipeline runs the required smoke checks before promotion is considered complete.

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
- On the OCR VM, `ocr.env` stores only OCR runtime settings.

## Related Documents
- [system-overview.md](../architecture/system-overview.md)
- [document-map.md](../../00_overview/document-map.md)
