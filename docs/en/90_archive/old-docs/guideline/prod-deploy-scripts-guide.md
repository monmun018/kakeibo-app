# Production Deploy Scripts Guide

This guide explains how to use production scripts under `scripts/prod` and how to verify CORS/API environment variables.

## 1) Scripts overview

- `scripts/prod/init-env.sh`
  - Creates `.env.prod` if it does not exist.
  - If `.env.prod` already exists, it keeps current values.
- `scripts/prod/common.sh`
  - Shared compose arguments for `docker-compose.prod.yml`.
- `scripts/prod/up.sh`
  - Calls `init-env.sh`.
  - Starts/recreates containers without rebuilding images.
- `scripts/prod/down.sh`
  - Stops and removes containers for production compose.
- `scripts/prod/rebuild.sh`
  - Calls `init-env.sh`.
  - Rebuilds images from current source (`build --no-cache`) then recreates containers.
- `scripts/prod/restart.sh`
  - `down` then `up` (no build).
- `scripts/prod/status.sh`
  - Shows service status (`docker compose ps`).
- `scripts/prod/logs.sh`
  - Tails logs (`docker compose logs -f --tail ...`), accepts optional service names.
- `receipt-ocr` service in `docker-compose.prod.yml`
  - Runs PaddleOCR in its own container on the VM.
  - Backend calls it over the internal compose network.
  - Do not run this service from the local development compose unless you explicitly want OCR locally.

## 2) Quick deploy flow

Run on server at project root.

Start services (no build):

```bash
cd ~/kakeibo-app
./scripts/prod/up.sh
```

Rebuild images + restart:

```bash
cd ~/kakeibo-app
./scripts/prod/rebuild.sh
```

Rebuild only OCR + backend:

```bash
cd ~/kakeibo-app
./scripts/prod/rebuild.sh receipt-ocr backend
```

Stop services:

```bash
cd ~/kakeibo-app
./scripts/prod/down.sh
```

Show status:

```bash
cd ~/kakeibo-app
./scripts/prod/status.sh
```

Tail logs (all services):

```bash
cd ~/kakeibo-app
./scripts/prod/logs.sh
```

Tail logs (specific service):

```bash
cd ~/kakeibo-app
./scripts/prod/logs.sh backend
```

## 3) Required environment variables

File: `.env.prod`

Minimum required values:

- `POSTGRES_DB` (default `kakeibo`)
- `DB_URL`
- `DB_USER`
- `DB_PASSWORD`
- `JWT_SECRET`
- `NEXT_PUBLIC_API_BASE_URL` (default `/api`)
- `INTERNAL_API_BASE_URL` (default `http://backend:8080`)
- `CORS_ALLOWED_ORIGINS`
- `RECEIPT_OCR_IMAGE_ADAPTER` (use `remote` on VM)
- `RECEIPT_OCR_IMAGE_ADAPTER_URL` (default `http://receipt-ocr:8000/ocr/image`)
- `PADDLEOCR_LANG` (default `japan`)

## 4) Check API proxy and env wiring

### 4.1 Check source config

```bash
cd ~/kakeibo-app
sed -n '1,120p' frontend/next.config.mjs
grep -n "INTERNAL_API_BASE_URL" .env.prod docker-compose.prod.yml frontend/Dockerfile
```

Expected rewrite:

- `source: "/api/:path*"`
- `destination: ${INTERNAL_API_BASE_URL}/:path*`

### 4.2 Check running frontend container env

```bash
docker inspect kakeibo-frontend --format '{{range .Config.Env}}{{println .}}{{end}}' | grep -E 'INTERNAL_API_BASE_URL|NEXT_PUBLIC_API_BASE_URL'
```

Expected:

- `NEXT_PUBLIC_API_BASE_URL=/api`
- `INTERNAL_API_BASE_URL=http://backend:8080`

### 4.3 Check runtime proxy health

```bash
docker exec -it kakeibo-frontend sh -lc "wget -S -O- http://localhost:3000/api/actuator/health 2>/dev/null"
```

Expected response contains `"status":"UP"`.

## 5) Check and update CORS allowed origins

Backend CORS uses `CORS_ALLOWED_ORIGINS` from `.env.prod`.

### 5.1 Show current value

```bash
cd ~/kakeibo-app
grep -n '^CORS_ALLOWED_ORIGINS=' .env.prod
```

### 5.2 Update value

Example for public IP `34.97.22.107`:

```bash
sed -i 's|^CORS_ALLOWED_ORIGINS=.*|CORS_ALLOWED_ORIGINS=http://localhost:3000,http://34.97.22.107:3000|' .env.prod
```

Apply changes:

```bash
./scripts/prod/rebuild.sh
```

## 6) Troubleshooting

### Case A: `Failed to proxy ... ECONNREFUSED`

Backend is not ready yet or restarted.

```bash
docker logs --tail 200 kakeibo-frontend
docker logs --tail 300 kakeibo-backend
```

### Case B: `Invalid CORS request`

Origin is missing from `CORS_ALLOWED_ORIGINS`.

- Add correct browser origin (for example `http://34.97.22.107:3000`) to `.env.prod`.
- Re-run `./scripts/prod/rebuild.sh`.

### Case C: Login returns 400

Infra can still be healthy; this is usually auth payload/credentials issue.

Test via frontend proxy:

```bash
docker exec -it kakeibo-frontend sh -lc \
'wget -S -O- --header="Content-Type: application/json" \
--post-data='\''{"email":"mao@gmail.com","password":"123456"}'\'' \
http://localhost:3000/api/auth/login 2>&1'
```
