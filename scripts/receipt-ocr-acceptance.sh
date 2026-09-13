#!/usr/bin/env bash
set -Eeuo pipefail

repo_root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
source_sha="$(git -C "$repo_root" rev-parse HEAD)"
artifact_dir="${RECEIPT_OCR_ARTIFACT_DIR:-$repo_root/docs/30_operations/receipt-ocr-validation/$source_sha}"
mkdir -p "$artifact_dir"

if [[ -z "${RECEIPT_OCR_AUTH_STATE:-}" && -f "$repo_root/auth.json" ]]; then
  export RECEIPT_OCR_AUTH_STATE="$repo_root/auth.json"
fi

status="PASS"
started_at="$(date -u +%Y-%m-%dT%H:%M:%SZ)"
if ! (
  cd "$repo_root/frontend"
  npm run test:e2e
); then
  status="FAIL"
fi
if [[ -z "${RECEIPT_OCR_RECEIPT_ID:-}" && "$status" == "PASS" ]]; then
  status="PARTIAL"
fi
finished_at="$(date -u +%Y-%m-%dT%H:%M:%SZ)"

cat > "$artifact_dir/manifest.md" <<EOF
# Receipt OCR acceptance manifest

- Source SHA: \`$source_sha\`
- Started (UTC): \`$started_at\`
- Finished (UTC): \`$finished_at\`
- Result: **$status**
- Browser report: \`frontend/artifacts/receipt-ocr/playwright-report\`
- Test traces/screenshots: \`frontend/artifacts/receipt-ocr/test-results\`
- Base URL: \`${RECEIPT_OCR_BASE_URL:-http://localhost:3000}\`
- Fixture receipt: \`${RECEIPT_OCR_RECEIPT_ID:-not supplied}\`

The fixture ID and auth state must point to a receipt processed by the current source SHA. A
missing fixture runs the browser shell check only; it does not prove an OCR worker execution.
EOF

if [[ "$status" != "PASS" ]]; then
  exit 1
fi
