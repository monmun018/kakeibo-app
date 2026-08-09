# Mail Import MVP Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Deliver user-triggered Gmail-central-mailbox import with explicit Mercari candidate review and Ledger transaction confirmation.

**Architecture:** Add `kakeibo.contexts.imports.mail` as a standalone hexagonal package under Imports. Application/domain own state and ports; Gmail, Mercari, JPA, RabbitMQ and Ledger are adapters. Persist a run/outbox event atomically, process each message outside a database transaction then persist its outcome in its own short transaction.

**Tech Stack:** Java 25, Spring Boot 4, JPA/Flyway, RabbitMQ, Micrometer, Gmail API, Jakarta Mail/MIME parsing, JUnit/Mockito/ArchUnit, Next.js, TypeScript, Vitest, Tailwind.

## Global Constraints

- Keep Mail Import separate from PDF Import and Receipt OCR; do not make a generic candidate framework.
- `MAIL_IMPORT_ENABLED=false` by default. Mailbox/OAuth credentials are environment or secret-store values, never source/database/logs; requested Gmail permission is `gmail.readonly`.
- Alias is CSPRNG unambiguous Base32, exactly 20 characters, no user ID, rendered from configured mailbox.
- Only explicit user action starts a run. Exclude Gmail watch, Pub/Sub, mailbox cron/polling, automatic creation, snooze, and Gmail deletion.
- Valid range wires are only `2w`, `1m`, `2m`, `3m` = 14/30/60/90 days. Return 202, fix window at request start, slice 60 seconds/100 messages, cap run at 500 messages/10 minutes, and continue only through its own outbox event.
- Gmail list page is at most 100 IDs; metadata/raw batches at most 50; raw message at most 1 MiB; decoded text part at most 256 KiB; never fetch attachment/remote resource.
- Rabbit topology is explicit: exchange `kakeibo.mail-import`, DLX `kakeibo.mail-import.dlx`, run queue `kakeibo.mail-import.run`, deletion queue `kakeibo.mail-import.transaction-deleted`, DLQ `kakeibo.mail-import.dlq`; routing keys are `mail-import.run.process` and `ledger.transaction.deleted.v1`. Both consumer queues use the DLX and dedicated listener factory with `defaultRequeueRejected=false`.
- Routing and authenticity are independent; do not parse mail body before Mercari authenticity passes.
- Support only `ID_PAYMENT`, `MASTERCARD_PAYMENT`, `CODE_PAYMENT`, `ONLINE_PAYMENT`, `MERCARD_AUTHORIZATION`; all are JPY/BigDecimal/Asia-Tokyo. Authorization creates pending, four payments posted.
- Candidate states are `PENDING_REVIEW`, `DEFERRED`, `CONFIRMED`, `DISCARDED`. Bulk takes explicit 1--50 IDs, runs one database transaction per item, and returns partial outcomes with 200.
- Source identity provider/type/providerTransactionId is immutable. Confirm requires user-owned JPY account; optional category must be user-owned expense.
- Retain runs/items 30d, terminal verification sessions 7d, message/failure audit and discarded candidates 90d; use strict `< cutoff`. Never retain raw email/header body, verification URL, Gmail token, or persistent provider tombstone.
- Preserve existing stable API-error envelope, all PDF/Receipt behavior, Java Javadoc requirements, frontend 14px sidebar labels, NotificationProvider policy, and data-table policy.

---

## File Structure

| Area | Exact locations | Responsibility |
|---|---|---|
| Domain/ports | exact files listed in Tasks 2 and 8 | framework-free states, values and boundaries |
| Persistence | `backend/src/main/resources/db/migration/V30__create_mail_import_mvp.sql` plus exact files in Task 3 | six tables, constraints, JPA mappings, cursor/lease storage |
| Adapters | exact files listed in Tasks 5, 6 and 8 | external contracts only |
| Workflow | exact files listed in Task 7 | command/query orchestration and outbox |
| API/UI | exact files listed in Tasks 9 and 10 | authenticated contract, BFF redirect, UI |

## Shared Interfaces

```java
public record ImportWindow(OffsetDateTime receivedAfter, OffsetDateTime receivedBefore) {}
public record EmailSearchRequest(String deliveredTo, ImportWindow window, String pageToken) {}
public record EmailPage(List<String> externalMessageIds, String nextPageToken) {}
public record ExternalEmailMetadata(String externalMessageId, OffsetDateTime internalDate,
    List<String> normalizedDeliveryRecipients, long rawSizeBytes,
    HeaderAuthenticationEvidence authenticationEvidence) {}
public record HeaderAuthenticationEvidence(String normalizedFrom, List<String> headerNames,
    String outerDkimDomain, boolean outerDkimPass, boolean dmarcPass, boolean dmarcAligned,
    boolean identityAmbiguous) {}
public record ExternalEmail(String externalMessageId, OffsetDateTime internalDate,
    List<String> normalizedDeliveryRecipients, HeaderAuthenticationEvidence authenticationEvidence,
    String sourceMessageFingerprint, String subject, String plainText, String sanitizedHtmlText) {}
public interface EmailInboxPort {
  EmailPage search(EmailSearchRequest request);
  List<ExternalEmailMetadata> getMetadataBatch(List<String> externalMessageIds);
  List<ExternalEmail> getRawMessageBatch(List<String> externalMessageIds);
}
public record ProviderProbeResult(String provider, boolean supported) {}
public sealed interface ProviderProcessingResult permits Parsed, AuthenticityFailed,
    UnsupportedMessageType, ParseFailed {}
public record Parsed(String provider, String providerMessageType, String providerTransactionId,
    BigDecimal amount, Currency currency, OffsetDateTime occurredAt, LocalDate transactionDate,
    String merchant, String paymentMethod, Map<String, BigDecimal> fundingBreakdown,
    String postingStatus) implements ProviderProcessingResult {}
public record AuthenticityFailed() implements ProviderProcessingResult {}
public record UnsupportedMessageType() implements ProviderProcessingResult {}
public record ParseFailed() implements ProviderProcessingResult {}
public interface MailImportProvider { ProviderProbeResult probe(ExternalEmail email); ProviderProcessingResult process(ExternalEmail email); }
public record CandidateReviewUpdate(BigDecimal amount, LocalDate transactionDate, String merchant,
    UUID accountId, UUID categoryId, String note) {}
public record MailTransactionCreationRequest(UUID candidateId, int confirmationGeneration, UUID userId,
    UUID accountId, UUID categoryId, BigDecimal amount, LocalDate transactionDate, String merchant,
    String note, String postingStatus, String providerTransactionId,
    String sourceMessageFingerprint) {}
public interface MailTransactionCreationPort { UUID create(MailTransactionCreationRequest request); }
public record TransactionDeletedV1(UUID eventId, UUID transactionId, UUID userId, OffsetDateTime deletedAt) {}
public enum MessageOutcome { CANDIDATE_CREATED, DUPLICATE_MESSAGE, EXISTING_PENDING, EXISTING_DEFERRED, DUPLICATE_CONFIRMED, DISCARDED_RECENTLY, AUTHENTICITY_FAILED, UNSUPPORTED_PROVIDER, UNSUPPORTED_MESSAGE_TYPE, PARSE_FAILED, ROUTING_FAILED, MESSAGE_TOO_LARGE, FAILED_RETRYABLE }
public record RetentionCutoffs(OffsetDateTime runsBefore, OffsetDateTime verificationBefore,
    OffsetDateTime auditBefore, OffsetDateTime discardedBefore) {}
public enum CandidateSort { TRANSACTION_DATE_DESC, TRANSACTION_DATE_ASC }
public record CandidateCursor(LocalDate transactionDate, OffsetDateTime createdAt, UUID id) {}
public record CandidateView(UUID id, CandidateStatus status, long version, BigDecimal amount,
    LocalDate transactionDate, String merchant, UUID accountId, UUID categoryId, String note) {}
public record ConnectionView(UUID connectionId, String forwardingAddress, ConnectionStatus status) {}
public record VerificationCheckResult(UUID sessionId, ConnectionStatus status, boolean found) {}
public record PurgeCounts(int runs, int verificationSessions, int messages, int discardedCandidates) {}
public record CandidatePage(List<CandidateView> items, CandidateCursor nextCursor, long total) {}
public record ClaimedRunSlice(UUID runId, long leaseGeneration, UUID leaseOwner, OffsetDateTime sliceDeadline,
    UUID userId, UUID connectionId, String alias, ImportWindow window, String nextPageToken,
    int processedMessageCount, int remainingMessageBudget) {}
public interface MailImportOutboxPort {
  void appendInitialRunQueued(UUID runId, UUID userId, OffsetDateTime occurredAt);
  boolean appendContinuationQueued(ClaimedRunSlice slice, OffsetDateTime occurredAt);
}
public interface TransactionDeletionOutboxPort { void append(TransactionDeletedV1 event); }
public interface MailImportRunStore {
  Optional<ClaimedRunSlice> claimSlice(UUID runId, UUID workerId, OffsetDateTime now, OffsetDateTime leaseUntil);
  boolean failRetryablyAndReleaseLeaseInNewTransaction(ClaimedRunSlice slice, int attemptCount, OffsetDateTime nextAttemptAt, FailureClass failureClass);
  boolean completeAndAppendContinuationInNewTransaction(ClaimedRunSlice slice, String nextPageToken, RunStatus status, OffsetDateTime now);
  Optional<MailImportRun> claimEligibleRetryAndAppendInNewTransaction(UUID runId, OffsetDateTime now);
}
public interface MailImportRunItemStore {
  boolean recordOutcomeInNewTransaction(ClaimedRunSlice slice, String externalMessageId, String fingerprint,
      MessageOutcome outcome, String failureCode, Parsed parsedCandidate);
}
public enum FailureClass { NONE, GMAIL_TRANSIENT, GMAIL_PERMANENT }
```

`sourceMessageFingerprint` is computed once by the Gmail adapter during raw-message handling, stored by `MailImportMessageEntity`, then passed unchanged to candidate creation and the Ledger source-metadata bridge. Application records above never carry Gmail SDK types.

### Task 1: Establish only the Gmail adapter test infrastructure

**Files:**
- Create: `backend/src/test/java/kakeibo/contexts/imports/mail/infrastructure/gmail/GmailMimeFixtureContractTest.java`
- Create: `backend/src/test/resources/mail-import/gmail/forwarded-id.eml`, `backend/src/test/resources/mail-import/gmail/malformed-multipart.eml`, `backend/src/test/resources/mail-import/gmail/oversized-part.eml`, `backend/src/test/resources/mail-import/gmail/README.md`
- Create: `docs/30_operations/mail-import-external-contract-gates.md`
- Modify: `backend/build.gradle`

**Interfaces:**
- Produces: deterministic MIME fixtures, a separately executable tagged task, and a gate protocol consumed after Tasks 5, 9 and 10 are implemented.
- Consumes: no mailbox credential or browser. This task does not claim any external acceptance result.

- [ ] **Step 1: Write the failing gate separation test**

```java
class GmailMimeFixtureContractTest {
  @Test void fixtureContainsNoOauthTokenOrVerificationUrl() {
    String fixture = load("mail-import/gmail/forwarded-id.eml");
    assertThat(fixture).doesNotContain("ya29.").doesNotContain("accounts.google.com");
  }
}
```

- [ ] **Step 2: Run it to prove live integration is not normal CI**

Run: `cd backend && ./gradlew test --tests '*GmailMimeFixtureContractTest'`

Expected: FAIL because the fixture and `GmailMimeFixtureContractTest` do not exist.

- [ ] **Step 3: Add Gmail/MIME dependencies and exclude tagged live tests from normal test execution**

In the existing Groovy file `backend/build.gradle`, add exact dependencies compatible with Groovy Gradle/Spring Boot 4 and the exact tag tasks:

```groovy
implementation 'com.google.api-client:google-api-client:2.7.2'
implementation 'com.google.oauth-client:google-oauth-client-jetty:1.39.0'
implementation 'com.google.apis:google-api-services-gmail:v1-rev20240520-2.0.0'
implementation 'org.eclipse.angus:angus-mail:2.0.3'
tasks.named('test') {
    useJUnitPlatform { excludeTags 'live-gmail' }
}
tasks.register('liveGmailTest', Test) {
    group = 'verification'
    description = 'Runs separately authorized Gmail/browser contract gates.'
    testClassesDirs = sourceSets.test.output.classesDirs
    classpath = sourceSets.test.runtimeClasspath
    useJUnitPlatform { includeTags 'live-gmail' }
    filter { failOnNoMatchingTests = true }
    afterSuite { descriptor, result ->
        if (descriptor.parent == null && result.testCount == 0) throw new GradleException('liveGmailTest found zero @Tag(live-gmail) tests')
    }
    shouldRunAfter tasks.named('test')
}
```

Do not add a scheduler or a live credential to this task.

- [ ] **Step 4: Implement the live-gate harness and operations record**

Use the complete `RedactedGmailEvidence`, `GateStatus`, and `RedactedGateSubresult` records defined in Task 12; Task 1 creates only fixtures and does not compile the live harness.

Create only the three named redacted parser fixtures from authorized supplied samples after replacing addresses, message IDs, URLs, merchant values and transaction IDs with synthetic values; `forwarded-id.eml` retains forwarding/auth header structure only. Document authorization/anonymization in README. Mark every live gate `NOT EXECUTED` at this stage.

- [ ] **Step 5: Run automated and external commands separately**

Run: `cd backend && ./gradlew test --tests '*GmailMimeFixtureContractTest'`

Expected: PASS; normal `test` excludes `live-gmail` through Groovy `excludeTags`.

Run: `cd backend && ./gradlew liveGmailTest`

Expected: FAIL with `liveGmailTest found zero @Tag(live-gmail) tests` before Task 12 creates the tagged harness; do not run this command as a passing gate until Task 12.

- [ ] **Step 6: Commit**

```bash
git add backend/build.gradle backend/src/test/java/kakeibo/contexts/imports/mail/infrastructure/gmail/GmailMimeFixtureContractTest.java backend/src/test/resources/mail-import/gmail/README.md docs/30_operations/mail-import-external-contract-gates.md
git commit -m "test(mail-import): add gmail contract gates"
```

### Task 2: Implement framework-free domain models and ports

**Files:**
- Create: `backend/src/main/java/kakeibo/contexts/imports/mail/domain/connection/MailImportConnection.java`, `backend/src/main/java/kakeibo/contexts/imports/mail/domain/run/MailImportRange.java`, `backend/src/main/java/kakeibo/contexts/imports/mail/domain/run/MailImportRun.java`, `backend/src/main/java/kakeibo/contexts/imports/mail/domain/candidate/MailImportCandidate.java`
- Create: `backend/src/main/java/kakeibo/contexts/imports/mail/application/port/EmailInboxPort.java`, `backend/src/main/java/kakeibo/contexts/imports/mail/application/port/MailImportProvider.java`, `backend/src/main/java/kakeibo/contexts/imports/mail/application/port/MailTransactionCreationPort.java`, `backend/src/main/java/kakeibo/contexts/imports/mail/application/port/MailImportOutboxPort.java`
- Create: `backend/src/main/java/kakeibo/contexts/imports/mail/application/port/MailImportRunStore.java`, `backend/src/main/java/kakeibo/contexts/imports/mail/application/port/MailImportRunItemStore.java`, `backend/src/main/java/kakeibo/contexts/ledger/transaction/application/TransactionDeletedV1.java`
- Test: `backend/src/test/java/kakeibo/contexts/imports/mail/domain/connection/MailImportConnectionTest.java`, `backend/src/test/java/kakeibo/contexts/imports/mail/domain/run/MailImportRunTest.java`, `backend/src/test/java/kakeibo/contexts/imports/mail/domain/candidate/MailImportCandidateTest.java`

**Interfaces:**
- Produces: every shared record/enum/port in the Shared Interfaces section, including `MailImportRunStore`, `MailImportRunItemStore`, `TransactionDeletedV1`, `FailureClass`, `MessageOutcome`, cursor/page types and `RetentionCutoffs`; later tasks introduce no undeclared symbol.
- Consumes: nothing from Spring/JPA/Gmail/Mercari; `TransactionDeletedV1` is the inward Ledger application contract and does not depend on Mail Import.

- [ ] **Step 1: Write failing transition/range/version tests**

```java
@Test void rangeUsesFixedRequestStartWindow() {
  var started = OffsetDateTime.parse("2026-08-09T12:00:00Z");
  assertThat(MailImportRange.TWO_WEEKS.windowAt(started))
      .isEqualTo(new ImportWindow(started.minusDays(14), started));
}
```

- [ ] **Step 2: Run focused tests**

Run: `cd backend && ./gradlew test --tests 'kakeibo.contexts.imports.mail.domain.*'`

Expected: FAIL with missing domain symbols.

- [ ] **Step 3: Implement exact invariants and types**

```java
public enum MailImportRange {
  TWO_WEEKS("2w", 14), ONE_MONTH("1m", 30),
  TWO_MONTHS("2m", 60), THREE_MONTHS("3m", 90);
}
public record MailTransactionCreationRequest(UUID candidateId, int confirmationGeneration,
    UUID userId, UUID accountId, UUID categoryId, BigDecimal amount,
    LocalDate transactionDate, String merchant, String note, String postingStatus,
    String providerTransactionId, String sourceMessageFingerprint) {}
```

Implement connection states `ADDRESS_ISSUED -> VERIFICATION_READY -> VERIFICATION_OPENED -> SETUP_READY -> ACTIVE`, terminal `DISABLED/ROTATED`, candidate state rules, all approved message outcomes, and matching transaction-delete conditional transition.

- [ ] **Step 4: Run focused verification**

Run: `cd backend && ./gradlew test --tests 'kakeibo.contexts.imports.mail.domain.*' spotlessCheck`

Expected: PASS; invalid ranges, stale versions and invalid transitions reject.

- [ ] **Step 5: Commit**

```bash
git add backend/src/main/java/kakeibo/contexts/imports/mail backend/src/test/java/kakeibo/contexts/imports/mail/domain
git commit -m "feat(mail-import): add domain state machines and ports"
```

### Task 3: Add schema, durable constraints, leases and cursor persistence

**Files:**
- Create: `backend/src/main/resources/db/migration/V30__create_mail_import_mvp.sql`
- Create: `backend/src/main/java/kakeibo/contexts/imports/mail/infrastructure/persistence/{MailImportConnectionEntity,MailImportVerificationSessionEntity,MailImportRunEntity,MailImportMessageEntity,MailImportRunItemEntity,MailImportCandidateEntity}.java`
- Create: `backend/src/main/java/kakeibo/contexts/imports/mail/infrastructure/persistence/{MailImportConnectionRepository,MailImportVerificationSessionRepository,MailImportRunRepository,MailImportMessageRepository,MailImportRunItemRepository,MailImportCandidateRepository}.java`
- Create: `backend/src/main/java/kakeibo/contexts/imports/mail/infrastructure/persistence/JpaMailImportRunStore.java`, `backend/src/main/java/kakeibo/contexts/imports/mail/infrastructure/persistence/JpaMailImportRunItemStore.java`, `backend/src/main/java/kakeibo/contexts/imports/mail/infrastructure/persistence/JpaMailImportCandidateStore.java`
- Test: `backend/src/test/java/kakeibo/contexts/imports/mail/infrastructure/persistence/JpaMailImportRunStoreIntegrationTest.java`

**Interfaces:**
- Consumes: Task 2 authoritative run/run-item/outbox ports.
- Produces: only `ClaimedRunSlice claimSlice(UUID,UUID,OffsetDateTime,OffsetDateTime)`, boolean fenced writes, candidate lookup/page and `PurgeCounts purgeBefore(RetentionCutoffs)`.

- [ ] **Step 1: Write failing persistence tests**

```java
@Test void providerEventIsUniquePerUserProviderTypeAndProviderTransactionId() {
  assertThatThrownBy(() -> insertSameProviderEventTwice()).isInstanceOf(DataIntegrityViolationException.class);
}
@Test void duplicateRunFingerprintDoesNotDoubleCountSummary() {
  assertThat(runItemStore.recordOutcomeInNewTransaction(slice, messageId, fingerprint, CANDIDATE_CREATED, null, parsed)).isTrue();
  assertThat(runItemStore.recordOutcomeInNewTransaction(slice, messageId, fingerprint, CANDIDATE_CREATED, null, parsed)).isFalse();
}
@Test void cursorDoesNotSkipAfterEarlierMutation() {
  assertThat(store.findPage(userId, PENDING_REVIEW, cursor, 2, DESC).items()).extracting(CandidateView::id)
      .containsExactly(second.id(), third.id());
}
@Test void purgeKeepsRecordAtExactCutoff() {
  assertThat(store.purgeBefore(new RetentionCutoffs(cutoff, cutoff, cutoff, cutoff)))
      .isEqualTo(new PurgeCounts(0, 0, 0, 0));
}
```

- [ ] **Step 2: Run them**

Run: `cd backend && ./gradlew test --tests '*JpaMailImportRunStoreIntegrationTest'`

Expected: FAIL because `mail_import_*` schema/repositories do not exist.

- [ ] **Step 3: Create the six-table Flyway schema and JPA mappings**

Create exactly six tables: `mail_import_connections`, `mail_import_verification_sessions`, `mail_import_runs`, `mail_import_messages`, `mail_import_run_items`, `mail_import_candidates`. Each direct `user_id` FK references `users(id) ON DELETE CASCADE`; `account_id` and `category_id` are nullable unrestricted FKs because ownership/type/currency are application validations at confirm time, while `source_message_id` is nullable `ON DELETE SET NULL`. Add candidate `@Version`, run lease/page/retry/deadline fields, `UNIQUE(run_id,message_fingerprint)`, and `UNIQUE(user_id,provider,provider_message_type,provider_transaction_id)`. No raw MIME/header/body/URL/token column.

```sql
CREATE TABLE mail_import_connections (id UUID PRIMARY KEY, user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE, import_id VARCHAR(20) NOT NULL CHECK (import_id ~ '^[A-Z2-7]{20}$'), status VARCHAR(32) NOT NULL, created_at TIMESTAMPTZ NOT NULL, rotated_at TIMESTAMPTZ, disabled_at TIMESTAMPTZ, UNIQUE (import_id));
CREATE UNIQUE INDEX uq_mail_import_connection_current_user ON mail_import_connections(user_id) WHERE status <> 'DISABLED' AND status <> 'ROTATED';
CREATE TABLE mail_import_verification_sessions (id UUID PRIMARY KEY, connection_id UUID NOT NULL REFERENCES mail_import_connections(id) ON DELETE CASCADE, message_id VARCHAR(255), link_fingerprint CHAR(64), redirect_nonce_hash CHAR(64), redirect_nonce_expires_at TIMESTAMPTZ, redirect_nonce_consumed_at TIMESTAMPTZ, expires_at TIMESTAMPTZ NOT NULL, consumed_at TIMESTAMPTZ, terminal_at TIMESTAMPTZ, created_at TIMESTAMPTZ NOT NULL, CHECK ((redirect_nonce_hash IS NULL) = (redirect_nonce_expires_at IS NULL)));
CREATE TABLE mail_import_runs (id UUID PRIMARY KEY, connection_id UUID NOT NULL REFERENCES mail_import_connections(id) ON DELETE CASCADE, user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE, range VARCHAR(2) NOT NULL CHECK (range IN ('2w','1m','2m','3m')), status VARCHAR(32) NOT NULL CHECK (status IN ('QUEUED','RUNNING','SUCCEEDED','PARTIAL','FAILED_RETRYABLE','FAILED_PERMANENT','TIMED_OUT')), received_after TIMESTAMPTZ NOT NULL, received_before TIMESTAMPTZ NOT NULL CHECK (received_before > received_after), next_page_token TEXT, attempt_count INT NOT NULL DEFAULT 0 CHECK (attempt_count BETWEEN 0 AND 3), next_attempt_at TIMESTAMPTZ, failure_class VARCHAR(32), lease_owner UUID, lease_until TIMESTAMPTZ, lease_generation BIGINT NOT NULL DEFAULT 0, deadline_at TIMESTAMPTZ NOT NULL CHECK (deadline_at > received_before), created_at TIMESTAMPTZ NOT NULL, updated_at TIMESTAMPTZ NOT NULL);
CREATE UNIQUE INDEX uq_mail_import_active_run ON mail_import_runs(connection_id) WHERE status IN ('QUEUED','RUNNING','FAILED_RETRYABLE');
CREATE TABLE mail_import_messages (id UUID PRIMARY KEY, user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE, external_message_id VARCHAR(255) NOT NULL, message_fingerprint CHAR(64) NOT NULL, internal_date TIMESTAMPTZ NOT NULL, normalized_recipients_json JSONB NOT NULL, authentication_evidence_json JSONB NOT NULL, outcome VARCHAR(40) NOT NULL, failure_code VARCHAR(64), audit_expires_at TIMESTAMPTZ NOT NULL, created_at TIMESTAMPTZ NOT NULL, UNIQUE (user_id,message_fingerprint));
CREATE TABLE mail_import_run_items (id UUID PRIMARY KEY, run_id UUID NOT NULL REFERENCES mail_import_runs(id) ON DELETE CASCADE, message_fingerprint CHAR(64) NOT NULL, outcome VARCHAR(40) NOT NULL, created_at TIMESTAMPTZ NOT NULL, UNIQUE(run_id,message_fingerprint));
CREATE TABLE mail_import_candidates (id UUID PRIMARY KEY, user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE, source_message_id UUID REFERENCES mail_import_messages(id) ON DELETE SET NULL, source_message_fingerprint CHAR(64) NOT NULL, provider VARCHAR(32) NOT NULL, provider_message_type VARCHAR(64) NOT NULL, provider_transaction_id VARCHAR(255) NOT NULL, amount NUMERIC(19,2) NOT NULL CHECK (amount > 0), currency VARCHAR(3) NOT NULL CHECK (currency='JPY'), occurred_at TIMESTAMPTZ NOT NULL, transaction_date DATE NOT NULL, merchant VARCHAR(255) NOT NULL, payment_method VARCHAR(128), funding_breakdown_json JSONB NOT NULL DEFAULT '{}'::jsonb, note VARCHAR(500), account_id UUID REFERENCES accounts(id) ON DELETE SET NULL, category_id UUID REFERENCES categories(id) ON DELETE SET NULL, posting_status VARCHAR(16) NOT NULL CHECK (posting_status IN ('posted','pending')), status VARCHAR(32) NOT NULL, defer_reason VARCHAR(64), version BIGINT NOT NULL DEFAULT 0, confirmation_generation INT NOT NULL DEFAULT 1 CHECK (confirmation_generation > 0), active_transaction_id UUID, last_confirmed_transaction_id UUID, discarded_at TIMESTAMPTZ, created_at TIMESTAMPTZ NOT NULL, updated_at TIMESTAMPTZ NOT NULL, UNIQUE(user_id,provider,provider_message_type,provider_transaction_id));
CREATE INDEX ix_mail_import_candidate_cursor ON mail_import_candidates(user_id,status,transaction_date DESC,created_at DESC,id DESC);
ALTER TABLE mail_import_candidates ADD CONSTRAINT fk_mail_import_candidate_active_transaction FOREIGN KEY (active_transaction_id) REFERENCES transactions(id) ON DELETE SET NULL;
ALTER TABLE mail_import_candidates ADD CONSTRAINT fk_mail_import_candidate_last_transaction FOREIGN KEY (last_confirmed_transaction_id) REFERENCES transactions(id) ON DELETE SET NULL;
CREATE INDEX ix_mail_import_candidate_active_transaction ON mail_import_candidates(active_transaction_id) WHERE active_transaction_id IS NOT NULL;
CREATE INDEX ix_mail_import_run_retry_eligible ON mail_import_runs(next_attempt_at) WHERE status='FAILED_RETRYABLE' AND attempt_count < 3;
CREATE INDEX ix_mail_import_run_history ON mail_import_runs(user_id,created_at DESC);
CREATE INDEX ix_mail_import_verification_expiry ON mail_import_verification_sessions(expires_at) WHERE consumed_at IS NULL;
CREATE UNIQUE INDEX uq_mail_import_redirect_nonce_hash ON mail_import_verification_sessions(redirect_nonce_hash) WHERE redirect_nonce_hash IS NOT NULL;
CREATE INDEX ix_mail_import_message_retention ON mail_import_messages(audit_expires_at);
CREATE INDEX ix_mail_import_discarded_retention ON mail_import_candidates(discarded_at) WHERE status='DISCARDED';
```

Add Flyway integration assertions using `DatabaseMetaData`: table count is six, `uq_mail_import_connection_current_user` and `uq_mail_import_active_run` exist, every direct user FK has delete rule CASCADE, message source delete rule is SET NULL, account/category delete rules are SET NULL, and candidate columns `occurred_at`, `payment_method`, `funding_breakdown_json`, `note`, `posting_status`, `defer_reason` plus message evidence/failure columns are present and non-null where specified. Add mapper integration test that stores a Parsed value then reloads identical occurredAt/paymentMethod/fundingBreakdown/note/postingStatus.

- [ ] **Step 4: Implement deterministic cursor and lease queries**

```java
List<MailImportCandidateEntity> findPage(UUID userId, CandidateStatus status,
    CandidateCursor cursor, int limit, CandidateSort sort);
Optional<ClaimedRunSlice> claimSlice(UUID runId, UUID workerId, OffsetDateTime now, OffsetDateTime leaseUntil);
```

Use `transactionDate, createdAt, id` tuple ordering, reverse full tuple for ascending, fetch limit+1, and claim only an unleased/expired non-terminal run.

- [ ] **Step 5: Verify schema behavior**

Run: `cd backend && ./gradlew test --tests '*JpaMailImportRunStoreIntegrationTest'`

Expected: PASS; concurrent duplicate event gives one candidate and exact-boundary retention remains.

- [ ] **Step 6: Commit**

```bash
git add backend/src/main/resources/db/migration/V30__create_mail_import_mvp.sql backend/src/main/java/kakeibo/contexts/imports/mail/infrastructure/persistence backend/src/test/java/kakeibo/contexts/imports/mail/infrastructure/persistence
git commit -m "feat(mail-import): persist runs messages and candidates"
```

### Task 4: Build connection onboarding, routing and configuration guard

**Files:**
- Create: `backend/src/main/java/kakeibo/contexts/imports/mail/application/{MailImportConnectionService,EmailRoutingResolver}.java`
- Create: `backend/src/main/java/kakeibo/platform/config/MailImportProperties.java`
- Modify: `backend/src/main/java/kakeibo/platform/config/BffSecretStartupValidator.java`
- Modify: `backend/src/main/java/kakeibo/api/controller/GlobalExceptionHandler.java`
- Test: `backend/src/test/java/kakeibo/contexts/imports/mail/application/MailImportConnectionServiceTest.java`
- Test: `backend/src/test/java/kakeibo/platform/config/MailImportPropertiesTest.java`

**Interfaces:**
- Produces: `ConnectionView createOrGet(UUID)`, `VerificationCheckResult checkVerification(UUID)`, `URI consumeVerificationRedirect(UUID,UUID)`, `void markSetupComplete(UUID)`, `ConnectionView rotate(UUID)`.
- Consumes: Tasks 1--3.

- [ ] **Step 1: Write failing security tests**

```java
@Test void generatedAliasIsTwentyBase32CharactersAndDoesNotContainUserId() {
  assertThat(service.createOrGet(userId).forwardingAddress()).matches("^kakeibo\\.dev\\+[A-Z2-7]{20}@gmail\\.com$");
}
@Test void expiredSessionCannotBeConsumed() {
  assertThatThrownBy(() -> service.consumeVerificationRedirect(userId, expiredSessionId))
      .isInstanceOf(MailImportVerificationExpiredException.class);
}
@Test void ambiguousDeliveryEvidenceDoesNotResolveConnection() {
  assertThat(resolver.resolve(List.of(aliasA, aliasB))).isEmpty();
}
```

- [ ] **Step 2: Run focused tests**

Run: `cd backend && ./gradlew test --tests '*MailImportConnectionServiceTest' --tests '*MailImportPropertiesTest'`

Expected: FAIL because service/settings are absent.

- [ ] **Step 3: Implement secure connection and verification**

Use `SecureRandom`; only one non-disabled/non-rotated connection per user; retain rotated row for audit. On check require exact alias/newer-than-connection message and persist only Gmail ID/time/link fingerprint. On consume lock one-time 10-minute session, reload evidence, require HTTPS exact allowlisted host, reject userinfo and cross-host redirects, mark used, return URI. Implement `EmailRoutingResolver` from live-gate evidence rather than sole `To`.

- [ ] **Step 4: Add stable error mapping**

Map typed exceptions to `MAIL_IMPORT_CONNECTION_NOT_READY`, `MAIL_IMPORT_VERIFICATION_NOT_FOUND`, `MAIL_IMPORT_VERIFICATION_EXPIRED`; disabled uses existing feature-disabled response. Logs contain only internal IDs/outcome.

- [ ] **Step 5: Verify**

Run: `cd backend && ./gradlew test --tests '*MailImportConnectionServiceTest' --tests '*MailImportPropertiesTest' --tests '*GlobalErrorContractTest'`

Expected: PASS with no raw external values in assertions/logs.

- [ ] **Step 6: Commit**

```bash
git add backend/src/main/java/kakeibo/contexts/imports/mail/application backend/src/main/java/kakeibo/platform/config/MailImportProperties.java backend/src/main/java/kakeibo/platform/config/BffSecretStartupValidator.java backend/src/main/java/kakeibo/api/controller/GlobalExceptionHandler.java backend/src/test/java/kakeibo/contexts/imports/mail/application backend/src/test/java/kakeibo/platform/config/MailImportPropertiesTest.java
git commit -m "feat(mail-import): add secure connection onboarding"
```

### Task 5: Implement bounded Gmail adapter and safe MIME decoder

**Files:**
- Create: `backend/src/main/java/kakeibo/contexts/imports/mail/infrastructure/gmail/{GmailInboxAdapter,GmailOAuthClientFactory,GmailMimeDecoder}.java`
- Test: `backend/src/test/java/kakeibo/contexts/imports/mail/infrastructure/gmail/{GmailInboxAdapterTest,GmailMimeDecoderTest}.java`
- Test resources: `backend/src/test/resources/mail-import/gmail/*.eml`

**Interfaces:**
- Consumes: `EmailInboxPort`, Task 1 evidence, Task 4 properties.
- Produces: all `EmailInboxPort` methods and typed retryable `GmailUnavailableException`.

- [ ] **Step 1: Write failing mocked transport/MIME tests**

```java
@Test void searchUsesDeliveredToAndEpochSeconds() {
  adapter.search(new EmailSearchRequest(alias, new ImportWindow(after, before), null));
  verify(gmailMessages).list("me").setQ("deliveredto:" + alias + " after:" + after.toEpochSecond() + " before:" + before.toEpochSecond());
}
@Test void rawBatchNeverExceedsFiftyAndOversizedMetadataSkipsRaw() {
  assertThat(adapter.fetchEligibleRaw(metadataWithOneOversized)).hasSize(50);
  verify(gmailMessages, never()).get("me", oversizedId);
}
@Test void malformedMimeProducesSanitizedEmptyFallback() {
  assertThat(decoder.decode(malformedRaw).plainText()).isEmpty();
}
```

- [ ] **Step 2: Run tests**

Run: `cd backend && ./gradlew test --tests '*GmailInboxAdapterTest' --tests '*GmailMimeDecoderTest'`

Expected: FAIL with missing adapter/decoder.

- [ ] **Step 3: Implement exact Gmail query and limits**

```java
String query = "deliveredto:" + alias + " after:" + after.toEpochSecond()
    + " before:" + before.toEpochSecond();
```

List 100 IDs maximum, fetch metadata first, re-check recipient/internal date/size, fetch RAW only eligible IDs in batches <=50. Decode text/plain first and sanitized HTML fallback; cap sizes before materialization; no attachment/resource fetch; Gmail SDK types never leave adapter.

- [ ] **Step 4: Add observability**

Register `kakeibo_mail_import_gmail_requests_total{operation,outcome}` and `kakeibo_mail_import_gmail_duration_seconds{operation}`, where operations are only list/metadata/raw/refresh. Assert code never logs recipient/body/URL/token.

- [ ] **Step 5: Verify**

Run: `cd backend && ./gradlew test --tests '*GmailInboxAdapterTest' --tests '*GmailMimeDecoderTest'`

Expected: PASS; all batches <=50 and oversized message is a safe typed result.

- [ ] **Step 6: Commit**

```bash
git add backend/src/main/java/kakeibo/contexts/imports/mail/infrastructure/gmail backend/src/test/java/kakeibo/contexts/imports/mail/infrastructure/gmail backend/src/test/resources/mail-import/gmail
git commit -m "feat(mail-import): add bounded gmail inbox adapter"
```

### Task 6: Implement Mercari trust, classifier and strict parser

**Files:**
- Create: `backend/src/main/java/kakeibo/contexts/imports/mail/infrastructure/provider/mercari/{MercariProviderAdapter,MercariAuthenticityPolicy,MercariMessageParser}.java`
- Test: `backend/src/test/java/kakeibo/contexts/imports/mail/infrastructure/provider/mercari/MercariProviderAdapterTest.java`
- Test resources: `backend/src/test/resources/mail-import/mercari/{id-payment,mastercard-payment,code-payment,online-payment,mercard-authorization}.eml`

**Interfaces:**
- Consumes: `MailImportProvider`, `ExternalEmail`, Task 1 iD evidence.
- Produces: `ProviderProcessingResult.Parsed` with immutable event identity/funding breakdown/posting status.

- [ ] **Step 1: Write five parser and authenticity-failure tests**

```java
@ParameterizedTest @MethodSource("supportedFixtures")
void parsesRequiredLabelsAndJpyFields(String fixture, String type, String postingStatus) {
  Parsed parsed = assertInstanceOf(Parsed.class, provider.process(loadFixture(fixture)));
  assertThat(parsed.providerMessageType()).isEqualTo(type);
  assertThat(parsed.currency()).isEqualTo(Currency.JPY);
  assertThat(parsed.postingStatus()).isEqualTo(postingStatus);
}
@Test void dkimFailureReturnsAuthenticityFailedBeforeParserCall() {
  assertThat(provider.process(withDkimFailure(validEmail))).isInstanceOf(AuthenticityFailed.class);
  verify(parser, never()).parse(any());
}
```

- [ ] **Step 2: Run test**

Run: `cd backend && ./gradlew test --tests '*MercariProviderAdapterTest'`

Expected: FAIL because provider/fixtures are absent.

- [ ] **Step 3: Implement trust-first strict parsing**

```java
public ProviderProcessingResult process(ExternalEmail email) {
  if (!authenticityPolicy.isTrusted(email)) return new AuthenticityFailed();
  return parser.parse(email);
}
```

Require allowlisted normalized From, trusted outer DKIM pass for `mercari.jp`, aligned DMARC pass, no identity ambiguity; SPF/ARC/support headers do not replace these. Normalize subject NFKC/whitespace; require subject plus labels; parse `取引番号`, JPY amount, Tokyo timestamp and explicit `ポイント`/`残高`/`クレジット` funding fields. Never guess amount/date; unknown is unsupported, missing supported fields is parse failed.

- [ ] **Step 4: Verify**

Run: `cd backend && ./gradlew test --tests '*MercariProviderAdapterTest'`

Expected: PASS; five exact types/statuses and untrusted messages create no parsed result.

- [ ] **Step 5: Commit**

```bash
git add backend/src/main/java/kakeibo/contexts/imports/mail/infrastructure/provider/mercari backend/src/test/java/kakeibo/contexts/imports/mail/infrastructure/provider/mercari backend/src/test/resources/mail-import/mercari
git commit -m "feat(mail-import): parse trusted mercari notifications"
```

### Task 7: Implement runs, outbox continuation, worker and retention

**Files:**
- Create: `backend/src/main/java/kakeibo/contexts/imports/mail/application/MailImportRunService.java`, `backend/src/main/java/kakeibo/contexts/imports/mail/application/ProcessMailImportRunUseCase.java`
- Create: `backend/src/main/java/kakeibo/contexts/imports/mail/infrastructure/messaging/MailImportRabbitConfig.java`, `backend/src/main/java/kakeibo/contexts/imports/mail/infrastructure/messaging/MailImportMessagingProperties.java`, `backend/src/main/java/kakeibo/contexts/imports/mail/infrastructure/messaging/MailImportEventOutboxAdapter.java`, `backend/src/main/java/kakeibo/contexts/imports/mail/infrastructure/messaging/MailImportOutboxPublisherJob.java`, `backend/src/main/java/kakeibo/contexts/imports/mail/infrastructure/messaging/MailImportRunConsumer.java`, `backend/src/main/java/kakeibo/contexts/imports/mail/infrastructure/messaging/MailImportRunQueuedEvent.java`
- Create: `backend/src/main/java/kakeibo/contexts/imports/mail/infrastructure/maintenance/MailImportRetentionJob.java`
- Test: `backend/src/test/java/kakeibo/contexts/imports/mail/{application/MailImportRunServiceIntegrationTest,application/ProcessMailImportRunUseCaseTest,infrastructure/messaging/MailImportRabbitConfigTest,infrastructure/messaging/MailImportEventOutboxAdapterTest,infrastructure/maintenance/MailImportRetentionJobTest}.java`

**Interfaces:**
- Produces: `CreateRunResult createOrReuseRun(UUID,MailImportRange)`, `void process(UUID)`, `MailImportRunQueuedEvent(UUID runId)`.
- Consumes: Tasks 2--6 and platform outbox/Rabbit patterns.

- [ ] **Step 1: Write failing durable-workflow tests**

```java
@Test void createRunAndOutboxAreAtomic() {
  assertThatThrownBy(() -> service.createOrReuseRun(userId, TWO_WEEKS, failingOutbox)).isInstanceOf(IllegalStateException.class);
  assertThat(runRepository.count()).isZero();
}
@Test void doubleClickReusesActiveRun() {
  assertThat(service.createOrReuseRun(userId, TWO_WEEKS).runId())
      .isEqualTo(service.createOrReuseRun(userId, TWO_WEEKS).runId());
}
@Test void continuationKeepsRunWindowAndPageToken() {
  assertThat(reloadedRun.window()).isEqualTo(original.window());
  assertThat(reloadedRun.nextPageToken()).isEqualTo("page-2");
}
@Test void redeliveryLeaseTakeoverDoesNotDoubleCount() {
  assertThat(processTwiceAfterLeaseExpiry()).hasSize(1);
}
@Test void capIsPartialAndDeadlineIsTimedOut() {
  assertThat(runAt501.status()).isEqualTo(PARTIAL);
  assertThat(runPastDeadline.status()).isEqualTo(PARTIAL);
  assertThat(staleRunningRunAfterWatchdog.status()).isEqualTo(TIMED_OUT);
}
@Test void gmailCallRunsWithoutSpringTransaction() {
  doAnswer(call -> { assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse(); return page; }).when(inbox).search(any());
  useCase.process(runId);
}
@Test void crashAfterFirstItemThenBrokerRedeliveryPersistsOneItemPerFingerprint() {
  assertThat(processCrashThenRedelivery(runId)).extracting(RunItem::fingerprint).doesNotHaveDuplicates();
}
```

- [ ] **Step 2: Run focused tests**

Run: `cd backend && ./gradlew test --tests '*ProcessMailImportRunUseCaseTest' --tests '*MailImportEventOutboxAdapterTest'`

Expected: FAIL because service/event/consumer are absent.

- [ ] **Step 3: Implement short durable boundaries**

```java
public void process(UUID runId) {
  ClaimedRunSlice slice = runStore.claimSlice(runId, workerId, clock.now(), clock.now().plusSeconds(75)).orElse(null);
  if (slice == null) return;
  EmailPage page = inbox.search(new EmailSearchRequest(slice.alias(), slice.window(), slice.nextPageToken()));
  for (String messageId : page.externalMessageIds()) {
    ExternalEmail email = fetchValidateRouteAndRaw(run, messageId);
    ProviderProcessingResult result = provider.process(email);
    runItemStore.recordOutcomeInNewTransaction(slice, messageId, email.sourceMessageFingerprint(),
        toOutcome(result), failureCode(result), result instanceof Parsed parsed ? parsed : null);
  }
}
```

`ProcessMailImportRunUseCase.process` has no `@Transactional`. Add concrete adapters before this task: `backend/src/main/java/kakeibo/contexts/imports/mail/infrastructure/persistence/JpaMailImportRunStore.java` and `JpaMailImportRunItemStore.java`, each implementing the Task2 port using `TransactionTemplate` configured with `PROPAGATION_REQUIRES_NEW`. `MailImportRunStore` methods are `claimSlice`, `failRetryablyAndReleaseLeaseInNewTransaction`, `completeAndAppendContinuationInNewTransaction`, and `claimEligibleRetryAndAppendInNewTransaction` exactly as declared in Shared Interfaces. Gmail network/MIME calls therefore always execute with `TransactionSynchronizationManager.isActualTransactionActive()==false`.

`claimSlice` SQL accepts only `status='QUEUED' OR (status='RUNNING' AND lease_until < :now)`; it never claims `FAILED_RETRYABLE`. Only the retry dispatcher atomically changes an eligible retry to QUEUED and appends its event, after which a consumer may claim it. Initial user run creation uses `MailImportOutboxPort.appendInitialRunQueued(runId,userId,occurredAt)` in the same transaction; continuation uses fenced `appendContinuationQueued(slice,occurredAt)`. `FAILED_PERMANENT`, `PARTIAL`, `SUCCEEDED`, and `TIMED_OUT` are terminal; create-run may create a new run after them.

Persist `attempt_count INT NOT NULL DEFAULT 0`, `next_attempt_at TIMESTAMPTZ`, `failure_class VARCHAR(32)`, `lease_until TIMESTAMPTZ`, `lease_owner UUID`, `lease_generation BIGINT` on runs. Slice deadline is `min(run.deadlineAt, sliceStartedAt.plusSeconds(60))`; Gmail client connect timeout is 5 seconds and read timeout is remaining slice budget capped at 30 seconds. Claim increments lease_generation and every audit/run-item/candidate/complete write has `WHERE run_id=? AND lease_generation=?`; renew lease before 45 seconds with same generation. A stale worker whose conditional write returns zero rows stops without commit. Tests advance fixed Clock to prove stale worker cannot write after takeover. `FailureClass` is `GMAIL_TRANSIENT`, `GMAIL_PERMANENT`, `NONE`. A transient Gmail failure at attempt 1 or 2 uses Clock/Random delay `min(30, 2^(attemptCount-1)) seconds + random[0,1000)ms`, then atomically sets `FAILED_RETRYABLE`, nextAttemptAt and clears lease. Attempt 3 atomically sets terminal `FAILED_PERMANENT`, clears nextAttemptAt/lease, and emits no retry event. Permanent Gmail authentication/revocation/4xx errors immediately set terminal `FAILED_PERMANENT`. Tests cover 1->retry, 2->retry, 3->permanent, immediate permanent, and fresh create after either terminal result.

Create `backend/src/main/java/kakeibo/contexts/imports/mail/infrastructure/maintenance/MailImportRetryDispatcher.java` and test `backend/src/test/java/kakeibo/contexts/imports/mail/infrastructure/maintenance/MailImportRetryDispatcherTest.java` after `JpaMailImportRunStore` exists. Its `@Scheduled(fixedDelayString = "${mail-import.messaging.retry-dispatch-ms:1000}")` repository query is `findRetryEligibleForUpdate(OffsetDateTime now, Pageable page)` constrained by `status='FAILED_RETRYABLE' AND attempt_count < 3 AND next_attempt_at <= :now`. For each row, `claimEligibleRetryAndAppendInNewTransaction` locks it, rechecks eligibility, changes status to QUEUED, clears nextAttemptAt/failureClass, appends one outbox event, then commits. It emits no event if no row can be locked. Tests use fixed Clock/Random to assert exact delay, retry failure clears lease, dispatcher appends one event, crash after DB commit is recovered by publisher, and broker ACK after consumer return cannot leave a run stuck without either eligible retry row or durable outbox event.

`completeAndAppendContinuationInNewTransaction` atomically stores continuation token/status and appends the run queued outbox row. Crash tests cover commit-before-publish (publisher finds durable row) and duplicate publication (run lease/run-item uniqueness prevents duplicate candidate). Broker redelivery only reclaims expired lease. Before every metadata/raw network call, if slice deadline or 10-minute run deadline has passed, set `PARTIAL`; before each message, if `remainingMessageBudget==0`, set `PARTIAL`. `TIMED_OUT` is reserved for the maintenance watchdog finding stale RUNNING infrastructure work, not ordinary deadline/cap. Tests assert 499/500/501 committed run-item boundaries across continuation/redelivery and no network call after deadline/cap.

The worker algorithm is mandatory and ordered: list IDs, partition each page into chunks of at most 50, call `getMetadataBatch`; reject metadata size/deadline; resolve exactly one active alias; call `getRawMessageBatch` only for eligible chunk IDs; compute fingerprint; reject authenticity; provider parse; then `REQUIRES_NEW` audit/run-item/candidate. A routing/auth/parser failure commits audit/run item and continues. If candidate insert hits provider-event unique constraint, catch it outside the failed transaction and call a new `REQUIRES_NEW` `recordOutcomeInNewTransaction` with `EXISTING_PENDING`, `EXISTING_DEFERRED`, `DUPLICATE_CONFIRMED`, or `DISCARDED_RECENTLY` after querying candidate state. Test two workers parsing same event: one candidate insert succeeds, one writes duplicate audit/run-item, neither run fails. Mockito InOrder asserts batches never exceed 50 and raw batch excludes oversized/routing-failed IDs.

Every `JpaMailImportRunItemStore.recordOutcomeInNewTransaction`, candidate insert, message-audit insert, retry update, and continuation outbox insert starts by `SELECT 1 FROM mail_import_runs WHERE id=:runId AND lease_generation=:generation AND lease_owner=:owner AND lease_until > :now FOR UPDATE`; if absent it returns `false` and performs zero writes. Add `boolean` return to each mutation port and stop worker on false. Tests take slice A, expire/take slice B, then invoke every A mutation and assert zero message rows, zero candidate rows, zero run-item rows and zero continuation outbox rows; B succeeds.

Add `MailImportMessagingProperties` with `@ConfigurationProperties(prefix = "mail-import.messaging")` defaults: exchange `kakeibo.mail-import`, deadLetterExchange `kakeibo.mail-import.dlx`, runQueue `kakeibo.mail-import.run`, transactionDeletedQueue `kakeibo.mail-import.transaction-deleted`, deadLetterQueue `kakeibo.mail-import.dlq`, runRoutingKey `mail-import.run.process`, transactionDeletedRoutingKey `ledger.transaction.deleted.v1`, and `outboxPollMs=2000`, `outboxMaxRetries=25`. `MailImportRabbitConfig` creates durable topic exchanges, both durable queues with `x-dead-letter-exchange`, the durable DLQ, bindings run->run key and deletion->deletion key, and DLX `#` -> DLQ. Its `mailImportRabbitListenerContainerFactory` calls the existing configurer and sets `defaultRequeueRejected=false`.

Write `MailImportRabbitConfigTest` assertions for both queue names, both bindings/routing keys, both DLX arguments, DLQ binding, and dedicated listener factory. Write consumer tests that a malformed run payload and malformed deletion payload throw after the counter increments, allowing Rabbit to dead-letter; repository-level idempotency handles a broker redelivery, not endless requeue.

- [ ] **Step 4: Implement strict maintenance and metrics**

Daily job purges database only using strict cutoff. Add exact metric names: `kakeibo_mail_import_runs_total{status,range}`, `kakeibo_mail_import_run_duration_seconds`, `kakeibo_mail_import_messages_total{provider,type,outcome}`, candidate action and verification totals. Labels contain no IDs/merchant.

- [ ] **Step 5: Verify**

Run: `cd backend && ./gradlew test --tests '*ProcessMailImportRunUseCaseTest' --tests '*MailImportEventOutboxAdapterTest' --tests '*MailImportRetentionJobTest'`

Expected: PASS; 501st message becomes partial and persisted candidate survives later retry failure.

- [ ] **Step 6: Commit**

```bash
git add backend/src/main/java/kakeibo/contexts/imports/mail/application/MailImportRunService.java backend/src/main/java/kakeibo/contexts/imports/mail/application/ProcessMailImportRunUseCase.java backend/src/main/java/kakeibo/contexts/imports/mail/infrastructure/messaging backend/src/main/java/kakeibo/contexts/imports/mail/infrastructure/maintenance backend/src/test/java/kakeibo/contexts/imports/mail
git commit -m "feat(mail-import): process durable gmail import runs"
```

### Task 8: Add candidate review, atomic Ledger bridge, and deletion event

**Files:**
- Create: `backend/src/main/java/kakeibo/contexts/imports/mail/application/MailImportCandidateService.java`
- Create: `backend/src/main/java/kakeibo/contexts/imports/mail/infrastructure/external/LedgerMailTransactionCreationAdapter.java`
- Create: `backend/src/main/java/kakeibo/contexts/imports/mail/infrastructure/messaging/TransactionDeletedConsumer.java`
- Create: `backend/src/main/java/kakeibo/contexts/ledger/transaction/application/port/TransactionDeletionOutboxPort.java`
- Create: `backend/src/main/java/kakeibo/contexts/ledger/transaction/infrastructure/messaging/TransactionDeletionOutboxAdapter.java`
- Modify: `backend/src/main/java/kakeibo/contexts/ledger/transaction/application/CanonicalTransactionApplicationService.java`
- Test: `backend/src/test/java/kakeibo/contexts/imports/mail/application/MailImportCandidateServiceTest.java`
- Test: `backend/src/test/java/kakeibo/contexts/ledger/transaction/application/CanonicalTransactionApplicationServiceTest.java`

**Interfaces:**
- Produces: `CandidateActionResult confirm(UUID,UUID,long,CandidateReviewUpdate)`, bulk actions, `TransactionDeletedV1`, idempotent deletion consumer.
- Consumes: Task 2 request/port, Task 3 store, Task 7 outbox and canonical Ledger `create(TransactionCreateCommand)`.

- [ ] **Step 1: Write failing review/deletion tests**

```java
@Test void concurrentConfirmCreatesOneTransaction() {
  runConcurrently(2, () -> service.confirm(userId, candidateId, version, update));
  assertThat(transactionRepository.count()).isEqualTo(1);
}
@Test void failedLedgerCreateRollsBackCandidateConfirm() {
  assertThatThrownBy(() -> service.confirm(userId, candidateId, version, update)).isInstanceOf(IllegalStateException.class);
  assertThat(candidateRepository.findById(candidateId).orElseThrow().getStatus()).isEqualTo(PENDING_REVIEW);
}
@Test void deletionDefersMatchingCandidateOnceAndIncrementsGeneration() {
  consumer.onMessage(json(new TransactionDeletedV1(eventId, transactionId, userId, now)));
  assertThat(candidate.confirmationGeneration()).isEqualTo(2);
}
@Test void bulkPartialFailureDoesNotRollbackSuccess() {
  assertThat(service.bulkConfirm(userId, List.of(valid, stale), update).outcomes()).extracting(BulkOutcome::status)
      .containsExactly(SUCCEEDED, VERSION_CONFLICT);
}
@Test void accountMustBeOwnedJpyAndCategoryExpenseOnlyOnConfirm() {
  assertThatThrownBy(() -> service.confirm(userId, candidateId, version, usdAccountUpdate))
      .isInstanceOf(MailImportAccountCurrencyMismatchException.class);
}
```

- [ ] **Step 2: Run tests**

Run: `cd backend && ./gradlew test --tests '*MailImportCandidateServiceTest' --tests '*CanonicalTransactionApplicationServiceTest'`

Expected: FAIL because review/deletion components are absent.

- [ ] **Step 3: Implement exact canonical transaction mapping**

```java
new TransactionCreateCommand(userId, accountId, null, categoryId,
    ReadTransactionType.EXPENSE, amount, Currency.JPY, transactionDate,
    merchant, note, postingStatus, true,
    "mail-candidate:" + candidateId + ":" + generation, now,
    new SourceMetadataCommand("email", "mercari", null, providerTransactionId,
        pending ? providerTransactionId : null, null, null,
        candidate.sourceMessageFingerprint(), null, null, now, now));
```

Lock candidate and create Ledger transaction in one Spring transaction. Map stale version to `MAIL_IMPORT_CANDIDATE_VERSION_CONFLICT`, invalid lifecycle to `MAIL_IMPORT_CANDIDATE_NOT_REVIEWABLE`, and JPY mismatch to `MAIL_IMPORT_ACCOUNT_CURRENCY_MISMATCH`.

- [ ] **Step 4: Append/consume deletion event atomically**

Define `TransactionDeletionOutboxPort` exactly as `void append(TransactionDeletedV1 event);`. Inject it into `CanonicalTransactionApplicationService` constructor, and call `transactionDeletionOutboxPort.append(new TransactionDeletedV1(UuidCreator.getTimeOrderedEpoch(), deleted.id(), command.userId(), now))` after `canonicalTransactionPort.update(current.markDeleted(now))` and before the surrounding `@Transactional deleteEntry` returns. `TransactionDeletionOutboxAdapter` serializes this record into `OutboxEventEntity` with `eventType="TransactionDeleted"`, `eventVersion=1`, aggregate ID `transactionId`, user ID, routing key `ledger.transaction.deleted.v1`, status `PENDING`, retry count zero, and the same `now` timestamps. The mail outbox publisher publishes both mail-run and deletion routing-key prefixes to the single configured exchange.

`TransactionDeletedConsumer` is bound only to `transactionDeletedQueue`; it deserializes `TransactionDeletedV1` then invokes `MailImportCandidateService.onTransactionDeleted(event)`. That method updates only `CONFIRMED(activeTransactionId=event.transactionId)`: clear active ID, set last ID, defer reason `SOURCE_TRANSACTION_DELETED`, status deferred, increment generation/version. Non-mail transaction and stale redelivery are no-ops.

Do not alter `ReceiptOcrOutboxPublisherJob`: it deliberately selects only routing prefix `receipt.` and publishes to the receipt exchange. `MailImportOutboxPublisherJob` selects `mail-import.` and `ledger.transaction.deleted.` separately through `OutboxEventRepository.findPublishableByRoutingKeyPrefix(prefix, messagingProperties.getOutboxMaxRetries(), 100)`, concatenates without duplicate IDs, and publishes each with `rabbitTemplate.convertAndSend(messagingProperties.getExchange(), event.getRoutingKey(), event.getPayloadJson())`; it then uses the same PUBLISHED/FAILED/retry-count/updated-at mutation pattern as the receipt publisher. Its scheduler is the only new scheduler and has fixed delay `${mail-import.messaging.outbox-poll-ms:2000}`; the retention scheduler remains separate and runs only after stores exist.

Add integration test `TransactionDeletionOutboxIntegrationTest`: call `deleteEntry` with a real transaction; assert the soft-delete, balance delta, command persistence and one pending `ledger.transaction.deleted.v1` outbox row commit together; invoke `MailImportOutboxPublisherJob.publishPendingEvents`, assert RabbitTemplate receives mail-import exchange/routing key once; deliver identical JSON twice to `TransactionDeletedConsumer`, then assert only matching candidate is deferred once and its generation/version increment once.

- [ ] **Step 5: Verify**

Run: `cd backend && ./gradlew test --tests '*MailImportCandidateServiceTest' --tests '*CanonicalTransactionApplicationServiceTest'`

Expected: PASS; reconfirm after deletion uses generation 2 and old event cannot reopen it.

- [ ] **Step 6: Commit**

```bash
git add backend/src/main/java/kakeibo/contexts/imports/mail/application/MailImportCandidateService.java backend/src/main/java/kakeibo/contexts/imports/mail/infrastructure/external/LedgerMailTransactionCreationAdapter.java backend/src/main/java/kakeibo/contexts/imports/mail/infrastructure/messaging/TransactionDeletedConsumer.java backend/src/main/java/kakeibo/contexts/ledger/transaction backend/src/test/java/kakeibo/contexts/imports/mail/application/MailImportCandidateServiceTest.java backend/src/test/java/kakeibo/contexts/ledger/transaction/application/CanonicalTransactionApplicationServiceTest.java
git commit -m "feat(mail-import): confirm candidates through ledger"
```

### Task 9: Expose authenticated API and BFF-only verification redirect

**Files:**
- Create: `backend/src/main/java/kakeibo/api/contract/mailimport/MailImportDtos.java`
- Create: `backend/src/main/java/kakeibo/api/controller/MailImportController.java`
- Create: `backend/src/main/java/kakeibo/api/controller/MailImportBffController.java`
- Create: `frontend/src/app/api/bff/mail-import/verification/[sessionId]/open/route.ts`
- Create: `frontend/src/app/api/mail-import/verification/[nonce]/redirect/route.ts`
- Modify: `frontend/src/app/api/bff/proxy-policy.ts`
- Test: `backend/src/test/java/kakeibo/api/controller/MailImportControllerTest.java`
- Test: `backend/src/test/java/kakeibo/api/controller/MailImportBffControllerTest.java`
- Test: `frontend/src/__tests__/mail-import-bff-open-route.test.ts`

**Interfaces:**
- Produces: all approved connection/run/candidate HTTP routes, 202 run response, 200 partial bulk response, server-only 302 redirect.
- Consumes: Tasks 4, 7, 8 services.

- [ ] **Step 1: Write failing API/BFF tests**

```java
mockMvc.perform(post("/mail-import/runs").content("{\"range\":\"4m\"}"))
    .andExpect(status().isBadRequest());
mockMvc.perform(post("/mail-import/candidates/bulk-confirm").content(ids(51)))
    .andExpect(jsonPath("$.error.code").value("MAIL_IMPORT_LIMIT_EXCEEDED"));
```

```ts
expect(source).not.toContain("redirectUrl");
expect(response.status).toBe(302);
```

```java
mockMvc.perform(post("/internal/bff/mail-import/verification/" + sessionId + "/open")
        .header("Authorization", "Bearer " + userJwt))
    .andExpect(status().isUnauthorized());
mockMvc.perform(post("/internal/bff/mail-import/verification/" + sessionId + "/open")
        .header("X-BFF-Secret", bffSecret).header("Authorization", "Bearer " + userJwt))
    .andExpect(status().isOk())
    .andExpect(jsonPath("$.redirectPath").value("/api/mail-import/verification/" + nonce + "/redirect"));
mockMvc.perform(get("/internal/bff/mail-import/verification/redirect/" + nonce)
        .header("X-BFF-Secret", bffSecret).header("Authorization", "Bearer " + userJwt))
    .andExpect(status().is3xxRedirection())
    .andExpect(header().string("Location", startsWith("https://")));
```

- [ ] **Step 2: Run tests**

Run: `cd backend && ./gradlew test --tests '*MailImportControllerTest'`

Expected: FAIL with missing controller/DTOs.

Run: `cd frontend && npm test -- mail-import-bff-open-route.test.ts`

Expected: FAIL with missing BFF route.

- [ ] **Step 3: Implement typed DTOs/controller**

`MailImportController` implements connection GET/POST/check/setup/rotate; runs POST/detail/history; candidates list/detail/PATCH/confirm/defer/discard/reopen/bulk. Derive ownership from principal only. Validate range, cursor, expected version, page and 1--50 explicit IDs. Active run returns `reused=true`.

`MailImportBffController` has exactly two mappings: `POST /internal/bff/mail-import/verification/{sessionId}/open` verifies constant-time `X-BFF-Secret` plus JWT and returns `200 {"redirectPath":"/api/mail-import/verification/<nonce>/redirect"}`; `GET /internal/bff/mail-import/verification/redirect/{nonce}` verifies secret/JWT, atomically consumes nonce and returns `302 Location` external Google URI. Only the GET returns 3xx; neither endpoint serializes the external URI. The dedicated Next POST mirrors backend 200 JSON, then UI calls `window.location.assign(redirectPath)`; dedicated Next GET invokes backend GET and forwards its 302 Location with no-store. Do not broaden SecurityConfig: permit only these two exact internal paths and retain controller secret validation. Direct backend calls without secret return 401.

Implement nonce storage in `MailImportVerificationSessionEntity`/repository, not React memory: `createRedirectNonce` generates 32 random bytes, returns Base64url nonce once, and stores SHA-256 nonce hash plus now+10 minutes; no external URI is stored. `consumeRedirectNonce(userId, nonce)` performs one conditional SQL update requiring matching hash, owning connection user, expiry greater than now and null consumed timestamp; it sets consumed timestamp and returns messageId. Only after this transaction does service re-fetch that Gmail message by ID and re-validates sender/link/host to derive URI. POST open returns 200 redirectPath; GET redirect consumes and returns 302 Location. Tests cover restart, two simultaneous GETs (one 302/one 404), expiry, wrong user and no URI database value.

- [ ] **Step 4: Implement server redirect**

POST route calls `assertSameOriginMutation(request, configuredAppOrigin())`, `sessionIdFrom`, `sessionService.read`, then `backendFetch` with server BFF secret. GET route validates nonce/session and returns final 302. Exact public files are `frontend/src/app/api/bff/mail-import/verification/[sessionId]/open/route.ts` and `frontend/src/app/api/mail-import/verification/[nonce]/redirect/route.ts`. Tests assert POST same-origin rejection/no session rejection/direct backend 401/BFF secret request/only same-origin redirectPath, GET one-time nonce/302 Location/no-store, reuse returns 404, and neither route contains external URI in JSON or console output.

In `frontend/src/app/api/bff/proxy-policy.ts`, add exact normal API allow rules: GET/POST `mail-import/connection`; POST `mail-import/connection/verification/check`, `mail-import/connection/setup-complete`, `mail-import/connection/rotate`; POST/GET `mail-import/runs`; GET `mail-import/runs/<id>`; GET `mail-import/candidates`; GET/PATCH `mail-import/candidates/<id>`; POST each `<id>/confirm|defer|discard|reopen`; POST `mail-import/candidates/bulk-confirm|bulk-defer|bulk-discard`. Add proxy-policy tests for one allowed and one wrong-method/extra-segment rejection for each route family; do not allow either internal BFF path.

- [ ] **Step 5: Verify**

Run: `cd backend && ./gradlew test --tests '*MailImportControllerTest' --tests '*GlobalErrorContractTest'`

Expected: PASS; cross-user data inaccessible and stable codes match.

Run: `cd frontend && npm test -- mail-import-bff-open-route.test.ts bff-proxy.test.ts`

Expected: PASS; BFF owns redirect.

- [ ] **Step 6: Commit**

```bash
git add backend/src/main/java/kakeibo/api/contract/mailimport backend/src/main/java/kakeibo/api/controller/MailImportController.java backend/src/main/java/kakeibo/api/controller/MailImportBffController.java backend/src/main/java/kakeibo/platform/config/SecurityConfig.java backend/src/test/java/kakeibo/api/controller/MailImportControllerTest.java backend/src/test/java/kakeibo/api/controller/MailImportBffControllerTest.java frontend/src/app/api/bff/mail-import frontend/src/app/api/bff/proxy-policy.ts frontend/src/__tests__/mail-import-bff-open-route.test.ts
git commit -m "feat(mail-import): expose secure import api"
```

### Task 10: Build Tools-first Mail Import UI

**Files:**
- Create: `frontend/src/features/mail-import/api.ts`, `frontend/src/features/mail-import/mail-import-types.ts`, `frontend/src/features/mail-import/MailImportOnboarding.tsx`, `frontend/src/features/mail-import/MailImportRunPanel.tsx`, `frontend/src/features/mail-import/MailCandidateQueue.tsx`, `frontend/src/features/mail-import/MailCandidateDetail.tsx`
- Create: `frontend/src/app/(protected)/tools/mail-import/page.tsx`, `frontend/src/app/(protected)/tools/mail-import/history/page.tsx`, `frontend/src/app/(protected)/tools/mail-import/candidates/[candidateId]/page.tsx`
- Modify: `frontend/src/app/(protected)/tools/page.tsx`
- Modify: `frontend/src/i18n/translations.ts`
- Test: `frontend/src/__tests__/{mail-import-onboarding,mail-candidate-queue,mail-candidate-detail,tools-presentation}.test.tsx`

**Interfaces:**
- Consumes: Task 9 DTO JSON via `bffFetch`, `useNotification`, i18n, account/category clients.
- Produces: `api.ts` exports `getConnection`, `createRun`, `getRun`, `listCandidates`, `patchCandidate`, `bulkAction`; `mail-import-types.ts` exports matching DTO interfaces; onboarding owns connection steps, run panel owns 2s/5s poller cleanup, queue owns cursor/selection/bulk reload, detail owns edit/confirm; routes compose these exports only. No high-level nav entry.

- [ ] **Step 1: Write failing UX tests**

```tsx
it("select all selects only current page IDs", async () => {
  render(<MailCandidateQueue page={{ items: [candidateA, candidateB], nextCursor: "next" }} />);
  await userEvent.click(screen.getByRole("checkbox", { name: "Chọn tất cả 2 mục trên trang này" }));
  expect(screen.getByRole("button", { name: "Confirm 2" })).toBeEnabled();
});
it("resets cursor after bulk partial result", async () => {
  await userEvent.click(screen.getByRole("button", { name: "Confirm 2" }));
  expect(fetchCandidates).toHaveBeenLastCalledWith(expect.objectContaining({ cursor: undefined }));
});
```

- [ ] **Step 2: Run tests**

Run: `cd frontend && npm test -- mail-import-onboarding.test.tsx mail-candidate-queue.test.tsx mail-candidate-detail.test.tsx`

Expected: FAIL because feature routes/components are absent.

- [ ] **Step 3: Implement onboarding and run polling**

Use only `/api/bff` API. Default range 2w; poll 2 seconds then 5 seconds for long run; stop terminal/unmount; tell partial run to select shorter range. Confirm button navigates browser to dedicated BFF redirect, never client-fetches URI.

- [ ] **Step 4: Implement queue/detail safety**

Tabs: pending/deferred/confirmed/discarded. Mobile cards, desktop comparison view per data-table policy. Opaque cursor/total; explicit label `Chọn tất cả N mục trên trang này`; max 50 IDs; no cross-history selection. Send expectedVersion; render per-item bulk outcomes; reload first cursor after mutation. Account/currency failures are inline persistent recovery; success uses NotificationProvider.

- [ ] **Step 5: Add three-language copy and Tools card**

Add every key in Japanese, Vietnamese, English. Add one Import from email card under Tools, retain navigation typography and existing cards/routes.

- [ ] **Step 6: Verify**

Run: `cd frontend && npm test -- mail-import-onboarding.test.tsx mail-candidate-queue.test.tsx mail-candidate-detail.test.tsx tools-presentation.test.tsx && npm run lint && npm run build`

Expected: PASS; no skipped candidate, no unreviewed confirmation, complete locale keys.

- [ ] **Step 7: Commit**

```bash
git add frontend/src/features/mail-import frontend/src/app/'(protected)'/tools/mail-import frontend/src/app/'(protected)'/tools/page.tsx frontend/src/i18n/translations.ts frontend/src/__tests__/mail-import-onboarding.test.tsx frontend/src/__tests__/mail-candidate-queue.test.tsx frontend/src/__tests__/mail-candidate-detail.test.tsx frontend/src/__tests__/tools-presentation.test.tsx
git commit -m "feat(mail-import): add email import review tools"
```

### Task 11: Enforce architecture and document production behavior

**Files:**
- Create: `backend/src/test/java/kakeibo/architecture/MailImportArchitectureTest.java`
- Create: `backend/src/test/java/kakeibo/contexts/imports/mail/MailImportEndToEndIntegrationTest.java`
- Modify: `docs/20_engineering/api/transaction-import-api.md`
- Create: `docs/20_engineering/mail-import-mvp.md`

**Interfaces:**
- Consumes: all previous tasks.
- Produces: executable boundary evidence and secret-free API/operations docs.

- [ ] **Step 1: Write failing architecture/E2E tests**

```java
@Test void domainAndApplicationHaveNoGmailJpaOrMercariDependency() {
  noClasses().that().resideInAnyPackage("..imports.mail.domain..", "..imports.mail.application..")
      .should().dependOnClassesThat().resideInAnyPackage("com.google..", "jakarta.persistence..", "org.springframework.data..", "..infrastructure.gmail..", "..infrastructure.provider.mercari..");
}
@Test void overlapRedeliveryAndConcurrentConfirmCreatesExactlyOneOfEach() {
  assertThat(runOverlapAndConfirmConcurrently()).isEqualTo(new Counts(1, 1));
}
```

- [ ] **Step 2: Run them**

Run: `cd backend && ./gradlew test --tests '*MailImportArchitectureTest' --tests '*MailImportEndToEndIntegrationTest'`

Expected: FAIL until final wiring obeys dependency direction.

- [ ] **Step 3: Implement ArchUnit/integration fixture**

Forbid domain/application dependencies on `com.google..`, `jakarta.persistence..`, `org.springframework.data..`, `infrastructure.gmail..`, `infrastructure.provider.mercari..`. Use fake inbox/provider for deterministic integration--not a live Gmail test.

- [ ] **Step 4: Document exact contracts**

Document routes/error codes, configuration variable names only, retention, metrics/log-label policy, user-triggered continuation, prohibited polling, and six distinct external gates. Link PDF Import docs without claiming shared candidate behavior.

- [ ] **Step 5: Verify complete backend**

Run: `cd backend && ./gradlew spotlessCheck test build`

Expected: PASS for mail, existing PDF Import and Receipt OCR suites.

- [ ] **Step 6: Commit**

```bash
git add backend/src/test/java/kakeibo/architecture/MailImportArchitectureTest.java backend/src/test/java/kakeibo/contexts/imports/mail/MailImportEndToEndIntegrationTest.java docs/20_engineering/api/transaction-import-api.md docs/20_engineering/mail-import-mvp.md
git commit -m "test(mail-import): enforce module boundaries"
```

### Task 12: Optional separately authorized live Gmail acceptance evidence

**Files:**
- Modify: `docs/30_operations/mail-import-external-contract-gates.md`
- Create: `backend/src/test/java/kakeibo/contexts/imports/mail/infrastructure/gmail/LiveGmailReleaseGateTest.java`, `backend/src/test/java/kakeibo/contexts/imports/mail/infrastructure/gmail/LiveGmailDiagnosticTest.java`
- Create: `backend/src/test/java/kakeibo/contexts/imports/mail/infrastructure/gmail/RedactedGmailEvidence.java`
- Create: `backend/src/test/java/kakeibo/contexts/imports/mail/infrastructure/gmail/LiveGmailScenarioRunner.java`
- Create: `backend/src/test/java/kakeibo/contexts/imports/mail/infrastructure/gmail/ConfiguredLiveGmailScenarioRunner.java`, `backend/src/test/java/kakeibo/contexts/imports/mail/infrastructure/gmail/LiveGmailScenarioRunnerFactory.java`
- Test: existing backend/frontend suites and Task 1 harness

**Interfaces:**
- Produces: dated redacted acceptance evidence only when the operator explicitly authorizes use of the dedicated mailbox/browser; no product behavior change.

- [ ] **Step 1: Run all automated verification**

Run: `cd backend && ./gradlew spotlessCheck test build`

Expected: PASS.

Run: `cd frontend && npm test && npm run lint && npm run build`

Expected: PASS.

- [ ] **Step 2: Obtain explicit authorization and run external gates separately**

Do not run this step from CI or a developer checkout by default. Before executing, obtain authorization for the named dedicated test mailbox, test Google account, browser session and reset procedure. If authorization is absent, record `NOT EXECUTED — authorization not granted`; automated release verification remains valid but no Gmail production-E2E claim is made.

Run only after authorization: `cd backend && MAIL_IMPORT_LIVE_GATE=true ./gradlew liveGmailTest`

Expected: PASS only after real alias verification, BFF redirect, iD trust evidence, epoch query, post-restart refresh, and automatic forwarding of all five types. Do not claim automated tests or Task 1 task wiring prove these gates.

Implement the tagged harness only after Tasks 5, 9 and 10 are green:

```java
@Tag("live-gmail")
class LiveGmailReleaseGateTest {
  @Test void recordsRedactedEvidenceOnlyWhenExplicitlyEnabled() {
    Assumptions.assumeTrue("true".equals(System.getenv("MAIL_IMPORT_LIVE_GATE")));
    List<RedactedGmailEvidence> evidence = runner.runAllConfiguredScenarios();
    assertThat(evidence).hasSize(6).allSatisfy(item -> {
      assertThat(item.status()).isEqualTo(GateStatus.PASS);
      assertThat(item.messageIdHash()).matches("^[0-9a-f]{64}$");
      assertThat(item.headerNames()).doesNotContain("Authorization");
    });
    assertThat(evidence.stream().filter(item -> item.scenario().equals("automatic-forwarding")).singleElement().subresults())
        .extracting(RedactedGateSubresult::name).containsExactly("ID_PAYMENT", "MASTERCARD_PAYMENT", "CODE_PAYMENT", "ONLINE_PAYMENT", "MERCARD_AUTHORIZATION");
  }
}
enum GateStatus { PASS, FAIL, NOT_EXECUTED }
record RedactedGateSubresult(String name, GateStatus status, String fixture) {}
record RedactedGmailEvidence(String scenario, GateStatus status, String messageIdHash, List<String> headerNames,
    String dkimDomain, boolean dkimPass, boolean dmarcPass, String redirectHost, List<RedactedGateSubresult> subresults) {}
interface LiveGmailScenarioRunner { List<RedactedGmailEvidence> runAllConfiguredScenarios(); }
```

`LiveGmailReleaseGateTest` requires `MAIL_IMPORT_LIVE_SCENARIO=all` and asserts all six top-level records plus five forwarding subresults are PASS. `LiveGmailDiagnosticTest` is separately `@Tag("live-gmail")`, accepts exactly one named selector, returns a typed `RedactedGmailEvidence`, and asserts only that selected diagnostic result; it cannot write release evidence.

The runner reads only `MAIL_IMPORT_LIVE_GATE`, `MAIL_IMPORT_LIVE_SCENARIO`, `MAIL_IMPORT_LIVE_EXPECTED_ALIAS_HASH`, and configured server credentials. `MAIL_IMPORT_LIVE_SCENARIO=all` is required for Task12 release evidence and executes fixed order `verification`, `redirect`, `id-authentication`, `epoch-query`, `refresh-after-restart`, `automatic-forwarding`; a named single scenario is permitted only for diagnosis and cannot mark the release gate passed. Release assertion requires six top-level PASS records and `automatic-forwarding` contains five PASS subresults exactly named `ID_PAYMENT`, `MASTERCARD_PAYMENT`, `CODE_PAYMENT`, `ONLINE_PAYMENT`, `MERCARD_AUTHORIZATION`, derived respectively from `id-payment.eml`, `mastercard-payment.eml`, `code-payment.eml`, `online-payment.eml`, `mercard-authorization.eml` through real filter forwarding. It returns one evidence record per scenario and never offers raw mail/URL accessors.

`LiveGmailScenarioRunnerFactory.create(Environment env, GmailInboxAdapter inbox, MailImportConnectionService service)` returns `ConfiguredLiveGmailScenarioRunner`; it requires `MAIL_IMPORT_LIVE_GATE=true`, `MAIL_IMPORT_LIVE_MAILBOX_PROFILE`, and one scenario selector, otherwise JUnit assumptions skip. Concrete methods are `verification()`, `redirect()`, `idAuthentication()`, `epochQuery()`, `refreshAfterRestart()`, `automaticForwarding()`; each returns a redacted record. Provision/cleanup is manual in Task12 browser procedure; no test creates/deletes user mailbox/filter. `liveGmailTest` compiles this tagged test from `src/test/java` and executes only includeTags as configured in Task1.

Browser procedure: sign into the dedicated test user, open only `https://<app>/tools/mail-import`, create alias, add it in that user's Gmail forwarding settings, press Check, press the BFF confirmation button, verify browser leaves Kakeibo directly to allowed Google host, create automatic Mercari filter, then process each named fixture. Record test environment ID, hashes/header-name sets and pass/fail only; do not store mailbox address, mail text, URL, token, or screenshot containing them.

- [ ] **Step 3: Perform browser acceptance with no payload disclosure**

Verify opaque alias, active state only after observed valid mail, invalid 4m rejection, overlap/redelivery dedup, explicit current-page bulk, pending authorization, deletion/defer/reconfirm, and post-not-at retention purge.

- [ ] **Step 4: Append redacted evidence and commit**

Append date/environment/gate result/message-ID hashes/header-name sets only.

```bash
git add docs/30_operations/mail-import-external-contract-gates.md
git commit -m "docs(mail-import): record acceptance gates"
```

## Plan Self-Review

- [x] **Spec coverage:** Tasks 1/4/5/6 cover adapter infrastructure, Gmail, routing/authenticity and Mercari; Tasks 2/3/7 cover domain/schema/outbox/Rabbit/retention; Task 8 covers review/Ledger deletion; Tasks 9/10 cover API/BFF/UX; Tasks 11/12 cover boundaries and separately authorized acceptance.
- [x] **Automated versus live gates:** Task 1 provides no external assurance; deterministic fixtures run in normal CI, while only authorized Task 12 can create real mailbox/browser/OAuth/filter E2E evidence.
- [x] **Placeholder scan:** every implementation task has exact files, signatures, commands, expected result and concrete behavioral assertions.
- [x] **Type consistency:** shared ports, statuses, range values, candidate version/generation, and deletion payload have one spelling across producing/consuming tasks.

Plan complete and saved to `docs/superpowers/plans/2026-08-09-mail-import-mvp.md`. Two execution options:

1. Subagent-Driven (recommended) - dispatch a fresh subagent per task and review between tasks.
2. Inline Execution - execute tasks in this session with checkpoints.
