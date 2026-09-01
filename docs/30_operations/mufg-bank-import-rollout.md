# MUFG Direct CSV Bank Import Rollout & Operations Runbook

## Overview
This document outlines the operational architecture, dependencies, configuration requirements, database migrations, deduplication invariants, and troubleshooting guidelines for the MUFG Direct CSV bank import feature.

## 1. Architecture & Storage Infrastructure

### Dual-Database Model
- **PostgreSQL (Flyway Migrations `V37`, `V38`)**:
  - `wallet_accounts`: Added `provider_code` (101 for MUFG Direct).
  - `transaction_source_metadata`: Stores `provider_code`, `source_document_ref`, `source_mode` (1: STRICT, 2: FLEXIBLE).
  - `bank_import_rules`: Stores user-configured priority rules and condition trees (`ALL`, `ANY`, `NOT`, `equals`, `contains`, `startsWith`).
- **MongoDB (`bank_source_documents` collection)**:
  - Stores canonical raw CSV transaction payloads for deterministic provenance, deduplication, and atomic idempotency reservations.
  - Required indexes:
    - Unique compound: `{ user_id: 1, account_id: 1, provider_code: 1, doc_id: 1 }`
    - Compound query: `{ user_id: 1, account_id: 1, provider_code: 1, status: 1 }`
    - Sparse TTL for abandoned preview leases: `{ lease_expires_at: 1 }` (TTL: 0s, expires at timestamp).

## 2. Configuration & Environment Variables

| Variable | Description | Default / Example | Required |
|---|---|---|---|
| `MONGODB_URI` | MongoDB connection URI (credential-free) | `mongodb://mongo:27017` | Yes |
| `MONGODB_DATABASE` | MongoDB database name | `kakeibo` | Yes |
| `MONGODB_USER` | MongoDB username (explicit auth) | `kakeibo` | No |
| `MONGODB_PASSWORD` | MongoDB password (explicit auth, safely handles reserved characters) | - | No |
| `MONGODB_AUTH_SOURCE` | MongoDB authentication database source | `admin` | No |
| `APP_SECURITY_JWT_SECRET` | Secret key for signing preview HMAC tokens and JWTs | 32-byte secret | Yes |
| `BFF_SHARED_SECRET` | Shared secret for internal BFF proxy authentication | dev secret | Yes |

## 3. Operations & Lifecycle

### CSV Import Flow
1. **Preview (`POST /banks/mufg/imports/preview`)**:
   - Decodes Shift_JIS / CP932 / Windows-31J encoded CSV with BOM stripping.
   - Computes deterministic SHA-256 row hashes and namespaced doc IDs (`mufg:row:<sha256>`).
   - Checks deduplication status against MongoDB.
   - Evaluates active rules in priority order.
   - Issues a signed HMAC-SHA256 preview token valid for 30 minutes.
2. **Commit (`POST /banks/mufg/imports/commit`)**:
   - Verifies preview token integrity and expiry.
   - Acquires atomic leases in MongoDB (`RESERVED` status with lease expiry).
   - Writes ledger transactions and transfers to PostgreSQL.
   - Finalizes MongoDB records to `COMMITTED` with `transaction_id` references.
3. **Reset From Source (`POST /transactions/{id}/reset-from-source`)**:
   - Loads the original canonical payload from MongoDB by document ID.
   - Restores raw date, amount, counterparty, and description.
   - Reverts source mode to `STRICT` (1).

## 4. Troubleshooting & Health Checks

- **Mongo connectivity check**:
  Verify MongoDB container health with `mongosh --eval "db.adminCommand('ping')"`.
- **Duplicate transaction conflict (409)**:
  If a row is committed or leased concurrently, `409 Conflict` is returned. Check `duplicateRowsCount` in preview response.
- **Strict field edit block (`SOURCE_FIELD_LOCKED`)**:
  Editing bank-derived fields on transactions in `STRICT` mode requires passing `confirmSourceUnlock: true`, which transitions the record to `FLEXIBLE` mode.
