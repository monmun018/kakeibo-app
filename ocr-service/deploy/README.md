# OCR Lambda Deploy

This directory contains the stable runtime environment template for the OCR Lambda container image.

## Files
- `ocr.env.example`: OCR Lambda runtime env template

## Expected Runtime
- AWS Lambda container image
- Base image: `public.ecr.aws/lambda/python:3.12`
- Architecture: `x86_64`
- Invocation: Function URL or API Gateway HTTP API
- Public app stack calls OCR through:
  - `https://<lambda-endpoint>/ocr/image`

## Image Build

Build a single-architecture Lambda image and disable provenance metadata:

```bash
docker buildx build \
  --platform linux/amd64 \
  --provenance=false \
  -t <aws-account-id>.dkr.ecr.<region>.amazonaws.com/kakeibo-receipt-ocr:<tag> \
  -f ocr-service/Dockerfile \
  ocr-service
```

The Dockerfile pre-downloads PaddleOCR detection and recognition models into `/opt/kakeibo/.paddlex/official_models`.

The GHCR publish workflow builds two OCR variants:
- `receipt-ocr:<tag>-lambda` from `ocr-service/Dockerfile` for AWS Lambda.
- `receipt-ocr:<tag>-arm` from `ocr-service/Dockerfile.arm` for self-hosted ARM Compose deployments.

## Lambda Configuration

- Package type: container image
- Architecture: `x86_64`
- Handler: provided by image `CMD`, `app.main.handler`
- Writable storage: `/tmp`
- Recommended memory: start from 4096 MB and tune from CloudWatch duration/memory metrics.
- Backend must set `RECEIPT_OCR_IMAGE_ADAPTER=lambda` and `RECEIPT_OCR_IMAGE_ADAPTER_URL` to the Lambda `/ocr/image` URL.
- Backend uploads Lambda OCR images to S3 and sends a JSON S3 reference to `/ocr/image`; configure `RECEIPT_OCR_LAMBDA_S3_BUCKET`, `RECEIPT_OCR_LAMBDA_S3_REGION`, and optional `RECEIPT_OCR_LAMBDA_S3_PREFIX`.
- Backend runtime IAM needs `s3:PutObject` and `s3:DeleteObject` on the staging prefix. Lambda runtime IAM needs `s3:GetObject` on the same prefix.

## JP KIE Local Mode (jp-receipt-v1)

This mode runs structured Key Information Extraction (KIE) for Japanese receipts directly on the
self-hosted OCR service, bypassing the Gemini LLM path.

### Activating JP Local Mode

1. Point the Spring backend at this service's `/process` endpoint via the environment variable:

   ```
   RECEIPT_OCR_LOCAL_PROCESS_URL=http://<ocr-service-host>:8000/process
   ```

2. Set the processing mode in the backend environment:

   ```
   RECEIPT_OCR_PROCESSING_MODE=jp-local
   ```

   The default is `legacy` (Gemini-based), so this variable must be explicitly set to switch modes.

3. Optionally set the profile:

   ```
   RECEIPT_OCR_PROFILE=jp-receipt-v1
   ```

### Artifact Location

The standard images contain the OCR application and Paddle weights, **not** the trained KIE
bundle. Prepare and verify the output of `training.train` separately. The directory must contain
`artifact_manifest.json` and all three `model_*.cbm` files with matching checksums.

Use the JP-local overlay with an existing absolute bundle directory on the Docker host:

```
export JP_KIE_ARTIFACT_HOST_DIR=/srv/kakeibo/models/jp-kie-v1
docker compose -f docker-compose.prod.yml -f docker-compose.jp-local.yml --profile ocr config --quiet
docker compose -f docker-compose.prod.yml -f docker-compose.jp-local.yml --profile ocr up -d
```

For development, replace `docker-compose.prod.yml` with `docker-compose.yml`. Supply the normal
application secrets/configuration as usual; the overlay does not supply credentials. These are
deployment instructions, not a statement that an artifact has been trained or accepted.

The overlay enables `jp-local` in the backend, routes it to `http://receipt-ocr:8000/process`,
and bind-mounts the bundle read-only at `/opt/kakeibo/artifacts/jp-kie-v1`. It sets
`JP_KIE_ARTIFACT_DIR` to that container path. Missing source directories are not silently created.
In JP-local mode `/health` returns 503 when the model is unavailable; legacy OCR health is unchanged.
For a standalone process, set `JP_KIE_ARTIFACT_DIR` to its visible bundle directory and
`RECEIPT_OCR_PROCESSING_MODE=jp-local` to enable the readiness gate. The artifact is never
auto-downloaded at startup. Choose a versioned directory; do not mutate a live bundle in place.

### Rollback

1. Point `JP_KIE_ARTIFACT_HOST_DIR` at the previous verified bundle and recreate the OCR service.
2. Keep the previous versioned bundle until acceptance is complete (see
   `docs/30_operations/receipt-ocr-validation/jp-local-acceptance.md`).
3. If there is no verified bundle, disable extraction and allow manual entry. A model failure is
   `FAILED`, not `UNSUPPORTED_LOCALE`; never switch to Gemini/VN/EN silently. Returning to legacy
   is a separate explicit operational choice: omit the JP-local overlay and configure the legacy
   provider deliberately rather than changing only an environment variable overridden by the overlay.
