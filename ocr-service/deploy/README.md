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
