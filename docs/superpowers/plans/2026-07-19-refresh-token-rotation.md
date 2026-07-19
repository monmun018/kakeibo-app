# Refresh Token Rotation Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Replace the current delete-and-reissue refresh flow with atomic token-family rotation, encrypted idempotent replay, reuse detection, Redis pending-rotation CAS, and deterministic browser-session cleanup.

**Architecture:** PostgreSQL becomes authoritative for refresh-token families, generations, expiry, replay, and revocation; Redis remains authoritative only for BFF web-session orchestration. The BFF persists a rotation UUID before calling the backend, and PostgreSQL returns the exact encrypted prior response for the same consumed token and UUID while revoking only the affected family for true reuse.

**Tech Stack:** Java 21, Spring Boot 3.3, Spring Data JPA, Flyway/PostgreSQL, JJWT, AES-256-GCM, Next.js App Router, TypeScript, Redis Lua CAS, Vitest, JUnit 5.

## Global Constraints

- Access tokens live for 1 hour; family idle timeout is 24 hours; family absolute lifetime is 7 days.
- Rotation never extends `family.absolute_expires_at`.
- Refresh-token database values use `SHA-256("refresh-token:v1:" + rawToken)` and never retain plaintext.
- Replay responses use AES-256-GCM with `AUTH_TOKEN_ENCRYPTION_KEY`, a 96-bit nonce, a 128-bit tag, and AAD bound to request, token, and family IDs.
- Replay TTL is exactly 120 seconds and expired ciphertext is physically deleted.
- True reuse revokes only the affected family, never every family for the user.
- Redis must durably persist `pendingRotationId` before the backend refresh call.
- Terminal grant failures delete Redis state and expire the cookie; infrastructure failures retain session state.
- Existing tokens are backfilled one family per token without a global logout.
- The hash-only migration runs during maintenance with all old backend instances stopped.

---

## File Structure

### Backend files created

- `backend/src/main/resources/db/migration/V29__add_refresh_token_families.sql`: transactional family/token/replay/event schema and legacy-token backfill.
- `backend/src/main/java/com/example/kakeibo/contexts/identity/application/RefreshGrantException.java`: stable terminal grant error codes.
- `backend/src/main/java/com/example/kakeibo/contexts/identity/application/RefreshTokenHasher.java`: domain-separated SHA-256 hashing.
- `backend/src/main/java/com/example/kakeibo/contexts/identity/application/RefreshReplayCipher.java`: AES-GCM replay encryption and decryption.
- `backend/src/main/java/com/example/kakeibo/contexts/identity/application/RefreshTokenRotationService.java`: login-family issue, atomic refresh decision, replay, reuse, and family revocation.
- `backend/src/main/java/com/example/kakeibo/contexts/identity/infrastructure/persistence/RefreshTokenFamilyEntity.java`: family persistence model.
- `backend/src/main/java/com/example/kakeibo/contexts/identity/infrastructure/persistence/RefreshRotationRequestEntity.java`: encrypted replay persistence model.
- `backend/src/main/java/com/example/kakeibo/contexts/identity/infrastructure/persistence/AuthSecurityEventEntity.java`: secret-free durable security events.
- Matching repositories for family, replay, and security-event entities.
- `backend/src/main/java/com/example/kakeibo/contexts/identity/infrastructure/external/ExpiredRefreshReplayCleanup.java`: scheduled physical ciphertext deletion.
- Backend unit/integration tests for hash, cipher, rotation, concurrency constraints, errors, cleanup, and migration contract.

### Backend files modified

- `backend/src/main/java/com/example/kakeibo/contexts/identity/application/AuthService.java`: delegate token issue, refresh, and logout to rotation service.
- `backend/src/main/java/com/example/kakeibo/contexts/identity/application/AuthApplicationService.java`: add family/generation/deadline fields and idempotency key to contracts.
- `backend/src/main/java/com/example/kakeibo/contexts/identity/application/port/RefreshTokenStorePort.java`: replace plaintext CRUD with hash/family rotation operations.
- Existing refresh token entity/repository/adapter: hash-only generation state and locking operations.
- `backend/src/main/java/com/example/kakeibo/api/controller/BffAuthController.java`: accept `rotationRequestId` and emit OAuth-style terminal errors.
- `backend/src/main/java/com/example/kakeibo/api/controller/GlobalExceptionHandler.java`: map `RefreshGrantException` to stable `400` error codes.
- `backend/src/main/java/com/example/kakeibo/platform/security/JwtService.java`: create refresh JWTs with persisted family/generation metadata while keeping DB authoritative.
- `backend/src/main/resources/application.yml`: lifetime, replay TTL, key, and cleanup settings.
- `backend/build.gradle`: add PostgreSQL Testcontainers dependencies for migration and concurrency integration tests; production crypto uses Java JCE without a new runtime dependency.

### Frontend/BFF files modified

- `frontend/src/auth/auth-types.ts`: family, generation, deadlines, and pending rotation state.
- `frontend/src/auth/session-store.ts`: `prepareRotation` and `completeRotation` CAS interfaces.
- `frontend/src/auth/memory-session-store.ts`: reference implementation used by tests.
- `frontend/src/auth/redis-session-store.ts`: atomic Lua prepare/complete operations and legacy-session normalization.
- `frontend/src/auth/session-service.ts`: create/read/delete helpers for the expanded session.
- `frontend/src/auth/refresh-coordinator.ts`: preserve a pending request ID across retries.
- `frontend/src/auth/token-service.ts`: send stable rotation UUIDs, classify backend error bodies, and install authoritative family metadata.
- `frontend/src/backend/api-client.ts`: preserve terminal `401` versus recoverable `503` behavior.
- `frontend/src/app/api/auth/shared.ts`: validate and persist expanded private token responses.
- `frontend/src/app/api/auth/logout/route.ts`: revoke the current family and keep local cleanup idempotent.
- `frontend/src/app/api/auth/session-expired/route.ts`: delete the Redis session before expiring the cookie.
- Existing Vitest files for store, coordinator, token service, proxy, auth routes, and browser redirect behavior.

### Operations/docs files modified

- `.env.example` and production Compose manifests: declare required encryption configuration without values.
- `docs/en/20_technical/operations/deployment-observability-and-security.md`: maintenance migration, secret installation, backup, smoke tests, rollback boundary.
- `docs/vi/20_technical/operations/deployment-observability-and-security.md`: equivalent Vietnamese runbook.

---

### Task 1: Hashing, encryption, and typed refresh errors

**Files:**
- Create: `backend/src/main/java/com/example/kakeibo/contexts/identity/application/RefreshGrantException.java`
- Create: `backend/src/main/java/com/example/kakeibo/contexts/identity/application/RefreshTokenHasher.java`
- Create: `backend/src/main/java/com/example/kakeibo/contexts/identity/application/RefreshReplayCipher.java`
- Test: `backend/src/test/java/com/example/kakeibo/contexts/identity/application/RefreshTokenHasherTest.java`
- Test: `backend/src/test/java/com/example/kakeibo/contexts/identity/application/RefreshReplayCipherTest.java`
- Modify: `backend/src/main/resources/application.yml`

**Interfaces:**
- Produces: `String RefreshTokenHasher.hash(String rawToken)`.
- Produces: `EncryptedReplay RefreshReplayCipher.encrypt(UUID requestId, UUID tokenId, UUID familyId, byte[] plaintext)`.
- Produces: `byte[] RefreshReplayCipher.decrypt(UUID requestId, UUID tokenId, UUID familyId, EncryptedReplay replay)`.
- Produces: `RefreshGrantException.Code` values `INVALID_GRANT`, `FAMILY_REVOKED`, `TOKEN_REUSE_DETECTED`, `SESSION_IDLE_EXPIRED`, `SESSION_ABSOLUTE_EXPIRED`, `IDEMPOTENCY_REPLAY_EXPIRED`, and `ROTATION_CONFLICT`.

- [ ] **Step 1: Write failing hasher tests**

```java
@Test
void hashesWithDomainSeparationDeterministically() {
    RefreshTokenHasher hasher = new RefreshTokenHasher();
    assertThat(hasher.hash("token")).hasSize(64).isEqualTo(hasher.hash("token"));
    assertThat(hasher.hash("token")).isNotEqualTo(hexSha256("token"));
}

@Test
void rejectsBlankTokens() {
    assertThatThrownBy(() -> new RefreshTokenHasher().hash(" "))
            .isInstanceOf(IllegalArgumentException.class);
}
```

- [ ] **Step 2: Run RED hasher tests**

Run: `cd backend && ./gradlew test --tests '*RefreshTokenHasherTest'`

Expected: compilation failure because `RefreshTokenHasher` does not exist.

- [ ] **Step 3: Implement the minimal hasher**

Implement UTF-8 SHA-256 over `refresh-token:v1:` followed by the raw token and return lowercase hex. Reject null and blank values without including them in messages.

- [ ] **Step 4: Run GREEN hasher tests**

Run: `cd backend && ./gradlew test --tests '*RefreshTokenHasherTest'`

Expected: PASS.

- [ ] **Step 5: Write failing authenticated-encryption tests**

Cover exact round trip, random nonce uniqueness, wrong AAD, modified ciphertext, malformed base64 key, and key length other than 32 bytes.

```java
EncryptedReplay replay = cipher.encrypt(requestId, tokenId, familyId, payload);
assertThat(cipher.decrypt(requestId, tokenId, familyId, replay)).isEqualTo(payload);
assertThatThrownBy(() -> cipher.decrypt(otherRequestId, tokenId, familyId, replay))
        .isInstanceOf(IllegalStateException.class);
```

- [ ] **Step 6: Run RED cipher tests**

Run: `cd backend && ./gradlew test --tests '*RefreshReplayCipherTest'`

Expected: compilation failure because the cipher does not exist.

- [ ] **Step 7: Implement AES-256-GCM and startup validation**

Use `AES/GCM/NoPadding`, `SecureRandom`, 12-byte nonces, 128-bit tags, canonical UUID-byte AAD, decoded `AUTH_TOKEN_ENCRYPTION_KEY`, and `AUTH_TOKEN_ENCRYPTION_KEY_VERSION`. Never include key material or plaintext in exceptions.

- [ ] **Step 8: Run GREEN crypto tests and commit**

Run: `cd backend && ./gradlew test --tests '*RefreshTokenHasherTest' --tests '*RefreshReplayCipherTest'`

Expected: PASS.

Commit: `feat(auth): add refresh token cryptography`

---

### Task 2: Token-family schema and hash-only migration

**Files:**
- Modify: `backend/build.gradle`
- Create: `backend/src/main/resources/db/migration/V29__add_refresh_token_families.sql`
- Create: family, replay, and security-event JPA entities/repositories under `backend/src/main/java/com/example/kakeibo/contexts/identity/infrastructure/persistence/`
- Modify: `backend/src/main/java/com/example/kakeibo/contexts/identity/infrastructure/persistence/RefreshTokenEntity.java`
- Modify: `backend/src/main/java/com/example/kakeibo/contexts/identity/infrastructure/persistence/RefreshTokenRepository.java`
- Test: `backend/src/test/java/com/example/kakeibo/contexts/identity/infrastructure/persistence/RefreshTokenSchemaContractTest.java`

**Interfaces:**
- Produces locked repository lookup by token hash.
- Produces unique family generation and parent-successor constraints.
- Produces replay lookup by consumed token and request UUID.

- [ ] **Step 1: Add test-only PostgreSQL Testcontainers dependencies and write the failing migration-contract test**

Add the Testcontainers BOM plus `org.testcontainers:junit-jupiter` and `org.testcontainers:postgresql` as test dependencies. Start PostgreSQL 16, migrate first through V28, insert representative active/revoked/expired legacy rows, then migrate through V29. Assert all four tables, domain-separated hashes, required unique constraints, one family per legacy row, no plaintext token storage, preserved absolute expiry, and idle grace capped at absolute expiry.

- [ ] **Step 2: Run RED migration test**

Run: `cd backend && ./gradlew test --tests '*RefreshTokenSchemaContractTest'`

Expected: FAIL because V29 does not exist.

- [ ] **Step 3: Add transactional V29 migration**

The migration must create `pgcrypto` if available, create the new family/replay/event tables, transform the legacy rows using a temporary token-to-family mapping, populate generation zero, drop the plaintext table/column, and install check/unique/foreign-key indexes. Use migration time only as the documented one-time idle grace for active rows.

- [ ] **Step 4: Add JPA models and locking repositories**

Use enum strings, lazy user/family relations, `@Lock(PESSIMISTIC_WRITE)` or an explicit native locking query, and repository delete methods for expired replay rows. No entity exposes a raw token field.

- [ ] **Step 5: Run GREEN migration test and compile**

Run: `cd backend && ./gradlew test --tests '*RefreshTokenSchemaContractTest' && ./gradlew compileJava`

Expected: PASS and successful compilation.

- [ ] **Step 6: Commit**

Commit: `feat(auth): add refresh token family schema`

---

### Task 3: Atomic backend rotation, replay, and reuse detection

**Files:**
- Create: `backend/src/main/java/com/example/kakeibo/contexts/identity/application/RefreshTokenRotationService.java`
- Modify: `backend/src/main/java/com/example/kakeibo/contexts/identity/application/port/RefreshTokenStorePort.java`
- Modify: `backend/src/main/java/com/example/kakeibo/contexts/identity/infrastructure/external/PersistenceRefreshTokenStoreAdapter.java`
- Modify: `backend/src/main/java/com/example/kakeibo/platform/security/JwtService.java`
- Test: `backend/src/test/java/com/example/kakeibo/contexts/identity/application/RefreshTokenRotationServiceTest.java`
- Test: `backend/src/test/java/com/example/kakeibo/contexts/identity/infrastructure/persistence/RefreshTokenRotationConcurrencyTest.java`

**Interfaces:**
- Consumes: hasher, cipher, locking repositories, JWT service, and configured lifetimes.
- Produces: `IssuedTokenSet createFamily(IdentityUser user)`.
- Produces: `IssuedTokenSet rotate(String rawToken, UUID rotationRequestId, String correlationId)`.
- Produces: `void revokeFamily(String rawToken, String reason, String correlationId)`.
- `IssuedTokenSet` includes raw tokens only in memory plus family ID, generation, access expiry, refresh/idle expiry, and absolute expiry.

- [ ] **Step 1: Write failing normal-rotation tests**

Assert one successor, consumed parent, generation increment, updated idle deadline, unchanged absolute deadline, and one encrypted replay row.

- [ ] **Step 2: Run RED normal-rotation tests**

Run: `cd backend && ./gradlew test --tests '*RefreshTokenRotationServiceTest'`

Expected: compilation failure because the rotation service does not exist.

- [ ] **Step 3: Implement family creation and active-token rotation**

Annotate the public mutation methods with `@Transactional`. Lookup by hash, lock token and family in a consistent query, validate JWT claims against persisted user/JTI/family/generation, create the successor, consume the parent, encrypt the complete response, and update idle state before commit.

- [ ] **Step 4: Run GREEN normal-rotation tests**

Run the focused rotation-service tests. Expected: PASS.

- [ ] **Step 5: Write failing replay/reuse/expiry tests**

Cover same-key exact replay, same-key expired replay revocation, different-key family-only revocation, unaffected sibling family, idle expiry, absolute expiry, unknown hash, invalid JWT, and claim mismatch.

- [ ] **Step 6: Run RED replay/reuse tests**

Expected: failures showing missing terminal branches.

- [ ] **Step 7: Implement terminal branches and security events**

Return typed `RefreshGrantException` codes, revoke only the locked family, revoke active tokens in that family, and persist secret-free events in the same transaction.

- [ ] **Step 8: Run GREEN rotation tests**

Run: `cd backend && ./gradlew test --tests '*RefreshTokenRotationServiceTest'`

Expected: PASS.

- [ ] **Step 9: Add and run database concurrency tests**

Prove same token/same ID creates one successor and exact replay; same token/different IDs cannot create two successors and ends with one revoked family. The test must verify database state, not only mocked calls.

- [ ] **Step 10: Commit**

Commit: `feat(auth): rotate refresh token families atomically`

---

### Task 4: Backend auth contracts, logout, and replay cleanup

**Files:**
- Modify: `backend/src/main/java/com/example/kakeibo/contexts/identity/application/AuthService.java`
- Modify: `backend/src/main/java/com/example/kakeibo/contexts/identity/application/AuthApplicationService.java`
- Modify: `backend/src/main/java/com/example/kakeibo/api/controller/BffAuthController.java`
- Modify: `backend/src/main/java/com/example/kakeibo/api/controller/GlobalExceptionHandler.java`
- Create: `backend/src/main/java/com/example/kakeibo/contexts/identity/infrastructure/external/ExpiredRefreshReplayCleanup.java`
- Modify: `backend/src/test/java/com/example/kakeibo/contexts/identity/application/AuthServiceTest.java`
- Create: `backend/src/test/java/com/example/kakeibo/api/controller/BffAuthControllerTest.java`
- Create: `backend/src/test/java/com/example/kakeibo/contexts/identity/infrastructure/external/ExpiredRefreshReplayCleanupTest.java`

**Interfaces:**
- Private refresh request becomes `{ refreshToken, rotationRequestId }`.
- Private auth response adds `{ familyId, refreshTokenGeneration, idleExpiresAt, absoluteExpiresAt }`.
- Terminal grant errors use HTTP 400 with stable machine code; invalid BFF credentials remain HTTP 401.

- [ ] **Step 1: Write failing controller contract tests**

Assert the expanded success JSON and each terminal error code/status without exposing exception messages containing token data.

- [ ] **Step 2: Run RED controller tests**

Run focused BFF auth/controller tests. Expected: failures on old DTOs and generic `BAD_REQUEST`.

- [ ] **Step 3: Wire rotation service and typed error mapping**

Login/register/Google login call `createFamily`; refresh requires a UUID; logout revokes the current family. Add a dedicated exception handler before generic `IllegalArgumentException` handling.

- [ ] **Step 4: Run GREEN auth contract tests**

Expected: PASS.

- [ ] **Step 5: Write failing cleanup tests**

Assert expired ciphertext rows are physically deleted, fresh rows remain, and cleanup logs only counts/correlation-safe metadata.

- [ ] **Step 6: Implement scheduled and opportunistic cleanup**

Use a configured fixed delay no greater than 60 seconds and a repository delete query. Rotation opportunistically clears expired replay rows for its family.

- [ ] **Step 7: Run backend identity suite and commit**

Run: `cd backend && ./gradlew test --tests 'com.example.kakeibo.contexts.identity.*' --tests '*BffAuthControllerTest'`

Expected: PASS.

Commit: `feat(auth): expose rotation error contracts`

---

### Task 5: Redis pending rotation and three-field completion CAS

**Files:**
- Modify: `frontend/src/auth/auth-types.ts`
- Modify: `frontend/src/auth/session-store.ts`
- Modify: `frontend/src/auth/memory-session-store.ts`
- Modify: `frontend/src/auth/redis-session-store.ts`
- Modify: `frontend/src/auth/session-service.ts`
- Modify: `frontend/src/__tests__/auth-memory-session-store.test.ts`
- Modify: `frontend/src/__tests__/auth-redis-session-store.test.ts`

**Interfaces:**
- Produces: `prepareRotation(sessionId, expectedVersion, proposedId): Promise<PrepareRotationResult>`.
- Produces: `completeRotation(sessionId, expectation, tokens): Promise<CompleteRotationResult>`.
- `expectation` contains expected family ID (nullable only for migration), token version, and pending rotation ID.

- [ ] **Step 1: Write failing memory-store behavior tests**

Cover pending-ID creation, same-version reuse, version conflict, missing session, exact completion, migrated null-family adoption, family mismatch, stale pending ID, stale version, TTL update, and no overwrite after a newer completion.

- [ ] **Step 2: Run RED store tests**

Run: `cd frontend && npm test -- --run src/__tests__/auth-memory-session-store.test.ts`

Expected: TypeScript/test failures because new methods and fields do not exist.

- [ ] **Step 3: Implement expanded types and memory reference behavior**

Normalize legacy session fields on read, but never fabricate an authoritative family ID. Keep pending IDs on infrastructure failures and clear only on successful completion or session deletion.

- [ ] **Step 4: Run GREEN memory tests**

Expected: PASS.

- [ ] **Step 5: Write failing Redis Lua tests**

Use the existing fake Redis harness to prove prepare and completion are atomic and enforce family/version/pending conditions.

- [ ] **Step 6: Implement Redis Lua prepare and completion scripts**

The prepare script returns an existing ID for the same version. The completion script installs backend metadata only when all expected fields match and sets `PXAT` to `min(idleExpiresAt, absoluteExpiresAt)`.

- [ ] **Step 7: Run GREEN Redis tests and commit**

Run: `cd frontend && npm test -- --run src/__tests__/auth-memory-session-store.test.ts src/__tests__/auth-redis-session-store.test.ts`

Expected: PASS.

Commit: `feat(auth): persist pending refresh rotations`

---

### Task 6: BFF rotation orchestration and browser cleanup

**Files:**
- Modify: `frontend/src/auth/refresh-coordinator.ts`
- Modify: `frontend/src/auth/token-service.ts`
- Modify: `frontend/src/backend/api-client.ts`
- Modify: `frontend/src/app/api/auth/shared.ts`
- Modify: `frontend/src/app/api/auth/logout/route.ts`
- Modify: `frontend/src/app/api/auth/session-expired/route.ts`
- Modify: `frontend/src/__tests__/refresh-coordinator.test.ts`
- Modify: `frontend/src/__tests__/backend-api-client.test.ts`
- Modify: `frontend/src/__tests__/bff-auth-routes.test.ts`
- Modify: `frontend/src/__tests__/bff-proxy.test.ts`

**Interfaces:**
- Consumes the store prepare/complete CAS APIs from Task 5.
- Sends `{ refreshToken, rotationRequestId }` to the private backend endpoint.
- Classifies terminal error codes independently of HTTP 400 and maps them to `InvalidRefreshError`.

- [ ] **Step 1: Write failing orchestration tests**

Assert Redis prepare failure prevents backend fetch; timeout after backend commit retains the pending ID; retry sends the same ID; exact replay completes; stale response is ignored; migrated session adopts family ID.

- [ ] **Step 2: Run RED orchestration tests**

Run focused coordinator/backend client tests. Expected: failures because refresh currently has no pending protocol.

- [ ] **Step 3: Implement stable pending-ID orchestration**

Generate a UUID only when the session/version has no pending ID. Persist first, call backend second, complete with exact CAS third. Do not clear pending state after TypeError, timeout, abort, `503`, or malformed success.

- [ ] **Step 4: Run GREEN orchestration tests**

Expected: PASS.

- [ ] **Step 5: Write failing terminal-error and cookie-cleanup tests**

Cover every terminal backend code, generic 400 as infrastructure/protocol failure, Redis deletion, BFF `401`, session-expired route Redis deletion, cookie expiry, and redirect. Assert `503` paths retain the session.

- [ ] **Step 6: Implement error translation and idempotent cleanup**

Parse bounded private error JSON, delete the session only for the terminal allowlist, return browser-facing `401`, and make `/api/auth/session-expired` read/delete the session before expiring the cookie.

- [ ] **Step 7: Run GREEN BFF tests and commit**

Run: `cd frontend && npm test -- --run src/__tests__/refresh-coordinator.test.ts src/__tests__/backend-api-client.test.ts src/__tests__/bff-auth-routes.test.ts src/__tests__/bff-proxy.test.ts src/__tests__/bff-fetch.test.ts`

Expected: PASS.

Commit: `fix(auth): expire invalid refresh families`

---

### Task 7: Configuration and maintenance deployment runbook

**Files:**
- Create: `.env.example`
- Modify: `docker-compose.yml`
- Modify: `docker-compose.prod.yml`
- Modify: `docs/en/20_technical/operations/deployment-observability-and-security.md`
- Modify: `docs/vi/20_technical/operations/deployment-observability-and-security.md`
- Modify: `frontend/src/__tests__/production-deployment-audit.test.ts`
- Modify: `frontend/src/__tests__/auth-source-audit.test.ts`

**Interfaces:**
- Declares `AUTH_TOKEN_ENCRYPTION_KEY` and `AUTH_TOKEN_ENCRYPTION_KEY_VERSION` for backend only.
- Documents maintenance deployment and verification without storing secret values.

- [ ] **Step 1: Write failing source/deployment audit tests**

Assert production Compose requires both variables, no example contains a real key, old plaintext refresh-token lookup is absent, and the runbook contains stop-old-backend, backup, migration, new-backend, new-BFF, smoke-test, and reopen steps.

- [ ] **Step 2: Run RED audit tests**

Run: `cd frontend && npm test -- --run src/__tests__/production-deployment-audit.test.ts src/__tests__/auth-source-audit.test.ts`

Expected: FAIL on missing configuration and runbook content.

- [ ] **Step 3: Update Compose, examples, and bilingual operations docs**

Document generation of a base64 32-byte secret without printing it, installation before startup, replay-key rotation after a 120-second drain, PostgreSQL/Redis backup, maintenance order, and rollback before schema migration. Do not add real host secrets.

- [ ] **Step 4: Run GREEN audits and Compose rendering**

Run the focused Vitest files and render both Compose files with placeholder required values.

Expected: tests PASS and Compose config exits 0.

- [ ] **Step 5: Commit**

Commit: `docs(auth): document rotation deployment`

---

### Task 8: Full verification and final review

**Files:** All files changed by Tasks 1-7.

- [ ] **Step 1: Run backend focused and full verification**

Run:

```bash
cd backend
./gradlew test
./gradlew build
```

Expected: exit 0 with no failed tests.

- [ ] **Step 2: Run frontend focused and full verification**

Run:

```bash
cd frontend
npm run lint
npm test -- --run
npm run build
```

Expected: exit 0 with no failed tests, type errors, or build errors.

- [ ] **Step 3: Verify migration and security invariants**

Inspect the rendered V29 migration and application diff to confirm no plaintext token column, raw-token logging, secret value, family-wide user revocation on reuse, unbounded replay ciphertext, or absolute-lifetime extension remains.

- [ ] **Step 4: Review Git scope**

Run `git status --short`, `git diff --check`, and `git diff --stat`. Confirm only refresh-rotation implementation, tests, configuration, and approved docs are present.

- [ ] **Step 5: Commit any final verification-only corrections**

Use a narrowly scoped Conventional Commit only if verification required a real correction. Do not create an empty commit.
