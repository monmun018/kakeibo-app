# OCR VM Deploy

This directory contains the standalone deploy assets for the OCR VM.

## Files
- `docker-compose.vm.yml`: Docker Compose file for the OCR-only VM
- `ocr.env.example`: Stable OCR runtime env template

## Expected Runtime
- Fixed internal IP: `10.148.0.4`
- Public app stack calls OCR through:
  - `http://10.148.0.4:8000/ocr/image`

## PoC Sizing
- Recommended VM: `n4-standard-4`
- 4 vCPU / 16 GB RAM
- 50-100 GB SSD

## Basic Flow
1. Copy `ocr.env.example` to `ocr.env` on the OCR VM.
2. Set `RECEIPT_OCR_IMAGE` to the published OCR image tag.
3. Run:

```bash
docker compose --env-file ocr.env -f docker-compose.vm.yml pull
docker compose --env-file ocr.env -f docker-compose.vm.yml up -d
```

## Daily Deploy
- After the VM is bootstrapped, normal OCR deploys should use:

```bash
PYTHONPATH=tools/sre/src python3 -m kakeibo_sre deploy ocr-release --tag <tag>
```

- This command:
  - renders `.release/ocr.release.env`
  - creates `/opt/kakeibo-ocr` if needed
  - syncs `docker-compose.vm.yml`, `ocr.env.example`, and the OCR release env to `/opt/kakeibo-ocr`
  - syncs local `ocr.env` too when `ocr-service/deploy/ocr.env` exists
  - bootstraps `ocr.env` from `ocr.env.example` only when no local `ocr.env` was synced and `ocr.env` does not exist yet
  - runs remote `docker compose pull && up -d`
