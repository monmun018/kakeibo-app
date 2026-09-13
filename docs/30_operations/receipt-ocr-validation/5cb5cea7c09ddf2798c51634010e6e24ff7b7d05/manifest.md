# Receipt OCR acceptance manifest

- Source SHA: `5cb5cea7c09ddf2798c51634010e6e24ff7b7d05`
- Started (UTC): `2026-09-13T02:20:12Z`
- Finished (UTC): `2026-09-13T02:20:14Z`
- Result: **PASS**
- Browser report: `frontend/artifacts/receipt-ocr/playwright-report`
- Test traces/screenshots: `frontend/artifacts/receipt-ocr/test-results`
- Base URL: `http://192.168.1.9:3100`
- Fixture receipt: `981f2b3c-0734-4469-9d47-59b3797f1f8a`

The fixture ID and auth state must point to a receipt processed by the current source SHA. A
missing fixture runs the browser shell check only; it does not prove an OCR worker execution.
