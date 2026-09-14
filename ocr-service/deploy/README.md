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

The trained KIE artifact is baked into the container image at build time from `training.train` output
and stored at:

```
artifacts/jp-kie-v1/
```

inside the container (mounted at `/opt/kakeibo/artifacts/jp-kie-v1` by the image entrypoint).

**Do not override the artifact path at runtime unless explicitly swapping to a new artifact.**
The artifact is never auto-downloaded from an external source at container startup.

### Rollback

1. Set `RECEIPT_OCR_PROCESSING_MODE=legacy` in the backend environment and redeploy.
2. Keep the previous artifact backup alongside `artifacts/jp-kie-v1/` in the image until the new
   artifact has passed full acceptance testing (see `docs/30_operations/receipt-ocr-validation/jp-local-acceptance.md`).
3. Do NOT fall back to Gemini/VN/EN extraction silently — if the artifact is unavailable, surface
   the failure as `UNSUPPORTED_LOCALE` or `EXTRACTION_FAILED` and allow manual entry.

