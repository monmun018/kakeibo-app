# Receipt OCR acceptance manifest

- Source SHA: `255d688deb8e47de6c5046fbde8ecc49a0d9dbc6`
- Started (UTC): `2026-09-12T15:19:42Z`
- Finished (UTC): `2026-09-12T15:19:44Z`
- Result: **PASS**
- Browser report: `frontend/artifacts/receipt-ocr/playwright-report`
- Test traces/screenshots: `frontend/artifacts/receipt-ocr/test-results`
- Base URL: `http://192.168.1.9:3100`
- Fixture receipt: `981f2b3c-0734-4469-9d47-59b3797f1f8a`

The fixture ID and auth state must point to a receipt processed by the current source SHA. A
missing fixture runs the browser shell check only; it does not prove an OCR worker execution.
