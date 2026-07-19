# Refresh Token Rotation Design

**Status:** Approved for implementation planning

**Date:** 2026-07-19

**Scope:** Backend identity context, Next.js BFF session orchestration, PostgreSQL token registry, Redis web sessions, and production migration

## 1. Problem statement

Kakeibo currently stores a browser-facing web session in Redis and a refresh-token record in PostgreSQL. Those stores have different responsibilities, but the existing contract does not express that distinction strongly enough. A refresh token that is missing from PostgreSQL is returned as a generic `400 BAD_REQUEST`; the BFF treats non-`401` refresh failures as infrastructure failures and keeps the Redis session. The browser therefore keeps rendering the protected shell and receives `503` responses instead of being sent to login.

The existing refresh implementation also deletes the previous refresh token before the BFF has durably installed the successor in Redis. PostgreSQL and Redis cannot participate in one transaction, so a backend commit followed by a network or BFF process failure can strand the web session with an already-consumed token. Retrying that token is currently indistinguishable from an invalid session.

Production evidence for PEA-14 showed repeated `Refresh token not recognized` warnings from `/internal/bff/auth/refresh` and a material mismatch between Redis web-session records and active PostgreSQL refresh-token records.

## 2. Goals

- Make PostgreSQL the authority for refresh-token validity, expiry, rotation, and revocation.
- Make the BFF the sole owner of browser-facing web sessions.
- Rotate refresh tokens atomically within PostgreSQL.
- Detect reuse of a consumed refresh token and revoke only that token family.
- Make a refresh request idempotently replayable after network or BFF process failure.
- Prevent stale or out-of-order responses from overwriting newer Redis session state.
- Store refresh tokens in PostgreSQL only as domain-separated SHA-256 hashes.
- Encrypt short-lived idempotent replay responses with a dedicated deployment secret.
- Enforce a 24-hour inactivity timeout and a seven-day absolute family lifetime.
- Preserve existing sessions during migration by assigning each existing refresh token its own family.
- Translate terminal backend grant failures into one browser-facing `SESSION_EXPIRED` outcome that deletes Redis state and expires the session cookie.

## 3. Non-goals

- Replacing the BFF with browser-managed OAuth tokens.
- Exposing access or refresh tokens to browser JavaScript.
- Revoking every device session when reuse is detected in one family.
- Adding device names, device fingerprinting, or a user-facing session-management screen.
- Introducing DPoP or mutual TLS in this change.
- Supporting a rolling deployment in which old backend code runs against the new hash-only schema.

## 4. Ownership boundaries

### Browser

The browser stores only an opaque, `HttpOnly`, `Secure` session cookie. It never receives access or refresh tokens.

### BFF and Redis

The BFF is the confidential client and the sole owner of the web session. Redis stores the token material needed by the BFF, the session's token-family identity, local token version, absolute and idle deadlines, and any pending rotation request.

Redis is an orchestration and caching boundary. Its contents are not evidence that a refresh grant is still valid.

### Backend identity context and PostgreSQL

The backend identity context is the authorization authority. PostgreSQL stores token families, token generations, encrypted idempotent responses, and security events. Every refresh decision is made from the hash of the submitted token and the locked PostgreSQL state.

### Resource API

Protected backend endpoints remain stateless with respect to browser sessions. They validate the short-lived access token supplied by the BFF.

## 5. Lifetime policy

- Access token lifetime remains one hour.
- A token family has an inactivity timeout of 24 hours.
- A token family has an absolute lifetime of seven days from the original login.
- Rotation updates `idle_expires_at` to `min(now + 24 hours, absolute_expires_at)`.
- Rotation never changes `absolute_expires_at`.
- A new refresh token expires at the updated family idle deadline and never after the absolute deadline.
- Redis session TTL is the earlier of the current idle deadline and absolute deadline.
- The browser cookie never outlives the family absolute deadline. A cookie may remain present after idle expiry, but the missing or invalid Redis session is converted immediately to `SESSION_EXPIRED` and the cookie is expired.

## 6. PostgreSQL model

### `refresh_token_families`

| Column | Purpose |
|---|---|
| `id uuid primary key` | Stable family identity created per login/session |
| `user_id uuid not null` | Owner of the authorization grant |
| `status varchar not null` | `ACTIVE`, `REVOKED`, or `EXPIRED` |
| `created_at timestamptz not null` | Original family creation time |
| `last_used_at timestamptz not null` | Last successful rotation time |
| `idle_expires_at timestamptz not null` | Current inactivity deadline |
| `absolute_expires_at timestamptz not null` | Immutable maximum deadline |
| `revoked_at timestamptz` | Time of family revocation |
| `revocation_reason varchar` | Stable machine-readable reason |

Constraints ensure `idle_expires_at <= absolute_expires_at`, revoked families have a revocation timestamp, and active families do not.

### `refresh_tokens`

| Column | Purpose |
|---|---|
| `id uuid primary key` | Token-generation identity |
| `family_id uuid not null` | Owning token family |
| `parent_token_id uuid` | Previous generation; null for the root |
| `generation integer not null` | Monotonically increasing generation within the family |
| `token_hash char(64) not null` | Domain-separated SHA-256 hash |
| `jti uuid not null` | JWT token identifier |
| `status varchar not null` | `ACTIVE`, `CONSUMED`, or `REVOKED` |
| `issued_at timestamptz not null` | Token issue time |
| `expires_at timestamptz not null` | Token deadline, bounded by the family |
| `consumed_at timestamptz` | Successful rotation time |
| `revoked_at timestamptz` | Explicit revocation time |

Required database constraints:

```text
UNIQUE (token_hash)
UNIQUE (jti)
UNIQUE (family_id, generation)
UNIQUE (parent_token_id) WHERE parent_token_id IS NOT NULL
```

The unique parent constraint makes it impossible for one token to create two successor tokens, even if application-level coordination fails.

### `refresh_rotation_requests`

| Column | Purpose |
|---|---|
| `id uuid primary key` | Replay-record identity |
| `family_id uuid not null` | Owning family |
| `consumed_token_id uuid not null` | Token consumed by this rotation |
| `idempotency_key uuid not null` | Stable BFF rotation request ID |
| `encrypted_response bytea not null` | AES-256-GCM encrypted complete token response |
| `nonce bytea not null` | Unique 96-bit GCM nonce |
| `encryption_key_version varchar not null` | Key-version metadata |
| `created_at timestamptz not null` | Rotation time |
| `expires_at timestamptz not null` | Replay deadline, 120 seconds after creation |

Required constraint:

```text
UNIQUE (consumed_token_id, idempotency_key)
```

The AES-GCM additional authenticated data is the unambiguous encoding of:

```text
idempotency_key || consumed_token_id || family_id
```

The encrypted value contains the full backend token response so an idempotent retry returns the same access token, refresh token, family ID, generation, and deadlines.

### `auth_security_events`

Durable security events record `TOKEN_REUSE_DETECTED`, `FAMILY_REVOKED`, `IDLE_EXPIRED`, `ABSOLUTE_EXPIRED`, and `REPLAY_WINDOW_EXPIRED`. Events contain user ID, family ID, token ID, timestamp, request correlation ID, and non-secret metadata. They never contain raw tokens, token hashes, ciphertext plaintext, cookies, or credentials.

## 7. Token representation and secrets

Refresh tokens remain signed JWTs for this change. PostgreSQL validity is authoritative; successful JWT signature parsing alone never authorizes rotation.

The database hash is:

```text
hex(SHA-256(UTF8("refresh-token:v1:") || UTF8(raw_refresh_token)))
```

SHA-256 is appropriate because refresh tokens have cryptographic entropy. Domain separation prevents accidental cross-use with hashes from another credential type. Raw refresh tokens are never logged, placed in URLs, written to audit events, or retained in compatibility columns.

`AUTH_TOKEN_ENCRYPTION_KEY` is a base64-encoded 32-byte random value used only for AES-256-GCM replay encryption. It is separate from the JWT signing key, BFF shared secret, and any cookie secret. Production startup fails if the key is absent, malformed, or not exactly 256 bits. `AUTH_TOKEN_ENCRYPTION_KEY_VERSION` identifies the active key in replay rows. Because replay rows live for only 120 seconds, operational key rotation drains and deletes existing replay rows before removing the previous key.

Every encryption uses a cryptographically random 96-bit nonce and a 128-bit GCM authentication tag. Nonce reuse with the same key is forbidden.

## 8. Login and family creation

Every register, password login, and Google login creates a new token family. Multiple logins by the same user therefore remain independent and represent separate device/browser sessions.

Within one backend transaction:

1. Create the family with `created_at = now`, `last_used_at = now`, `idle_expires_at = min(now + 24h, now + 7d)`, and `absolute_expires_at = now + 7d`.
2. Create generation zero with no parent, an expiry equal to the idle deadline, and a domain-separated token hash.
3. Return the raw token only in the private BFF response.

The private response includes `familyId`, `refreshTokenGeneration`, `idleExpiresAt`, and `absoluteExpiresAt`. The BFF stores these fields in the newly created Redis session.

If Redis session creation fails after backend family creation, authentication returns an infrastructure failure. The unreferenced family remains unusable by the browser and is removed later by normal expired-family cleanup.

## 9. BFF pending-rotation protocol

The Redis `WebSession` gains:

```text
familyId: string | null
refreshTokenGeneration: number
idleExpiresAt: number
absoluteExpiresAt: number
pendingRotationId: string | null
pendingRotationTokenVersion: number | null
```

`familyId` is nullable only for sessions created before migration.

Before contacting the backend, the BFF performs an atomic Redis operation:

```text
prepareRotation(sessionId, expectedTokenVersion, proposedRotationId)
```

The operation:

- fails if the session is missing or the token version changed;
- returns the existing pending ID when it belongs to the same token version;
- otherwise stores the proposed ID and the expected token version;
- preserves the pending ID across lock expiry, request timeout, and process restart.

If Redis cannot persist or return a pending ID, the BFF does not call the backend.

The BFF then calls refresh with the raw refresh token and the persisted `pendingRotationId`. The distributed refresh lock continues to reduce duplicate work, but correctness does not depend on lock timing.

## 10. Atomic backend rotation

The backend hashes the submitted token before database lookup. It does not trust a BFF-supplied family ID, generation, idle deadline, or absolute deadline for authorization.

The complete decision and mutation occur in one PostgreSQL transaction. Token and family rows are locked in a consistent order using a locking query that prevents concurrent rotation from observing intermediate state.

### Active token

For an `ACTIVE` token whose family is active and within both deadlines:

1. Calculate the next idle deadline without changing the absolute deadline.
2. Generate the successor token and full response.
3. Insert the successor with `generation + 1` and `parent_token_id` pointing to the current token.
4. Mark the current token `CONSUMED` and set `consumed_at`.
5. Encrypt and insert the replay response for the persisted idempotency key.
6. Update family `last_used_at` and `idle_expires_at`.
7. Commit.

### Consumed token with the same idempotency key

If the replay record exists and has not expired, decrypt and return the exact stored response. No generation or deadline changes.

If the replay record has expired or is missing, the client can no longer recover the committed successor. The backend records `REPLAY_WINDOW_EXPIRED`, revokes only that family, and returns `idempotency_replay_expired`.

### Consumed token with a different idempotency key

This is refresh-token reuse. The backend revokes the family, revokes every still-active token in that family, records `TOKEN_REUSE_DETECTED`, and returns `token_reuse_detected`. Other families belonging to the same user are unchanged.

### Expired or revoked state

Idle expiry, absolute expiry, explicit family revocation, unknown token hash, invalid signature, claim mismatch, and token expiry are terminal grant failures. They never become infrastructure failures.

## 11. Redis completion CAS

After a successful or replayed backend response, the BFF atomically completes rotation only when all expected state matches:

```text
expectedFamilyId
expectedTokenVersion
expectedPendingRotationId
```

For a migrated session, `expectedFamilyId = null` is allowed only once; the backend response supplies the authoritative family ID. For a non-null existing family, a mismatch is terminal and the local session is deleted.

On success, Redis:

- increments `tokenVersion`;
- replaces access and refresh tokens;
- stores the backend family ID, generation, idle deadline, and absolute deadline;
- clears both pending-rotation fields;
- sets the Redis key TTL to the earlier backend deadline.

If completion CAS fails because another request already installed a newer token version, the stale response is discarded and the latest Redis session is used. It never overwrites newer state.

Infrastructure failures after `prepareRotation` retain the pending ID so the next attempt uses the same idempotency key. Terminal grant failures delete the Redis session.

## 12. Error contract and browser behavior

The private backend refresh endpoint uses stable OAuth-style error codes:

| Error | Meaning | BFF behavior |
|---|---|---|
| `invalid_grant` | Unknown, invalid, or mismatched refresh token | Delete session; browser `401 SESSION_EXPIRED` |
| `family_revoked` | Family was explicitly revoked | Delete session; browser `401 SESSION_EXPIRED` |
| `token_reuse_detected` | Consumed token used with a different request ID | Delete session; browser `401 SESSION_EXPIRED` |
| `session_idle_expired` | Family exceeded 24-hour inactivity | Delete session; browser `401 SESSION_EXPIRED` |
| `session_absolute_expired` | Family reached seven-day deadline | Delete session; browser `401 SESSION_EXPIRED` |
| `idempotency_replay_expired` | Committed successor can no longer be replayed | Delete session; browser `401 SESSION_EXPIRED` |
| `rotation_conflict` | Recoverable database serialization/conflict outcome | Retry the same pending ID within bounded policy, otherwise `503` |

Bad BFF client credentials remain `401 invalid_client`. Database unavailability, Redis unavailability, timeouts, and network errors remain recoverable infrastructure failures and map to `503`; they do not delete a session.

The BFF-facing proxy returns `401 SESSION_EXPIRED` for terminal grant failures. Client code navigates to `/api/auth/session-expired`. That route deletes the Redis session again if it is still present, expires the browser cookie, and redirects to login. Repeated deletion is intentionally idempotent.

## 13. Logout and security events

Normal logout revokes only the family referenced by the current refresh token, deletes the Redis session, and expires the browser cookie. Logout remains locally successful even when the backend is temporarily unavailable, but the backend failure is recorded for operational follow-up.

Password changes, account lock, and a future explicit “log out all devices” operation may revoke all families for the user. They are separate policies from reuse detection and are not added to the UI in this change.

Security logs use family ID, token ID, generation, idempotency-request fingerprint, error code, and correlation ID. They never include raw tokens, cookie values, JWT bodies, encryption plaintext, or secret keys.

## 14. Cleanup

A scheduled backend cleanup runs at least once per minute and physically deletes expired `refresh_rotation_requests`, including ciphertext. Rotation also opportunistically deletes expired replay rows for the affected family.

Expired or revoked token rows and families are retained long enough for security investigation according to the application's operational retention policy. Their raw credentials do not exist in PostgreSQL, so retention does not preserve usable refresh tokens.

## 15. Existing-session migration

The migration preserves existing browser sessions without a plaintext compatibility path.

For every row in the current `refresh_tokens` table:

1. Create a distinct family, so existing tokens for the same user remain independent.
2. Use the existing token `created_at` as family creation time.
3. Preserve the existing token expiry as `absolute_expires_at`; migration never extends it.
4. For active, unexpired rows, set `last_used_at` to migration time and set `idle_expires_at = min(migration time + 24h, absolute_expires_at)`. This is a one-time migration grace period because the old table has no reliable last-use timestamp.
5. Map expired or revoked rows to terminal family/token state.
6. Hash the plaintext with PostgreSQL `pgcrypto.digest` and the required domain prefix.
7. Insert generation zero as the family root.
8. Drop the plaintext token storage in the same transactional migration.

The migration uses PostgreSQL transactional DDL and fails rather than leaving a partially converted schema. No runtime code supports plaintext lookup after migration.

Existing Redis sessions remain readable with nullable family and new fields defaulted from their current token expiry. Their first refresh supplies a pending rotation ID, looks up the backend token by hash, and atomically installs the returned family metadata.

## 16. Deployment sequence

This schema change requires a short maintenance deployment:

1. Enable maintenance behavior that stops new login and refresh traffic.
2. Stop every old backend instance.
3. Back up the refresh-token tables and confirm Redis persistence/backup status.
4. Run the new Flyway migration with the new backend release.
5. Start the new backend and verify schema, encryption-key validation, health, and a private refresh smoke test.
6. Deploy the new BFF/frontend release.
7. Verify migrated-session refresh, new login, rotation retry, logout, and terminal session expiry.
8. Reopen traffic.

The deployment must not run old backend code against the hash-only schema. `AUTH_TOKEN_ENCRYPTION_KEY` and `AUTH_TOKEN_ENCRYPTION_KEY_VERSION` must be installed before the new backend starts. No key value is committed or printed in logs.

## 17. Testing strategy

### Backend unit and integration tests

- New login creates one active family and generation zero.
- Normal rotation creates exactly one successor and consumes the parent.
- Rotation updates idle expiry without extending absolute expiry.
- Same token and same idempotency key return the exact encrypted replay result.
- Replay does not create a new generation.
- Replay after 120 seconds revokes only the affected family.
- Same consumed token with a different key detects reuse and revokes only that family.
- Another family for the same user remains active.
- Concurrent requests with the same key create one successor.
- Concurrent requests with different keys cannot create two successors and enforce reuse policy.
- Database constraints reject a second successor for one parent.
- Idle and absolute expiry return distinct terminal codes.
- AES-GCM rejects modified ciphertext, nonce, key version, or AAD.
- Cleanup physically deletes expired replay ciphertext.
- Logs and security events contain no raw credential material.

### BFF and Redis tests

- Redis failure while preparing a rotation prevents any backend call.
- Concurrent callers reuse the same persisted pending ID.
- Backend commit followed by BFF timeout retries with the same ID.
- Completion CAS requires family, token version, and pending ID.
- A stale response cannot overwrite a newer token version.
- A migrated session accepts its first authoritative family ID.
- A later family mismatch deletes the local session.
- Terminal grant codes delete Redis state and produce browser-facing `401 SESSION_EXPIRED`.
- Infrastructure failures retain the session and pending ID and produce `503`.
- Session-expired navigation deletes any remaining Redis state and expires the cookie.

### Migration tests

- Every existing token becomes a distinct family root.
- Existing revoked and expired state is preserved.
- Existing active token hashes can be resolved after migration.
- No plaintext token column or value remains.
- Absolute expiry is never extended.
- The one-time idle grace is capped by absolute expiry.
- An existing Redis session obtains family metadata on its first refresh.

### End-to-end verification

- Login, protected BFF request, forced access-token expiry, refresh, and request replay succeed.
- A simulated response loss after backend commit recovers via idempotent replay.
- A different idempotency key reusing a consumed token expires only that browser session.
- A second browser session for the same user remains valid.
- Idle and absolute expiry both clear Redis state and the browser cookie.

## 18. Acceptance criteria

Implementation is complete only when all of the following are true:

- PostgreSQL rotation is atomic and locks the authoritative state.
- Database constraints prevent multiple successors for one token.
- Reuse detection revokes only the affected family.
- Idempotent retry returns the exact committed response within 120 seconds.
- Expired replay ciphertext is physically deleted.
- Redis persists the pending ID before any backend refresh call.
- Redis completion CAS checks family, token version, and pending ID.
- PostgreSQL independently enforces revocation, idle expiry, and absolute expiry.
- Refresh tokens exist in PostgreSQL only as domain-separated hashes.
- Replay encryption uses a dedicated valid 256-bit secret and authenticated encryption.
- Existing sessions migrate without a global logout and without plaintext runtime compatibility.
- Rotation never extends the family absolute lifetime.
- Terminal grant errors remove Redis state and expire the browser cookie.
- Infrastructure failures remain recoverable and do not masquerade as expired sessions.
- Concurrency, lost-response retry, token reuse, migration, and cookie cleanup have automated integration coverage.
- The maintenance deployment sequence is documented and verified before production rollout.
