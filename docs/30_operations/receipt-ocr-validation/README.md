# Receipt OCR runtime acceptance

The Playwright runner exercises the receipt inbox through the browser and can verify that a
processed draft returns page anchored evidence with source bounding boxes.

Run it against a running frontend/BFF/backend/storage/worker stack:

```bash
npx playwright install chromium
RECEIPT_OCR_BASE_URL=http://localhost:3000 \
RECEIPT_OCR_AUTH_STATE=/absolute/path/auth.json \
RECEIPT_OCR_RECEIPT_ID=<processed-fixture-id> \
./scripts/receipt-ocr-acceptance.sh
```

The script records the source SHA, environment, result, Playwright report, trace and screenshot
locations under `docs/30_operations/receipt-ocr-validation/<source-sha>/manifest.md`. The fixture
must be processed after the source SHA is checked out; otherwise the manifest is not release
evidence. Without `RECEIPT_OCR_RECEIPT_ID`, only the inbox shell check runs and the result must be
marked partial in review notes.
