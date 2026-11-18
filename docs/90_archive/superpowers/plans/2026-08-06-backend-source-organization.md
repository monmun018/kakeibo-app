# Backend Source Organization Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Refactor the Spring Boot backend into a feature-oriented modular monolith whose package and dependency boundaries match issue #33 without changing HTTP behavior, business rules, or database schema.

**Architecture:** Account, category, transaction, and budget become features inside one `contexts.ledger` bounded context. Identity, imports, receipt, and reporting remain separate modules and communicate through application contracts; persistence associations across module boundaries become scalar IDs, reporting becomes read-only over ledger, and generic outbox storage moves to platform infrastructure.

**Tech Stack:** Java 25, Spring Boot 4, Spring Data JPA, JUnit 5, Mockito, ArchUnit 1.4.2, Gradle, Spotless, Flyway contract verification only.

## Global Constraints

- Keep all HTTP paths, request/response DTO shapes, status codes, authorization checks, error codes, and business behavior unchanged.
- Keep the existing database tables, columns, indexes, and foreign keys unchanged; do not create a file under `backend/src/main/resources/db/migration`.
- Do not add Spring Modulith or another architecture framework.
- Application and domain code must not import API contracts, controllers, `UserPrincipal`, Spring Security, or persistence implementations.
- Contexts must not import another context's persistence package or `UserEntity`.
- Do not create compatibility packages for `contexts.accounts`, `contexts.categories`, `contexts.transactions`, or `contexts.budgets`.
- Preserve synchronous behavior for registration provisioning, import commit, receipt confirmation, and reporting refresh.
- Use `principal.id()` directly; do not add an `Actor` wrapper.
- Run `./gradlew spotlessApply` before each commit that changes Java source.

---

### Task 1: Establish characterization baseline and target architecture rules

**Files:**
- Move: `backend/src/main/java/kakeibo/api/error/NotFoundException.java` → `backend/src/main/java/kakeibo/sharedkernel/application/NotFoundException.java`
- Move: `backend/src/main/java/kakeibo/api/error/ConflictException.java` → `backend/src/main/java/kakeibo/sharedkernel/application/ConflictException.java`
- Move: `backend/src/main/java/kakeibo/api/error/ImportConflictException.java` → `backend/src/main/java/kakeibo/contexts/imports/application/ImportConflictException.java`
- Move: `backend/src/main/java/kakeibo/api/error/UnprocessableException.java` → `backend/src/main/java/kakeibo/sharedkernel/application/UnprocessableException.java`
- Modify: `backend/src/main/java/kakeibo/api/controller/GlobalExceptionHandler.java`
- Modify: every Java file currently importing the four moved exception classes, as returned by `rg '^import kakeibo.api.error.(NotFoundException|ConflictException|ImportConflictException|UnprocessableException)' backend/src`
- Modify: `backend/src/test/java/kakeibo/architecture/ArchitectureRulesTest.java`
- Modify: `backend/src/test/java/kakeibo/api/contract/GlobalErrorContractTest.java`

**Interfaces:**
- Produces: `sharedkernel.application.NotFoundException`, `ConflictException`, and `UnprocessableException`; `contexts.imports.application.ImportConflictException`.
- Produces: framework-boundary ArchUnit rules that are green in this task; later tasks add module-direction rules with their implementations.

- [ ] **Step 1: Record the clean baseline**

```bash
cd backend
./gradlew spotlessCheck test
```

Expected: existing suite passes before structural edits. If it fails, stop and record the pre-existing failure before changing source.

- [ ] **Step 2: Move application exceptions out of the HTTP package**

Use mechanical file moves and update package/import declarations so application code throws framework-neutral exceptions. Keep constructors unchanged. Update `GlobalExceptionHandler` imports so the wire response remains identical.

```java
package kakeibo.sharedkernel.application;

public class NotFoundException extends RuntimeException {
  public NotFoundException(String message) {
    super(message);
  }
}
```

- [ ] **Step 3: Verify the error contract remains green**

```bash
cd backend
./gradlew test --tests 'kakeibo.api.contract.GlobalErrorContractTest'
```

Expected: PASS with the existing `NOT_FOUND`, `CONFLICT`, `IMPORT_CONFLICT`, and `UNPROCESSABLE` payloads unchanged.

- [ ] **Step 4: Generalize the framework-boundary ArchUnit rules**

Replace the duplicated selected-context checks with one application rule. Do not add ledger/module-direction rules until their packages are introduced in later tasks.

```java
@ArchTest
static final ArchRule application_does_not_depend_on_delivery_or_persistence =
    noClasses()
        .that()
        .resideInAPackage("kakeibo.contexts..application..")
        .and()
        .resideOutsideOfPackage("kakeibo.contexts.identity.application..")
        .should()
        .dependOnClassesThat()
        .resideInAnyPackage(
            "kakeibo.api..",
            "kakeibo.platform.security..",
            "kakeibo.contexts..infrastructure.persistence..",
            "kakeibo.contexts..persistence..");
```

- [ ] **Step 5: Run architecture tests and capture the expected red state**

```bash
cd backend
./gradlew test --tests 'kakeibo.architecture.ArchitectureRulesTest'
```

Expected: PASS after the exception moves; application code has no API/security/persistence implementation dependency and the framework-independent domain rule remains green.

Identity is temporarily excluded because its existing password, Google-token, and JWT integrations need dedicated ports; Task 3 introduces those ports and removes the exclusion.

- [ ] **Step 6: Format and commit the foundation**

```bash
cd backend
./gradlew spotlessApply
cd ..
git add backend/src/main backend/src/test
git commit -m "refactor(backend): establish module dependency rules"
```

### Task 2: Consolidate financial features under ledger and remove forwarding services

**Files:**
- Move all non-placeholder Java files under `backend/src/main/java/kakeibo/contexts/accounts` to `backend/src/main/java/kakeibo/contexts/ledger/account`.
- Move all non-placeholder Java files under `backend/src/main/java/kakeibo/contexts/categories` to `backend/src/main/java/kakeibo/contexts/ledger/category`.
- Move all non-placeholder Java files under `backend/src/main/java/kakeibo/contexts/transactions` to `backend/src/main/java/kakeibo/contexts/ledger/transaction`, with four ownership exceptions moved directly to their final packages: `TransactionImportSessionEntity.java` and `TransactionImportSessionRepository.java` go to `contexts.imports.persistence`; `OutboxEventEntity.java` and `OutboxEventRepository.java` go to `platform.messaging.outbox`.
- Move all non-placeholder Java files under `backend/src/main/java/kakeibo/contexts/budgets` to `backend/src/main/java/kakeibo/contexts/ledger/budget`.
- Move: `backend/src/test/java/kakeibo/contexts/accounts/application/WalletAccountApplicationServiceTest.java` → `backend/src/test/java/kakeibo/contexts/ledger/account/application/WalletAccountApplicationServiceTest.java`
- Move: `backend/src/test/java/kakeibo/contexts/transactions/application/CalendarMonthQueryHandlerTest.java` → `backend/src/test/java/kakeibo/contexts/reporting/application/CalendarMonthQueryHandlerTest.java`
- Create: `backend/src/test/java/kakeibo/contexts/ledger/transaction/application/ListTransactionsQueryHandlerTest.java`
- Create: `backend/src/test/java/kakeibo/contexts/ledger/transaction/application/StoredTransactionTest.java`
- Delete: moved `package-info.java` scaffold files under the four legacy context roots.
- Delete: `backend/src/main/java/kakeibo/contexts/transactions/application/TransactionApplicationService.java`
- Delete: `backend/src/main/java/kakeibo/contexts/accounts/infrastructure/external/AccountTransactionAdapter.java` after redirecting its caller.
- Delete: `backend/src/main/java/kakeibo/contexts/accounts/application/port/AccountTransactionPort.java` after redirecting its caller.
- Create: `backend/src/main/java/kakeibo/contexts/ledger/transaction/application/ListTransactionsQuery.java`
- Modify: `backend/src/main/java/kakeibo/api/controller/AccountController.java`
- Modify: `backend/src/main/java/kakeibo/api/controller/BudgetController.java`
- Modify: `backend/src/main/java/kakeibo/api/controller/CategoryController.java`
- Modify: `backend/src/main/java/kakeibo/api/controller/TransactionController.java`
- Modify imports in backend production/tests referencing legacy financial context packages.

**Interfaces:**
- Produces: `contexts.ledger.account`, `.category`, `.transaction`, and `.budget` feature packages.
- Produces: `ListTransactionsQuery(UUID userId, LocalDate from, LocalDate to, UUID accountId, UUID categoryId, ReadTransactionType type, int page, int size)`.
- Preserves: `CanonicalTransactionApplicationService.recordEntry`, `recordTransfer`, `updateEntry`, `deleteEntry`, and `create` signatures after package relocation.

- [ ] **Step 1: Add a failing query-object test**

Create the handler with a mocked `TransactionReadPort`, return an empty page, and verify every query field reaches the port:

```java
ListTransactionsQuery query =
    new ListTransactionsQuery(userId, from, to, accountId, categoryId, type, 0, 20);
when(transactionReadPort.search(
        userId, from, to, accountId, categoryId, type.value(), 0, 20))
    .thenReturn(new TransactionReadPort.ReadPage(List.of(), 0, 20, 0));

PageResult<TransactionReadItem> result = handler.handle(query);

assertThat(result.items()).isEmpty();
verify(transactionReadPort)
    .search(userId, from, to, accountId, categoryId, type.value(), 0, 20);
```

- [ ] **Step 2: Run the focused test and verify red**

```bash
cd backend
./gradlew test --tests '*ListTransactions*'
```

Expected: FAIL because `ListTransactionsQuery` and `handle(ListTransactionsQuery)` do not exist.

- [ ] **Step 3: Move the four feature trees and update package declarations/imports mechanically**

Use singular feature names in the target package. Preserve sub-layer ownership while dropping empty scaffold paths:

```text
contexts.ledger.account.application
contexts.ledger.account.domain
contexts.ledger.account.persistence
contexts.ledger.category.application
contexts.ledger.category.persistence
contexts.ledger.transaction.application
contexts.ledger.transaction.domain
contexts.ledger.transaction.persistence
contexts.ledger.budget.application
contexts.ledger.budget.persistence
```

Rename `infrastructure.persistence` to `persistence`; keep a temporary `integration` package only for concrete cross-feature adapters that remain necessary at the end of this task.

- [ ] **Step 4: Replace the long list signature with the query object**

```java
public record ListTransactionsQuery(
    UUID userId,
    LocalDate from,
    LocalDate to,
    UUID accountId,
    UUID categoryId,
    ReadTransactionType type,
    int page,
    int size) {}
```

Make `ListTransactionsQueryHandler.handle(ListTransactionsQuery query)` the only public list entrypoint. Update `TransactionController` to construct this record.

- [ ] **Step 5: Remove forwarding transaction and account adapters**

Inject `CanonicalTransactionApplicationService` directly into `TransactionController` and the account balance-adjustment workflow. Inject `ListTransactionsQueryHandler` directly for list reads. Preserve delete response behavior by returning `204` after `deleteEntry`.

```java
private final CanonicalTransactionApplicationService transactionCommands;
private final ListTransactionsQueryHandler transactionQueries;
```

Do not create a replacement façade whose methods only delegate.

Replace the two long `new StoredTransaction(...)` reconstructions in update/delete flows with named record operations. Add tests asserting unchanged identity/source fields and the intended transition:

```java
public StoredTransaction updateDetails(
    UUID accountId,
    UUID toAccountId,
    UUID categoryId,
    ReadTransactionType type,
    BigDecimal amount,
    Currency currency,
    LocalDate txnDate,
    String note,
    OffsetDateTime updatedAt) {
  return new StoredTransaction(
      id, userId, accountId, toAccountId, categoryId, type, amount, currency, txnDate,
      counterpartyName, note, postingStatus, true, idempotencyKey, createdAt, updatedAt, null);
}

public StoredTransaction markDeleted(OffsetDateTime deletedAt) {
  return new StoredTransaction(
      id, userId, accountId, toAccountId, categoryId, type, amount, currency, txnDate,
      counterpartyName, note, postingStatus, userEdited, idempotencyKey, createdAt,
      deletedAt, deletedAt);
}
```

- [ ] **Step 6: Run ledger and API contract tests**

```bash
cd backend
./gradlew test --tests 'kakeibo.contexts.ledger.*' \
  --tests 'kakeibo.api.contract.ApiEndpointContractTest' \
  --tests 'kakeibo.api.controller.*'
```

Expected: PASS; endpoint paths and response contracts are unchanged.

Add and run an ArchUnit rule that no class resides in the four legacy financial context roots:

```java
@ArchTest
static final ArchRule no_legacy_financial_context_packages =
    noClasses()
        .should()
        .resideInAnyPackage(
            "kakeibo.contexts.accounts..",
            "kakeibo.contexts.categories..",
            "kakeibo.contexts.transactions..",
            "kakeibo.contexts.budgets..");
```

- [ ] **Step 7: Format and commit ledger consolidation**

```bash
cd backend
./gradlew spotlessApply spotlessCheck
cd ..
git add backend/src/main backend/src/test
git commit -m "refactor(ledger): consolidate financial features"
```

### Task 3: Remove identity persistence leakage and preserve synchronous provisioning

**Files:**
- Modify ledger persistence entities: `AccountEntity.java`, `CategoryEntity.java`, `BudgetEntity.java`, `TransactionEntity.java`.
- Modify ledger repositories and adapters that access `entity.getUser()`, `setUser(...)`, `t.user.id`, or derived `findByUserId...` paths.
- Modify receipt entities: `ReceiptSessionEntity.java`, `ReceiptConfirmRequestEntity.java`, `ReceiptDraftCorrectionEntity.java`.
- Modify receipt repositories containing `r.user.id`, `join fetch r.user`, or derived `findByUser_Id...` paths.
- Create: `backend/src/main/java/kakeibo/contexts/identity/application/UserRegisteredEvent.java`
- Create: `backend/src/main/java/kakeibo/contexts/identity/application/port/IdentityEventPublisher.java`
- Create: `backend/src/main/java/kakeibo/contexts/identity/application/port/PasswordHashingPort.java`
- Create: `backend/src/main/java/kakeibo/contexts/identity/application/port/GoogleIdentityVerifierPort.java`
- Create: `backend/src/main/java/kakeibo/contexts/identity/application/port/TokenServicePort.java`
- Create: `backend/src/main/java/kakeibo/contexts/identity/infrastructure/messaging/SpringIdentityEventPublisher.java`
- Create identity infrastructure adapters for `PasswordHashingPort`, `GoogleIdentityVerifierPort`, and `TokenServicePort` using the existing Spring `PasswordEncoder`, `GoogleIdTokenVerifier`, and `JwtService`.
- Create: `backend/src/main/java/kakeibo/contexts/ledger/category/integration/DefaultCategoryProvisioningListener.java`
- Modify: `backend/src/main/java/kakeibo/contexts/ledger/category/application/CategoryApplicationService.java`
- Modify: `backend/src/main/java/kakeibo/contexts/identity/application/AuthService.java`
- Delete: `backend/src/main/java/kakeibo/contexts/identity/application/port/DefaultCategoryProvisioningPort.java`
- Delete: `backend/src/main/java/kakeibo/contexts/identity/infrastructure/external/PersistenceDefaultCategoryProvisioningAdapter.java`
- Modify: `backend/src/test/java/kakeibo/contexts/identity/application/AuthServiceTest.java`
- Create: `backend/src/test/java/kakeibo/contexts/ledger/category/integration/DefaultCategoryProvisioningListenerTest.java`

**Interfaces:**
- Produces: `UserRegisteredEvent(UUID userId, String localeTag)`.
- Produces: `IdentityEventPublisher.publish(UserRegisteredEvent event)`.
- Produces: framework-neutral identity security ports used by `AuthService`, `UserProfileApplicationService`, and `RefreshTokenRotationService`.
- Produces: `CategoryApplicationService.provisionDefaults(UUID userId, String localeTag)`.
- Preserves: synchronous default-category creation before registration returns.

- [ ] **Step 1: Change AuthServiceTest to expect a registration event**

```java
verify(identityEventPublisher)
    .publish(new UserRegisteredEvent(createdUser.id(), command.localeTag()));
```

Assert publication happens after persistence:

```java
InOrder registrationOrder = inOrder(identityUserAccessPort, identityEventPublisher);
registrationOrder.verify(identityUserAccessPort).save(any());
registrationOrder.verify(identityEventPublisher).publish(any(UserRegisteredEvent.class));
```

- [ ] **Step 2: Add a listener characterization test**

```java
@Test
void provisionsDefaultsForRegisteredUser() {
  listener.on(new UserRegisteredEvent(userId, "vi-VN"));

  verify(categoryApplicationService).provisionDefaults(userId, "vi-VN");
}
```

Move the locale-aware category templates from the deleted persistence adapter into `CategoryApplicationService.provisionDefaults`; persist them through the existing category store contract so the listener contains no category construction rules.

- [ ] **Step 3: Run both tests and verify red**

```bash
cd backend
./gradlew test --tests '*AuthServiceTest' --tests '*DefaultCategoryProvisioningListenerTest'
```

Expected: FAIL because the event publisher and listener do not exist.

- [ ] **Step 4: Implement synchronous in-process publication**

```java
public interface IdentityEventPublisher {
  void publish(UserRegisteredEvent event);
}

@Component
final class SpringIdentityEventPublisher implements IdentityEventPublisher {
  private final ApplicationEventPublisher publisher;

  @Override
  public void publish(UserRegisteredEvent event) {
    publisher.publishEvent(event);
  }
}
```

Use a normal `@EventListener`, not `@TransactionalEventListener`, so provisioning remains synchronous.

- [ ] **Step 5: Replace cross-context UserEntity associations with scalar IDs**

For each non-identity entity, replace the relationship with the existing column:

```java
@Column(name = "user_id", nullable = false)
private UUID userId;
```

Update JPQL from `entity.user.id` to `entity.userId`; update derived repository methods from `findByUser_Id...` to `findByUserId...`; remove `UserRepository` lookups used only to create entity references.

Replace direct identity application dependencies on `PasswordEncoder`, `GoogleIdTokenVerifier`, and `JwtService` with the three identity ports. Preserve the current method shapes on the ports so this is dependency inversion, not auth behavior redesign. Remove the temporary identity exclusion from `application_does_not_depend_on_delivery_or_persistence` after adapters compile.

- [ ] **Step 6: Verify identity, ledger, and receipt persistence tests**

```bash
cd backend
./gradlew test --tests 'kakeibo.contexts.identity.*' \
  --tests 'kakeibo.contexts.ledger.*' \
  --tests '*ReceiptJsonPersistenceMappingTest'
```

Expected: all selected tests pass; no failure mentions a stale `UserEntity` association.

Add and run this ArchUnit rule in the same step:

```java
@ArchTest
static final ArchRule contexts_do_not_depend_on_identity_persistence =
    noClasses()
        .that()
        .resideOutsideOfPackage("kakeibo.contexts.identity..")
        .should()
        .dependOnClassesThat()
        .resideInAPackage("kakeibo.contexts.identity..persistence..");
```

- [ ] **Step 7: Format and commit identity isolation**

```bash
cd backend
./gradlew spotlessApply spotlessCheck
cd ..
git add backend/src/main backend/src/test
git commit -m "refactor(identity): isolate user persistence model"
```

### Task 4: Make reporting a one-way read-side module

**Files:**
- Move transaction read use cases `CalendarDayQueryHandler.java`, `CalendarDayAggregateResult.java`, `CalendarDayResult.java`, `CalendarDayTransactionResult.java`, `CalendarMonthQueryHandler.java`, `CalendarMonthResult.java`, `CashflowRangeQueryHandler.java`, `CashflowRangeResult.java`, and `TopCategoryResult.java` into `backend/src/main/java/kakeibo/contexts/reporting/application`.
- Move or replace `ReportingCategoryPort` usage so ledger no longer imports reporting.
- Modify: `backend/src/main/java/kakeibo/contexts/reporting/application/ReportingApplicationService.java`
- Modify: `backend/src/main/java/kakeibo/contexts/reporting/application/NetWorthQueryHandler.java`
- Modify: `backend/src/main/java/kakeibo/contexts/reporting/infrastructure/external/PersistenceReportingReadAdapter.java`
- Modify: `backend/src/main/java/kakeibo/contexts/reporting/infrastructure/external/PersistenceReportingCategoryAdapter.java`
- Modify: `backend/src/main/java/kakeibo/api/controller/ReportingController.java`
- Modify: `backend/src/test/java/kakeibo/contexts/reporting/application/LedgerReportingApplicationServiceTest.java`
- Modify: `backend/src/test/java/kakeibo/contexts/reporting/application/CalendarMonthQueryHandlerTest.java`

**Interfaces:**
- Consumes: ledger `TransactionReadPort`-equivalent application read contract and account list application contract.
- Produces: all calendar/cashflow/net-worth/reporting results from `contexts.reporting.application`.
- Guarantees: no class under `contexts.ledger` imports `contexts.reporting`.

- [ ] **Step 1: Change the calendar test package to reporting and add a dependency-direction assertion**

```java
assertThat(CalendarMonthQueryHandler.class.getPackageName())
    .isEqualTo("kakeibo.contexts.reporting.application");
```

- [ ] **Step 2: Run reporting tests and verify red**

```bash
cd backend
./gradlew test --tests 'kakeibo.contexts.reporting.*'
```

Expected: FAIL until the handlers move and imports are updated.

- [ ] **Step 3: Move read use cases and invert the adapters**

Reporting application owns the query objects/results. `PersistenceReportingReadAdapter` becomes `LedgerReportingReadAdapter` and implements the existing `ReportingReadPort` by consuming ledger's `TransactionReadPort`; `PersistenceReportingCategoryAdapter` becomes `LedgerReportingCategoryAdapter` and consumes the ledger category application contract. The public reporting port remains:

```java
public interface ReportingReadPort {
  List<ReportingTransactionRow> findForMonth(
      UUID userId, LocalDate fromDate, LocalDate toDate);

  record ReportingTransactionRow(
      UUID categoryId,
      String type,
      BigDecimal amount,
      Currency currency,
      LocalDate txnDate) {}
}
```

Concrete reporting persistence integration may reuse ledger application read contracts, but must not import ledger repositories/entities. Move `FxConversionService` only within reporting; ledger must have no FX dependency.

- [ ] **Step 4: Remove ledger-to-reporting imports and update controller wiring**

Use reporting handlers/services directly from `ReportingController`. Any calendar method formerly forwarded by a transaction service is removed rather than recreated.

Add the rule that makes the direction executable:

```java
@ArchTest
static final ArchRule ledger_does_not_depend_on_workflow_or_reporting_modules =
    noClasses()
        .that()
        .resideInAPackage("kakeibo.contexts.ledger..")
        .should()
        .dependOnClassesThat()
        .resideInAnyPackage(
            "kakeibo.contexts.imports..",
            "kakeibo.contexts.receipt..",
            "kakeibo.contexts.reporting..");
```

- [ ] **Step 5: Run reporting, endpoint, and architecture tests**

```bash
cd backend
./gradlew test --tests 'kakeibo.contexts.reporting.*' \
  --tests 'kakeibo.api.contract.ApiEndpointContractTest' \
  --tests 'kakeibo.architecture.ArchitectureRulesTest'
```

Expected: reporting tests pass; `ledger_does_not_depend_on_workflow_or_reporting_modules` passes.

- [ ] **Step 6: Format and commit reporting ownership**

```bash
cd backend
./gradlew spotlessApply spotlessCheck
cd ..
git add backend/src/main backend/src/test
git commit -m "refactor(reporting): enforce read-side ownership"
```

### Task 5: Give imports ownership of sessions and remove persistence coupling

**Files:**
- Modify: `backend/src/main/java/kakeibo/contexts/imports/persistence/TransactionImportSessionEntity.java`
- Modify: `backend/src/main/java/kakeibo/contexts/imports/persistence/TransactionImportSessionRepository.java`
- Move parser value types from `contexts.imports` root to `contexts.imports.parsing` while keeping public API mapping unchanged.
- Move `TransactionImportService.java` and `ImportCommitProcessor.java` to `contexts.imports.workflow`.
- Move `ImportSessionMapper.java` to `contexts.imports.persistence`.
- Modify: `backend/src/main/java/kakeibo/contexts/imports/application/TransactionImportApplicationService.java`
- Modify: `backend/src/main/java/kakeibo/contexts/imports/application/port/ImportWorkflowPort.java`
- Modify: `backend/src/main/java/kakeibo/api/controller/TransactionImportController.java`
- Modify imports in `backend/src/test/java/kakeibo/contexts/imports/MobilePdfUtilsTest.java`
- Create: `backend/src/test/java/kakeibo/contexts/imports/application/TransactionImportApplicationServiceTest.java`

**Interfaces:**
- Consumes: ledger account/category read contracts and `CanonicalTransactionApplicationService.create(TransactionCreateCommand)`.
- Consumes: reporting `MonthlyReportSnapshotApplicationService` only through its application contract.
- Produces: imports-owned session persistence over existing table `transaction_import_sessions`.

- [ ] **Step 1: Add an application-service delegation test**

```java
@Test
void commitUsesWorkflowBoundary() {
  CommitImportCommand command =
      new CommitImportCommand(
          userId,
          previewId,
          accountId,
          categoryId,
          "{description}",
          "skip",
          List.of("row-1"),
          "import-command-1");

  applicationService.commit(command);

  verify(importWorkflowPort).commit(command);
}
```

Add an `ArgumentCaptor<CanonicalTransactionApplicationService.TransactionCreateCommand>` assertion to the processor test:

```java
verify(canonicalTransactionApplicationService).create(transactionCaptor.capture());
CanonicalTransactionApplicationService.TransactionCreateCommand created =
    transactionCaptor.getValue();
assertThat(created.userId()).isEqualTo(userId);
assertThat(created.sourceMetadata().importSessionId()).isEqualTo(previewId);
```

Add `imports_do_not_depend_on_other_context_persistence` from Step 4 to `ArchitectureRulesTest` before implementation so the architecture test supplies the red signal.

- [ ] **Step 2: Run imports tests and verify red**

```bash
cd backend
./gradlew test --tests 'kakeibo.contexts.imports.*'
```

Expected: the application delegation characterization passes, while the processor test and imports ArchUnit rule fail before imports stops using ledger persistence.

- [ ] **Step 3: Move import-session persistence and convert its user association**

```java
@Column(name = "user_id", nullable = false)
private UUID userId;
```

Rename `findByUser_IdOrderByCreatedAtDesc` to `findByUserIdOrderByCreatedAtDesc`. Preserve `@Table`, column names, paging, and ordering.

- [ ] **Step 4: Replace ledger repository/entity usage with application contracts**

Use ledger account/category ownership lookups and canonical create command:

```java
canonicalTransactionApplicationService.create(
    new TransactionCreateCommand(
        command.userId(),
        account.id(),
        null,
        categoryId,
        type,
        amount,
        account.currency(),
        txnDate,
        counterparty,
        note,
        "posted",
        false,
        idempotencyKey,
        acceptedAt,
        sourceMetadata));
```

Do not import ledger persistence or identity persistence.

Add an imports-specific rule before running the architecture suite:

```java
@ArchTest
static final ArchRule imports_do_not_depend_on_other_context_persistence =
    noClasses()
        .that()
        .resideInAPackage("kakeibo.contexts.imports..")
        .should()
        .dependOnClassesThat()
        .resideInAnyPackage(
            "kakeibo.contexts.ledger..persistence..",
            "kakeibo.contexts.identity..persistence..",
            "kakeibo.contexts.reporting..persistence..");
```

- [ ] **Step 5: Run imports, API contracts, and architecture tests**

```bash
cd backend
./gradlew test --tests 'kakeibo.contexts.imports.*' \
  --tests 'kakeibo.api.contract.ApiEndpointContractTest' \
  --tests 'kakeibo.architecture.ArchitectureRulesTest'
```

Expected: imports tests pass and no architecture violation originates in `contexts.imports`.

- [ ] **Step 6: Format and commit imports ownership**

```bash
cd backend
./gradlew spotlessApply spotlessCheck
cd ..
git add backend/src/main backend/src/test
git commit -m "refactor(imports): own import workflow persistence"
```

### Task 6: Isolate receipt workflow dependencies and move outbox into platform

**Files:**
- Move all classes under `backend/src/main/java/kakeibo/contexts/receipt/infrastructure/external/usecase` to `backend/src/main/java/kakeibo/contexts/receipt/workflow`.
- Move `ReceiptOcrApplicationService.java` to `contexts.receipt.application`.
- Modify package consumers of `backend/src/main/java/kakeibo/platform/messaging/outbox/OutboxEventEntity.java` and `OutboxEventRepository.java`, which Task 2 placed at their final owner.
- Modify: `backend/src/main/java/kakeibo/contexts/receipt/infrastructure/messaging/ReceiptOcrOutboxPublisherJob.java`
- Modify receipt workflow classes that import ledger/identity/reporting persistence.
- Modify receipt repositories after scalar user-ID conversion.
- Modify: `backend/src/main/java/kakeibo/api/controller/ReceiptOcrController.java`
- Move/update receipt tests to match application package ownership.
- Create: `backend/src/test/java/kakeibo/contexts/receipt/workflow/ConfirmDraftUseCaseTest.java`

**Interfaces:**
- Consumes: ledger account/category read contracts and canonical transaction write contract.
- Consumes: `platform.messaging.outbox.OutboxEventRepository` only from receipt messaging/persistence integration, not receipt application.
- Produces: a stable receipt application façade and internal `contexts.receipt.workflow` use cases with no other context's persistence imports.

- [ ] **Step 1: Add a confirm-draft boundary test**

```java
@Test
void confirmCreatesCanonicalTransactionWithoutLedgerRepositoryAccess() {
  useCase.handle(command);

  verify(canonicalTransactionApplicationService).create(any(TransactionCreateCommand.class));
  verify(receiptSessionRepository).save(any(ReceiptSessionEntity.class));
}
```

The test may mock receipt-owned repositories, but it must not import a ledger, identity, or reporting entity/repository.
Also assert the new owner package:

```java
assertThat(ConfirmDraftUseCase.class.getPackageName())
    .isEqualTo("kakeibo.contexts.receipt.workflow");
```

- [ ] **Step 2: Run the focused test and verify red**

```bash
cd backend
./gradlew test --tests '*ConfirmDraftUseCaseTest'
```

Expected: FAIL until confirm orchestration is moved to the receipt workflow package and its ledger dependencies use application contracts.

- [ ] **Step 3: Move receipt use cases to the workflow package**

Keep `ReceiptOcrApplicationService` as the public module façade and move detailed orchestration behind it:

```java
package kakeibo.contexts.receipt.workflow;
```

Receipt workflow classes may continue using receipt-owned entities/repositories and existing OCR, LLM, storage, token, metrics, and messaging integrations. They must not use another context's entity or repository.

- [ ] **Step 4: Replace ledger/identity persistence imports**

Confirm uses ledger account/category application contracts for ownership and `CanonicalTransactionApplicationService.create`. Receipt persistence stores scalar `userId` and `categoryId` rather than identity/ledger entity associations. Keep the same table/column annotations.

- [ ] **Step 5: Finish generic outbox ownership in platform**

Only package/class ownership changes. Move the existing class byte-for-byte, then change its package declaration to:

```java
package kakeibo.platform.messaging.outbox;
```

Receipt messaging infrastructure may import this platform component. Receipt application publishes through its existing outbound event contract and does not import the repository.

Add a receipt-specific persistence rule:

```java
@ArchTest
static final ArchRule receipt_does_not_depend_on_other_context_persistence =
    noClasses()
        .that()
        .resideInAPackage("kakeibo.contexts.receipt..")
        .should()
        .dependOnClassesThat()
        .resideInAnyPackage(
            "kakeibo.contexts.ledger..persistence..",
            "kakeibo.contexts.identity..persistence..",
            "kakeibo.contexts.reporting..persistence..");
```

- [ ] **Step 6: Run receipt, observability, endpoint, and architecture tests**

```bash
cd backend
./gradlew test --tests 'kakeibo.contexts.receipt.*' \
  --tests 'kakeibo.platform.observability.*' \
  --tests 'kakeibo.api.contract.ApiEndpointContractTest' \
  --tests 'kakeibo.architecture.ArchitectureRulesTest'
```

Expected: all selected tests and every target architecture rule pass.

- [ ] **Step 7: Format and commit receipt/platform ownership**

```bash
cd backend
./gradlew spotlessApply spotlessCheck
cd ..
git add backend/src/main backend/src/test
git commit -m "refactor(receipt): isolate workflow orchestration"
```

### Task 7: Remove scaffold packages, tighten rules, update docs, and verify

**Files:**
- Delete every `backend/src/main/java/kakeibo/contexts/**/package-info.java` whose package contains no other Java type.
- Modify: `backend/src/test/java/kakeibo/architecture/ArchitectureRulesTest.java`
- Modify: `docs/20_engineering/architecture/current-backend-architecture.md`
- Modify: `docs/20_engineering/backend/backend-package-and-context-map.md`
- Modify: `docs/20_engineering/backend/ledger-and-transactions-design.md`
- Modify: `docs/20_engineering/backend/receipt-and-imports-technical-debt.md`

**Interfaces:**
- Consumes: all package and contract decisions from Tasks 1–6.
- Produces: strict ArchUnit rules with no temporary empty-package allowances and canonical Vietnamese architecture documentation.

- [ ] **Step 1: Delete empty scaffold files and prove legacy packages are gone**

```bash
find backend/src/main/java/kakeibo/contexts -name package-info.java -print
rg -n 'com\.example\.kakeibo\.contexts\.(accounts|categories|transactions|budgets)' backend/src || true
```

Expected after deletion/import updates: the first command prints nothing because this refactor does not retain package-only documentation files; the second command also prints nothing.

- [ ] **Step 2: Tighten ArchUnit rules**

Verify there are no `.allowEmptyShould(true)` calls. Retain the identity-isolation rule added in Task 3:

```java
@ArchTest
static final ArchRule contexts_do_not_depend_on_identity_persistence =
    noClasses()
        .that()
        .resideOutsideOfPackage("kakeibo.contexts.identity..")
        .should()
        .dependOnClassesThat()
        .resideInAPackage("kakeibo.contexts.identity.persistence..");
```

- [ ] **Step 3: Update canonical architecture docs**

Document the exact target tree, dependency direction, scalar cross-context IDs, imports/receipt ownership, reporting read-side role, platform outbox, and the rule that empty package templates are not created. Remove claims that each context should expose a uniform command/query/usecase/port template.

- [ ] **Step 4: Run formatting and the full backend verification suite**

```bash
cd backend
./gradlew spotlessApply
./gradlew spotlessCheck
./gradlew test
./gradlew build
cd ..
git diff --check
```

Expected: every command exits 0.

- [ ] **Step 5: Prove schema scope and dependency cleanup**

```bash
git diff master --name-only -- backend/src/main/resources/db/migration
rg -n '^import com\.example\.kakeibo\.contexts\..*\.persistence\.' \
  backend/src/main/java/kakeibo/contexts -g '*.java'
rg -n 'SecurityContextHolder|ThreadLocal' \
  backend/src/main/java/kakeibo/contexts -g '*.java'
```

Expected: no migration files; persistence imports, if printed, stay within the same context; no application/domain business context reads from security or thread-local state.

- [ ] **Step 6: Commit cleanup and documentation**

```bash
git add backend/src/main backend/src/test docs/20_engineering
git commit -m "docs(backend): align architecture with ledger modules"
```

- [ ] **Step 7: Run fresh post-commit verification**

```bash
cd backend
./gradlew spotlessCheck test build
cd ..
git status --short --branch
git log --oneline master..HEAD
```

Expected: Gradle exits 0, working tree is clean, and the branch contains the design plus reviewable implementation commits from this plan.
