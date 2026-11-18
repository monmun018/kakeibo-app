# Application UUIDv7 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Generate all new production UUIDs as UUIDv7 without changing PostgreSQL `uuid` columns or existing UUIDv4 rows.

**Architecture:** `com.github.f4b6a3.uuid.UuidCreator.getTimeOrderedEpoch()` is the application generator for explicit UUIDv7 creation. Hibernate ORM 7.4's `@UuidGenerator(style = VERSION_7)` generates UUIDv7 for IDs that JPA owns. Existing database defaults remain a direct-SQL fallback and are not part of normal application writes.

**Tech Stack:** Java 25, Spring Boot 4.1, Hibernate ORM 7.4, JUnit 5, AssertJ, PostgreSQL Testcontainers.

## Global Constraints

- Existing PostgreSQL columns remain type `uuid`; do not alter stored UUIDv4 values or foreign keys.
- Use `com.github.f4b6a3:uuid-creator:6.1.1` for explicit application UUIDv7 values.
- Replace every production `UUID.randomUUID()` call with `UuidCreator.getTimeOrderedEpoch()`.
- New JPA-generated IDs use `@UuidGenerator(style = UuidGenerator.Style.VERSION_7)` instead of `@GeneratedValue`.
- Application-assigned IDs must not be mapped with a JPA-generated identifier.

---

### Task 1: UUID Creator UUIDv7 generation

**Files:**
- Modify: `backend/build.gradle`
- Create: `backend/src/test/java/kakeibo/platform/id/UuidCreatorTest.java`

**Interfaces:**
- Produces: `UUID UuidCreator.getTimeOrderedEpoch()`.
- Consumed by: controllers, services, filters, adapters, and explicit-ID persistence flows.

- [ ] **Step 1: Write the failing generator tests**

```java
@Test
void generatesRfcUuidVersion7() {
  UUID value = UuidCreator.getTimeOrderedEpoch();
  assertThat(value.version()).isEqualTo(7);
  assertThat(value.variant()).isEqualTo(2);
}

@Test
void ordersValuesGeneratedWithinTheSameMillisecond() {
  UUID first = UuidCreator.getTimeOrderedEpoch();
  UUID second = UuidCreator.getTimeOrderedEpoch();
  assertThat(first.compareTo(second)).isLessThan(0);
}
```

- [ ] **Step 2: Run test to verify it fails**

Run: `cd backend && ./gradlew test --tests kakeibo.platform.id.UuidCreatorTest`

Expected: compilation fails because the UUID Creator dependency is not declared.

- [ ] **Step 3: Add UUID Creator dependency**

```java
implementation 'com.github.f4b6a3:uuid-creator:6.1.1'
```

Use `UuidCreator.getTimeOrderedEpoch()` for each explicit production UUIDv7 value.

- [ ] **Step 4: Run test to verify it passes**

Run: `cd backend && ./gradlew test --tests kakeibo.platform.id.UuidCreatorTest`

Expected: both tests pass.

### Task 2: Make Hibernate-owned entity IDs UUIDv7

**Files:**
- Modify: `backend/src/main/java/kakeibo/contexts/identity/infrastructure/persistence/{AuthSecurityEventEntity,PasswordResetTokenEntity,RefreshTokenEntity,UserEntity}.java`
- Modify: `backend/src/main/java/kakeibo/contexts/imports/persistence/TransactionImportSessionEntity.java`
- Modify: `backend/src/main/java/kakeibo/contexts/ledger/account/infrastructure/persistence/AccountEntity.java`
- Modify: `backend/src/main/java/kakeibo/contexts/ledger/budget/infrastructure/persistence/BudgetEntity.java`
- Modify: `backend/src/main/java/kakeibo/contexts/ledger/category/infrastructure/persistence/CategoryEntity.java`
- Modify: `backend/src/main/java/kakeibo/contexts/ledger/transaction/infrastructure/persistence/{TransactionCommandEntity,TransactionSourceMetadataEntity}.java`
- Modify: `backend/src/main/java/kakeibo/contexts/receipt/infrastructure/persistence/{ReceiptConfirmRequestEntity,ReceiptDraftCorrectionEntity,ReceiptDraftEntity,ReceiptProcessingJobEntity,ReceiptSessionEntity}.java`
- Modify: `backend/src/main/java/kakeibo/contexts/reporting/infrastructure/persistence/{MonthlyCategorySnapshotEntity,MonthlyCurrencySnapshotEntity}.java`
- Create: `backend/src/test/java/kakeibo/platform/id/GeneratedEntityUuidV7Test.java`

**Interfaces:**
- Consumes: Hibernate `org.hibernate.annotations.UuidGenerator` and `UuidGenerator.Style.VERSION_7`.
- Produces: UUIDv7 for every JPA-managed entity with a generated UUID ID.

- [ ] **Step 1: Write the failing source-contract test**

```java
assertThat(entity.getDeclaredField("id").getAnnotation(UuidGenerator.class).style())
    .isEqualTo(UuidGenerator.Style.VERSION_7);
```

Cover every entity listed above.

- [ ] **Step 2: Run test to verify it fails**

Run: `cd backend && ./gradlew test --tests kakeibo.platform.id.GeneratedEntityUuidV7Test`

Expected: failure because the entity IDs use `@GeneratedValue`.

- [ ] **Step 3: Replace generated-ID mappings**

Remove `GeneratedValue` and `GenerationType` imports. Add `org.hibernate.annotations.UuidGenerator` and annotate each generated `@Id` field with:

```java
@UuidGenerator(style = UuidGenerator.Style.VERSION_7)
```

- [ ] **Step 4: Run test to verify it passes**

Run: `cd backend && ./gradlew test --tests kakeibo.platform.id.GeneratedEntityUuidV7Test`

Expected: every covered ID reports style `VERSION_7`.

### Task 3: Replace explicit UUIDv4 generation and preserve transaction inserts

**Files:**
- Modify: `backend/src/main/java/kakeibo/api/controller/AuthController.java`
- Modify: `backend/src/main/java/kakeibo/platform/observability/RequestCorrelationFilter.java`
- Modify: `backend/src/main/java/kakeibo/contexts/identity/application/{AuthService,RefreshTokenRotationService}.java`
- Modify: `backend/src/main/java/kakeibo/contexts/identity/infrastructure/external/PersistenceRefreshTokenStoreAdapter.java`
- Modify: `backend/src/main/java/kakeibo/contexts/ledger/account/application/WalletAccountApplicationService.java`
- Modify: `backend/src/main/java/kakeibo/contexts/ledger/transaction/application/CanonicalTransactionApplicationService.java`
- Modify: `backend/src/main/java/kakeibo/contexts/receipt/infrastructure/messaging/ReceiptEventOutboxAdapter.java`
- Modify: `backend/src/main/java/kakeibo/contexts/receipt/infrastructure/ocr/{LambdaOcrS3Storage,RemoteImageOcrAdapter}.java`
- Modify: `backend/src/main/java/kakeibo/contexts/ledger/transaction/infrastructure/{external/PersistenceCanonicalTransactionAdapter.java,persistence/TransactionEntity.java}`
- Create: `backend/src/test/java/kakeibo/contexts/ledger/transaction/infrastructure/external/PersistenceCanonicalTransactionAdapterTest.java`
- Modify: constructor-focused tests for changed Spring components.

**Interfaces:**
- Consumes: `UuidCreator.getTimeOrderedEpoch()`.
- Produces: UUIDv7 for commands, token identifiers, correlation IDs, object keys, multipart boundaries, and outbox event IDs.

- [ ] **Step 1: Write the failing transaction persistence test**

```java
@Test
void createsTransactionWithApplicationAssignedUuid() {
  UUID id = UuidCreator.getTimeOrderedEpoch();
  StoredTransaction stored = adapter.create(newTransaction(id));
  assertThat(stored.id()).isEqualTo(id);
}
```

Use a repository double that records the entity argument and assert `entity.getId()` equals the supplied UUIDv7.

- [ ] **Step 2: Run test to verify it fails**

Run: `cd backend && ./gradlew test --tests kakeibo.contexts.ledger.transaction.infrastructure.external.PersistenceCanonicalTransactionAdapterTest`

Expected: adapter construction fails because it lacks its application-ID persistence dependency.

- [ ] **Step 3: Use `UuidCreator.getTimeOrderedEpoch()` at every production call site**

Replace the current thirteen `UUID.randomUUID()` production calls with `UuidCreator.getTimeOrderedEpoch()`.

For `TransactionEntity`, remove `@UuidGenerator` because the canonical transaction workflow assigns its ID before persistence. Inject `EntityManager` into `PersistenceCanonicalTransactionAdapter` and call `entityManager.persist(entity)` in `create`; do not call `JpaRepository.save()` for that new assigned-ID entity.

- [ ] **Step 4: Run focused tests to verify they pass**

Run: `cd backend && ./gradlew test --tests kakeibo.contexts.ledger.transaction.infrastructure.external.PersistenceCanonicalTransactionAdapterTest --tests kakeibo.contexts.ledger.transaction.application.ListTransactionsQueryHandlerTest --tests kakeibo.contexts.identity.application.RefreshTokenRotationServiceTest`

Expected: all focused tests pass.

### Task 4: Verify project-wide UUIDv7 adoption

**Files:**
- Modify: constructor-focused tests for every component changed in Task 3.

**Interfaces:**
- Consumes: all completed tasks.
- Produces: a clean UUIDv7 adoption with no production UUIDv4 generator calls.

- [ ] **Step 1: Confirm no production UUIDv4 generators remain**

Run: `rg -n "UUID\\.randomUUID\\(" backend/src/main/java`

Expected: no output.

- [ ] **Step 2: Format and run backend verification**

Run: `cd backend && ./gradlew spotlessApply spotlessCheck test build`

Expected: exit code 0.

- [ ] **Step 3: Inspect final diff and publish**

Run:

```bash
git diff --check
git add backend docs/90_archive/superpowers/plans/2026-08-07-application-uuidv7.md
git commit -m "feat(backend): generate UUIDv7 identifiers"
git push origin master
```

Expected: a single UUIDv7 implementation commit is pushed to `master`.
