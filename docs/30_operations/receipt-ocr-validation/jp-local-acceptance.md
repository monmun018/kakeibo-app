# JP Local OCR — Acceptance & Rollout Runbook

## Overview

This runbook covers the acceptance testing, rollout gating, and rollback procedure for the
**JP KIE local mode** (`jp-local`) of the receipt OCR pipeline. In this mode the Spring backend
delegates extraction to the FastAPI OCR service (`ocr-service`) running on mun-pc, which uses a
trained KIE artifact stored at `artifacts/jp-kie-v1/` inside the container.

---

## 1. Environment Setup

### 1.1 Prerequisites

| Component | Requirement |
|-----------|-------------|
| Spring backend | `RECEIPT_OCR_PROCESSING_MODE=jp-local` set in environment |
| OCR service | Running on host, accessible at `RECEIPT_OCR_LOCAL_PROCESS_URL` |
| KIE artifact | Baked into OCR container image at `artifacts/jp-kie-v1/` |
| Test images | At least one JP receipt image and one VN/EN receipt image |

### 1.2 Activate JP Local Mode

Set the following environment variables on the Spring backend before starting acceptance:

```bash
# Required to switch to JP local extraction
RECEIPT_OCR_PROCESSING_MODE=jp-local

# URL of the local OCR service /process endpoint
RECEIPT_OCR_LOCAL_PROCESS_URL=http://localhost:8000/process

# Timeout for the local call (seconds)
RECEIPT_OCR_LOCAL_PROCESS_TIMEOUT_SECONDS=45

# Profile used for KIE extraction
RECEIPT_OCR_PROFILE=jp-receipt-v1
```

For docker-compose local development:

```bash
RECEIPT_OCR_PROCESSING_MODE=jp-local \
RECEIPT_OCR_LOCAL_PROCESS_URL=http://receipt-ocr:8000/process \
docker compose up backend receipt-ocr
```

### 1.3 Verify OCR Service Capabilities Endpoint

```bash
curl http://localhost:8000/capabilities | jq .
```

Expected response includes `"jp-receipt-v1"` in the `profiles` list and `"ja"` in `supportedLocales`.

---

## 2. Manual Acceptance Test Checklist

### 2.1 Happy Path — Japanese Receipt

- [ ] Upload a clear single-page Japanese receipt image (convenience store or supermarket).
- [ ] Verify the draft is created with `receiptStatus = REVIEW_READY`.
- [ ] Open the receipt detail / review form.
- [ ] **Merchant name**: check extracted value matches the receipt.
- [ ] **Date**: verify `transactionDate` is correctly extracted (YYYY-MM-DD).
- [ ] **Total amount**: verify `totalAmount` matches the printed total.
- [ ] **Currency**: verify `currency = JPY`. If `NEEDS_REVIEW` warning is present but no `evidence` item covers `currency`, the inline note "Currency set to JPY by default — confirm if correct" must appear.
- [ ] Confirm the receipt to create a transaction. Verify no duplicate confirmation is possible.

### 2.2 NEEDS_REVIEW Warning

- [ ] Upload a low-contrast or partially obscured JP receipt.
- [ ] Verify `validationWarnings` array includes `NEEDS_REVIEW`.
- [ ] Confirm the amber notice "Low confidence extraction — please verify all fields before confirming." is visible in the review form.
- [ ] Verify all form fields are still editable — the warning is advisory only.

### 2.3 Unsupported Locale — VN/EN Receipt

- [ ] Upload a Vietnamese or English-language receipt.
- [ ] Verify `validationWarnings` array includes `UNSUPPORTED_LOCALE`.
- [ ] In the review form, confirm the distinct amber banner "This receipt is not in a supported format (Japanese only). Please enter the details manually." is visible.
- [ ] **Confirm no retry loop**: verify the UNSUPPORTED_LOCALE case does not offer an automatic re-try button. Manual field entry remains available.
- [ ] Verify the JP-only info banner at the top of the Receipt Inbox is visible (or has been dismissed and stays dismissed across page reloads via localStorage).

### 2.4 Multi-page Receipt

- [ ] Upload a two-page receipt (if test fixture available).
- [ ] Verify `validationWarnings` includes `MULTI_PAGE_UNSUPPORTED`.
- [ ] In the review form, confirm the notice "Multi-page receipts are not supported (page 1 only was processed)." is visible.
- [ ] Verify only page 1 data is reflected in the draft fields.

### 2.5 Negative Suite — Latin-Brand JP Receipt

- [ ] Upload a Japanese receipt that includes Latin-script brand names (e.g. FamilyMart, Starbucks, AEON).
- [ ] Verify merchant name extraction includes the brand correctly (or is flagged with `NEEDS_REVIEW` if confidence is low).
- [ ] Verify the receipt does NOT produce an `UNSUPPORTED_LOCALE` warning (it is still a JP locale receipt).

---

## 3. Concurrency & Cold Start Checklist

- [ ] Cold start: restart the OCR container and immediately upload a JP receipt. Measure end-to-end time from upload to `REVIEW_READY`. **SLO target: < 5 seconds** on mun-pc for a single-page JP image (excluding cold-start container initialization > 30s).
- [ ] Concurrent uploads: upload 2–3 JP receipts simultaneously. Verify all complete successfully and no request is dropped or returns a 500/timeout.
- [ ] Memory check: after processing 10 consecutive receipts, confirm OCR service memory usage has not grown unboundedly (`docker stats kakeibo-receipt-ocr`).
- [ ] Queue timeout: simulate a slow image by uploading a very large file; verify the backend receives a timeout error and surfaces it as `FAILED` status, not a silent hang.

---

## 4. Rollout Gate

Before promoting JP local mode to all users:

| Metric | Baseline (legacy mode) | Gate threshold |
|--------|----------------------|----------------|
| Manual edit rate (any field edited after OCR) | Measure from existing data | Must not exceed baseline + 10 pp |
| NEEDS_REVIEW rate (% of JP receipts) | N/A (new) | Investigate if > 40% |
| Timeout rate (% of calls exceeding 45s) | < 1% | Must remain < 1% |
| UNSUPPORTED_LOCALE rate for JP receipts | 0% expected | Must remain 0% |
| Drift by artifact version | Log artifact digest at build time | Alert if digest changes without intentional rebuild |

Comparison period: minimum 50 JP receipt uploads or 7 days of shadow traffic, whichever comes first.

---

## 5. Rollback Procedure

If the JP local extraction causes regressions:

1. **Immediate**: set `RECEIPT_OCR_PROCESSING_MODE=legacy` in the backend environment and redeploy.
   - No database migration required; the backend falls back to the previous pipeline immediately.
2. **Preserve artifact**: the prior KIE artifact backup is stored alongside `artifacts/jp-kie-v1/` in the container image. Do NOT delete it until the new artifact has passed full acceptance.
3. **Do NOT fall back to Gemini/VN/EN extraction silently** — if the local artifact is unavailable or corrupt, surface the failure as `UNSUPPORTED_LOCALE` or `EXTRACTION_FAILED` and prompt manual entry.
4. Re-enable JP local mode only after a replacement artifact passes the full acceptance suite above.

```bash
# Rollback: revert to legacy mode immediately
RECEIPT_OCR_PROCESSING_MODE=legacy docker compose up -d backend
```

---

## 6. SLO Targets (mun-pc, single-page JP image)

| SLO | Target |
|-----|--------|
| End-to-end latency (upload → REVIEW_READY) | < 5 seconds (p95) |
| Extraction success rate (no EXTRACTION_FAILED) | > 95% |
| UNSUPPORTED_LOCALE false-positive rate for JP receipts | 0% |
| Timeout rate (> 45s) | < 1% |

> **Note**: These SLOs are based on mun-pc hardware (CPU-only inference). GPU or cloud deployments will have different baselines. Do not substitute latency benchmark adapter results for these live SLO measurements.

---

## 7. Security & Privacy Notes

- Receipt images are **not** logged or stored beyond the processing pipeline. Raw OCR text is **not** logged by default.
- The KIE artifact is baked into the container image at build time from `training.train` output. It is **never** auto-downloaded at runtime from an external source.
- The artifact digest is pinned in the CI/CD build and must be verified before production deployment.
