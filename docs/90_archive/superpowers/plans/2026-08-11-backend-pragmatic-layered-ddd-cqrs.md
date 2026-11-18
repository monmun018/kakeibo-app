# Backend Pragmatic Layered DDD + CQRS Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Refactor the complete Spring Boot backend to feature-first pragmatic Layered DDD with selective CQRS, concise naming, explicit responsibility ownership, and unchanged observable behavior.

**Architecture:** Each bounded context remains a module in the modular monolith and is organized by feature, with only the application, domain, and infrastructure packages that have real responsibilities. Write workflows use cohesive `*CommandService` classes and domain-owned invariants; read workflows use `*QueryService` plus projection-oriented `*QueryRepository` contracts without hydrating write aggregates unnecessarily. Interfaces and adapters remain for cross-context or third-party technology boundaries, while internal forwarding ports and historical terminology are removed.

**Tech Stack:** Java 25, Spring Boot 4, Spring Data JPA, PostgreSQL, Flyway, RabbitMQ/outbox, ArchUnit, JUnit 5, Mockito, AssertJ, Gradle, Spotless.

## Global Constraints

- Keep every existing HTTP endpoint, request/response shape, authorization behavior, HTTP status, and stable error code unchanged.
- Keep the current database schema; do not add a Flyway migration for package, class, or model refactoring.
- Keep transaction, balance, statement import, mail import, receipt, identity, and reporting semantics unchanged.
- Mutation-only application entry points use `*CommandService`; read-side entry points use `*QueryService` when CQRS adds value.
- Do not apply `1 Command = 1 Handler`; a command service may handle multiple cohesive commands.
- Repository contracts only load and save the model they name; they do not absorb idempotency, event publishing, balance changes, or unrelated source workflows.
- Prefer aggregate/entity and value-object ownership before introducing a domain `*Policy`.
- Do not create catch-all `Utils`, `Helper`, or `Common` classes; reusable components require a narrow capability name and clear owner.
- Keep interface/adapter boundaries for third-party technology even with one implementation when the boundary isolates the technology.
- `TransactionCommands` uses Ledger ubiquitous language and never names Receipt, Mail Import, or Statement workflow internals.
- Balance updates, command-result persistence, idempotency state, events, and outbox rows are conditional on workflow semantics.
- Public Java types and non-trivial public/protected methods follow the repository Javadoc policy.
- Every task must leave production code compiling and its focused tests passing before commit.

---

## Phase 1: Guardrails and Ledger Core

### Task 1: Split Account, Category, and Budget command/query responsibilities

**Files:**
- Rename: `backend/src/main/java/kakeibo/contexts/ledger/account/application/WalletAccountApplicationService.java` → `backend/src/main/java/kakeibo/contexts/ledger/account/application/AccountCommandService.java`
- Create: `backend/src/main/java/kakeibo/contexts/ledger/account/application/AccountQueryService.java`
- Rename: `backend/src/main/java/kakeibo/contexts/ledger/account/application/port/WalletAccountStorePort.java` → `backend/src/main/java/kakeibo/contexts/ledger/account/domain/AccountRepository.java`
- Rename: `backend/src/main/java/kakeibo/contexts/ledger/account/infrastructure/persistence/AccountRepository.java` → `backend/src/main/java/kakeibo/contexts/ledger/account/infrastructure/persistence/AccountJpaRepository.java`
- Rename: `backend/src/main/java/kakeibo/contexts/ledger/account/infrastructure/WalletAccountPersistenceAdapter.java` → `backend/src/main/java/kakeibo/contexts/ledger/account/infrastructure/persistence/JpaAccountRepository.java`
- Rename: `backend/src/main/java/kakeibo/contexts/ledger/category/application/CategoryApplicationService.java` → `backend/src/main/java/kakeibo/contexts/ledger/category/application/CategoryCommandService.java`
- Create: `backend/src/main/java/kakeibo/contexts/ledger/category/application/CategoryQueryService.java`
- Rename: `backend/src/main/java/kakeibo/contexts/ledger/category/application/port/CategoryStorePort.java` → `backend/src/main/java/kakeibo/contexts/ledger/category/domain/CategoryRepository.java`
- Create: `backend/src/main/java/kakeibo/contexts/ledger/category/domain/Category.java`
- Rename: `backend/src/main/java/kakeibo/contexts/ledger/category/infrastructure/persistence/CategoryRepository.java` → `backend/src/main/java/kakeibo/contexts/ledger/category/infrastructure/persistence/CategoryJpaRepository.java`
- Rename: `backend/src/main/java/kakeibo/contexts/ledger/category/infrastructure/external/PersistenceCategoryStoreAdapter.java` → `backend/src/main/java/kakeibo/contexts/ledger/category/infrastructure/persistence/JpaCategoryRepository.java`
- Rename: `backend/src/main/java/kakeibo/contexts/ledger/category/application/port/CategoryUsagePort.java` → `backend/src/main/java/kakeibo/contexts/ledger/category/application/CategoryUsage.java`
- Rename: `backend/src/main/java/kakeibo/contexts/ledger/category/infrastructure/external/TransactionCategoryUsageAdapter.java` → `backend/src/main/java/kakeibo/contexts/ledger/category/infrastructure/persistence/JpaCategoryUsage.java`
- Rename: `backend/src/main/java/kakeibo/contexts/ledger/budget/application/BudgetApplicationService.java` → `backend/src/main/java/kakeibo/contexts/ledger/budget/application/BudgetCommandService.java`
- Create: `backend/src/main/java/kakeibo/contexts/ledger/budget/application/BudgetQueryService.java`
- Create: `backend/src/main/java/kakeibo/contexts/ledger/budget/domain/Budget.java`
- Rename: `backend/src/main/java/kakeibo/contexts/ledger/budget/application/port/BudgetStorePort.java` → `backend/src/main/java/kakeibo/contexts/ledger/budget/domain/BudgetRepository.java`
- Delete after using `CategoryRepository`: `backend/src/main/java/kakeibo/contexts/ledger/budget/application/port/BudgetCategoryPort.java`
- Delete after using `CategoryRepository`: `backend/src/main/java/kakeibo/contexts/ledger/budget/infrastructure/external/PersistenceBudgetCategoryAdapter.java`
- Rename: `backend/src/main/java/kakeibo/contexts/ledger/budget/infrastructure/persistence/BudgetRepository.java` → `backend/src/main/java/kakeibo/contexts/ledger/budget/infrastructure/persistence/BudgetJpaRepository.java`
- Rename: `backend/src/main/java/kakeibo/contexts/ledger/budget/infrastructure/external/PersistenceBudgetStoreAdapter.java` → `backend/src/main/java/kakeibo/contexts/ledger/budget/infrastructure/persistence/JpaBudgetRepository.java`
- Modify: `backend/src/main/java/kakeibo/api/controller/AccountController.java`
- Modify: `backend/src/main/java/kakeibo/api/controller/CategoryController.java`
- Modify: `backend/src/main/java/kakeibo/api/controller/BudgetController.java`
- Rename test: `backend/src/test/java/kakeibo/contexts/ledger/account/application/WalletAccountApplicationServiceTest.java` → `backend/src/test/java/kakeibo/contexts/ledger/account/application/AccountCommandServiceTest.java`
- Create test: `backend/src/test/java/kakeibo/contexts/ledger/account/application/AccountQueryServiceTest.java`
- Create test: `backend/src/test/java/kakeibo/contexts/ledger/category/application/CategoryCommandServiceTest.java`
- Create test: `backend/src/test/java/kakeibo/contexts/ledger/category/application/CategoryQueryServiceTest.java`
- Create test: `backend/src/test/java/kakeibo/contexts/ledger/budget/application/BudgetCommandServiceTest.java`
- Create test: `backend/src/test/java/kakeibo/contexts/ledger/budget/application/BudgetQueryServiceTest.java`

**Interfaces:**
- Consumes: Existing account/category/budget commands, results, JPA entities, and Spring Data query methods.
- Produces: `AccountCommandService`, `AccountQueryService`, `CategoryCommandService`, `CategoryQueryService`, `BudgetCommandService`, `BudgetQueryService`, plus aggregate repositories used by later Ledger tasks.

- [ ] **Step 1: Change focused tests to require command/query entry points**

Move the account test and add focused tests that construct separate services. Use this contract:

```java
assertThat(AccountCommandService.class.getSimpleName()).isEqualTo("AccountCommandService");
assertThat(AccountQueryService.class.getDeclaredMethod("listByUser", ListAccountsQuery.class))
    .isNotNull();
assertThat(CategoryQueryService.class.getDeclaredMethod("listByUser", ListCategoriesQuery.class))
    .isNotNull();
assertThat(BudgetQueryService.class.getDeclaredMethod("getBudgets", GetBudgetsQuery.class))
    .isNotNull();
```

- [ ] **Step 2: Run the focused tests and verify the new types are absent**

Run:

```bash
cd backend
./gradlew test --tests '*AccountCommandServiceTest' --tests '*AccountQueryServiceTest' --tests '*Category*ServiceTest' --tests '*Budget*ServiceTest'
```

Expected: test compilation fails because the six new command/query service types do not exist.

- [ ] **Step 3: Introduce domain repository contracts and technology-specific JPA names**

Use aggregate-oriented contracts. For example:

```java
public interface AccountRepository {
  WalletAccount create(WalletAccount account);
  WalletAccount requireOwned(UUID userId, UUID accountId);
  WalletAccount requireById(UUID accountId);
  List<WalletAccount> findByUserId(UUID userId);
  WalletAccount save(WalletAccount account);
  void deleteOwned(UUID userId, UUID accountId);
}

public interface CategoryRepository {
  Optional<Category> findOwned(UUID userId, UUID categoryId);
  List<Category> findByUserId(UUID userId);
  Category save(Category category);
  void deleteOwned(UUID userId, UUID categoryId);
}

public interface BudgetRepository {
  Optional<Budget> find(UUID userId, UUID categoryId, LocalDate monthStart);
  List<Budget> findByUserAndMonth(UUID userId, LocalDate monthStart);
  Budget save(Budget budget);
}
```

Rename Spring Data interfaces to `AccountJpaRepository`, `CategoryJpaRepository`, and
`BudgetJpaRepository`. Implement the domain contracts in `JpaAccountRepository`,
`JpaCategoryRepository`, and `JpaBudgetRepository`; keep mapping and ownership filters unchanged.

- [ ] **Step 4: Split mutation and read methods without changing command/result contracts**

Move account `create`, `update`, `adjustBalance`, `recalculateBalance`, and `delete` into
`AccountCommandService`; move `listByUser` into `AccountQueryService`. Apply the same split to
category and budget:

```java
@Service
public final class BudgetCommandService {
  private final BudgetRepository budgets;
  private final CategoryRepository categories;
  private final Clock clock;

  @Transactional
  public void setBudget(SetBudgetCommand command) {
    Category category = categories.findOwned(command.userId(), command.categoryId())
        .orElseThrow(() -> new NotFoundException("Category not found"));
    LocalDate month = command.month().withDayOfMonth(1);
    OffsetDateTime now = OffsetDateTime.now(clock);
    Budget budget = budgets.find(command.userId(), category.id(), month)
        .map(current -> current.changeAmount(command.amount(), now))
        .orElseGet(() -> Budget.monthly(
            command.userId(), category.id(), category.name(), command.amount(), month, now));
    budgets.save(budget);
  }
}

@Service
public final class BudgetQueryService {
  private final BudgetRepository budgets;
  private final SpendingQueryPort spending;

  @Transactional(readOnly = true)
  public List<BudgetResult> getBudgets(GetBudgetsQuery query) {
    LocalDate start = query.month().withDayOfMonth(1);
    LocalDate end = query.month().withDayOfMonth(query.month().lengthOfMonth());
    Map<UUID, BigDecimal> totals = spending.expenseTotalsByCategory(query.userId(), start, end);
    return budgets.findByUserAndMonth(query.userId(), start).stream()
        .map(budget -> {
          BigDecimal spent = totals.getOrDefault(budget.categoryId(), BigDecimal.ZERO);
          BigDecimal remaining = budget.amount().subtract(spent);
          double percentage = budget.amount().signum() == 0
              ? 0
              : spent.divide(budget.amount(), 4, RoundingMode.HALF_UP).doubleValue() * 100;
          return new BudgetResult(
              budget.id(), budget.categoryId(), budget.categoryName(), budget.amount(),
              spent, remaining, percentage);
        })
        .toList();
  }
}
```

Keep simple category/budget validation in their aggregate/value types or command service; do not
create a generic policy class.

Keep `SpendingQueryPort` and `TransactionReadBudgetSpendingAdapter` temporarily in this task so the
commit remains independently compilable. Task 3 replaces them with direct use of Ledger's
`TransactionQueryRepository`, then removes both transitional types.

- [ ] **Step 5: Update controllers and same-Ledger callers**

Inject command services for POST/PATCH/DELETE endpoints and query services for GET endpoints.
Update `DefaultCategoryProvisioningAdapter` to call `CategoryCommandService`. Do not change routes,
DTO mapping, status codes, or response shapes.

- [ ] **Step 6: Format and run focused Ledger tests**

Run:

```bash
cd backend
./gradlew spotlessApply
./gradlew test --tests 'kakeibo.contexts.ledger.account.*' --tests 'kakeibo.contexts.ledger.category.*' --tests 'kakeibo.contexts.ledger.budget.*' --tests 'kakeibo.api.controller.*Account*' --tests 'kakeibo.api.controller.*Category*' --tests 'kakeibo.api.controller.*Budget*'
```

Expected: all selected tests pass and no controller endpoint contract changes.

- [ ] **Step 7: Commit the cohesive Ledger support-feature split**

```bash
git add backend/src/main/java/kakeibo/contexts/ledger backend/src/main/java/kakeibo/api/controller backend/src/test/java/kakeibo/contexts/ledger
git commit -m "refactor(ledger): split account category and budget cqrs paths"
```

### Task 2: Move transaction invariants into a write-side domain model

**Files:**
- Create: `backend/src/main/java/kakeibo/contexts/ledger/transaction/domain/Transaction.java`
- Create: `backend/src/main/java/kakeibo/contexts/ledger/transaction/domain/BalanceImpact.java`
- Create: `backend/src/main/java/kakeibo/contexts/ledger/transaction/domain/PostingStatus.java`
- Modify: `backend/src/main/java/kakeibo/contexts/ledger/transaction/domain/Money.java`
- Modify: `backend/src/main/java/kakeibo/contexts/ledger/transaction/domain/TransactionType.java`
- Create test: `backend/src/test/java/kakeibo/contexts/ledger/transaction/domain/TransactionTest.java`
- Create test: `backend/src/test/java/kakeibo/contexts/ledger/transaction/domain/BalanceImpactTest.java`
- Create test: `backend/src/test/java/kakeibo/contexts/ledger/transaction/domain/PostingStatusTest.java`

**Interfaces:**
- Consumes: Existing transaction types, `Money`, account/category ownership results, and current transaction behavior from `CanonicalTransactionApplicationServiceTest`.
- Produces: One write-side `Transaction` model with update/delete transitions and deterministic balance impact.

- [ ] **Step 1: Write domain tests for the rules currently embedded in the application service**

Cover positive amount, entry/category direction, transfer account/currency compatibility, update,
soft delete, and balance impact. Representative assertions:

```java
UUID transactionId = UUID.fromString("00000000-0000-7000-8000-000000000001");
UUID userId = UUID.fromString("00000000-0000-7000-8000-000000000002");
UUID accountId = UUID.fromString("00000000-0000-7000-8000-000000000003");
UUID categoryId = UUID.fromString("00000000-0000-7000-8000-000000000004");
OffsetDateTime now = OffsetDateTime.parse("2026-08-12T00:00:00Z");

Transaction expense = Transaction.recordEntry(
    transactionId, userId, accountId, categoryId, CategoryType.EXPENSE,
    TransactionType.EXPENSE, new Money(new BigDecimal("1200"), Currency.JPY),
    Currency.JPY, LocalDate.of(2026, 8, 12), "Store", "Lunch",
    PostingStatus.POSTED, true, now);
assertThat(expense.balanceImpact())
    .isEqualTo(new BalanceImpact(accountId, new BigDecimal("-1200"), null, null));

assertThatThrownBy(() -> Transaction.recordTransfer(
        transactionId, userId, accountId, Currency.JPY, accountId, Currency.JPY,
        new Money(new BigDecimal("500"), Currency.JPY), LocalDate.of(2026, 8, 12),
        "Move funds", PostingStatus.POSTED, now))
    .isInstanceOf(IllegalArgumentException.class)
    .hasMessage("Transfer accounts must be different");

Transaction deleted = expense.delete(now.plusMinutes(1));
assertThat(deleted.deletedAt()).isEqualTo(now.plusMinutes(1));
```

- [ ] **Step 2: Run domain tests and confirm the new model is missing**

```bash
cd backend
./gradlew test --tests 'kakeibo.contexts.ledger.transaction.domain.*'
```

Expected: test compilation fails for `Transaction`, `BalanceImpact`, and `PostingStatus`.

- [ ] **Step 3: Implement the minimal domain types**

Use a value object for balance effects rather than account mutation:

```java
public record BalanceImpact(
    UUID accountId, BigDecimal accountDelta, UUID counterAccountId, BigDecimal counterDelta) {
  public BalanceImpact reverse() {
    return new BalanceImpact(
        accountId,
        accountDelta.negate(),
        counterAccountId,
        counterDelta == null ? null : counterDelta.negate());
  }
}
```

Use `PostingStatus` instead of the magic string `"posted"`. Let `Transaction` own amount/type
normalization, state transition, and impact calculation. Keep account/category lookup and IO in the
application layer.

Implement these factories so the test and later command service use one stable domain API:

```java
public static Transaction recordEntry(
    UUID id,
    UUID userId,
    UUID accountId,
    UUID categoryId,
    CategoryType categoryType,
    TransactionType type,
    Money money,
    Currency accountCurrency,
    LocalDate transactionDate,
    String counterpartyName,
    String note,
    PostingStatus postingStatus,
    boolean userEdited,
    OffsetDateTime now);

public static Transaction recordTransfer(
    UUID id,
    UUID userId,
    UUID fromAccountId,
    Currency fromCurrency,
    UUID toAccountId,
    Currency toCurrency,
    Money money,
    LocalDate transactionDate,
    String note,
    PostingStatus postingStatus,
    OffsetDateTime now);
```

- [ ] **Step 4: Consolidate duplicate transaction type representations**

Keep `kakeibo.contexts.ledger.transaction.domain.TransactionType` as the domain enum. Add explicit
API/persistence conversion tests now, but retain `ReadTransactionType` and the persistence enum
until Task 3 migrates every compilation reference in the same commit that removes them.

- [ ] **Step 5: Run the domain tests and legacy transaction characterization tests**

```bash
cd backend
./gradlew spotlessApply
./gradlew test --tests 'kakeibo.contexts.ledger.transaction.domain.*' --tests '*CanonicalTransactionApplicationServiceTest'
```

Expected: domain tests pass; the existing application characterization test still passes before
the service replacement.

- [ ] **Step 6: Commit the transaction domain ownership change**

```bash
git add backend/src/main/java/kakeibo/contexts/ledger/transaction/domain backend/src/test/java/kakeibo/contexts/ledger/transaction/domain
git commit -m "refactor(transaction): move write invariants into domain model"
```

### Task 3: Replace the canonical transaction service and storage-shaped port

**Files:**
- Rename: `backend/src/main/java/kakeibo/contexts/ledger/transaction/application/CanonicalTransactionApplicationService.java` → `backend/src/main/java/kakeibo/contexts/ledger/transaction/application/TransactionCommandService.java`
- Create: `backend/src/main/java/kakeibo/contexts/ledger/transaction/application/TransactionCommands.java`
- Create: `backend/src/main/java/kakeibo/contexts/ledger/transaction/application/RecordImportedTransactionCommand.java`
- Rename: `backend/src/main/java/kakeibo/contexts/ledger/transaction/application/ListTransactionsQueryHandler.java` → `backend/src/main/java/kakeibo/contexts/ledger/transaction/application/TransactionQueryService.java`
- Rename: `backend/src/main/java/kakeibo/contexts/ledger/transaction/application/port/TransactionReadPort.java` → `backend/src/main/java/kakeibo/contexts/ledger/transaction/application/TransactionQueryRepository.java`
- Modify: `backend/src/main/java/kakeibo/contexts/ledger/budget/application/BudgetQueryService.java`
- Delete after direct query migration: `backend/src/main/java/kakeibo/contexts/ledger/budget/application/port/SpendingQueryPort.java`
- Delete after direct query migration: `backend/src/main/java/kakeibo/contexts/ledger/budget/infrastructure/external/TransactionReadBudgetSpendingAdapter.java`
- Create: `backend/src/main/java/kakeibo/contexts/ledger/transaction/domain/TransactionRepository.java`
- Create: `backend/src/main/java/kakeibo/contexts/ledger/transaction/domain/TransactionSource.java`
- Create: `backend/src/main/java/kakeibo/contexts/ledger/transaction/domain/TransactionSourceRepository.java`
- Rename: `backend/src/main/java/kakeibo/contexts/ledger/transaction/infrastructure/persistence/TransactionRepository.java` → `backend/src/main/java/kakeibo/contexts/ledger/transaction/infrastructure/persistence/TransactionJpaRepository.java`
- Rename: `backend/src/main/java/kakeibo/contexts/ledger/transaction/infrastructure/external/PersistenceCanonicalTransactionAdapter.java` → `backend/src/main/java/kakeibo/contexts/ledger/transaction/infrastructure/persistence/JpaTransactionRepository.java`
- Rename: `backend/src/main/java/kakeibo/contexts/ledger/transaction/infrastructure/external/PersistenceTransactionReadAdapter.java` → `backend/src/main/java/kakeibo/contexts/ledger/transaction/infrastructure/persistence/JpaTransactionQueryRepository.java`
- Create: `backend/src/main/java/kakeibo/contexts/ledger/transaction/infrastructure/persistence/JpaTransactionSourceRepository.java`
- Rename: `backend/src/main/java/kakeibo/contexts/ledger/transaction/application/TransactionCommandPort.java` → `backend/src/main/java/kakeibo/contexts/ledger/transaction/application/TransactionCommandLog.java`
- Rename: `backend/src/main/java/kakeibo/contexts/ledger/transaction/infrastructure/external/PersistenceTransactionCommandAdapter.java` → `backend/src/main/java/kakeibo/contexts/ledger/transaction/infrastructure/persistence/JpaTransactionCommandLog.java`
- Rename: `backend/src/main/java/kakeibo/contexts/ledger/transaction/application/port/AccountCurrentBalancePort.java` → `backend/src/main/java/kakeibo/contexts/ledger/account/application/AccountBalanceUpdater.java`
- Rename: `backend/src/main/java/kakeibo/contexts/ledger/transaction/infrastructure/external/PersistenceAccountCurrentBalanceAdapter.java` → `backend/src/main/java/kakeibo/contexts/ledger/account/infrastructure/persistence/JpaAccountBalanceUpdater.java`
- Rename: `backend/src/main/java/kakeibo/contexts/ledger/transaction/application/port/TransactionDeletionOutboxPort.java` → `backend/src/main/java/kakeibo/contexts/ledger/transaction/application/TransactionEvents.java`
- Rename: `backend/src/main/java/kakeibo/contexts/ledger/transaction/infrastructure/messaging/TransactionDeletionOutboxAdapter.java` → `backend/src/main/java/kakeibo/contexts/ledger/transaction/infrastructure/messaging/OutboxTransactionEvents.java`
- Delete: `backend/src/main/java/kakeibo/contexts/ledger/transaction/application/port/CanonicalTransactionPort.java`
- Delete: `backend/src/main/java/kakeibo/contexts/ledger/transaction/application/port/TransactionAccountPort.java`
- Delete: `backend/src/main/java/kakeibo/contexts/ledger/transaction/application/port/TransactionCategoryPort.java`
- Delete after mapping migration: `backend/src/main/java/kakeibo/contexts/ledger/transaction/domain/ReadTransactionType.java`
- Delete after mapping migration: `backend/src/main/java/kakeibo/contexts/ledger/transaction/infrastructure/persistence/TransactionType.java`
- Rename test: `backend/src/test/java/kakeibo/contexts/ledger/transaction/application/CanonicalTransactionApplicationServiceTest.java` → `backend/src/test/java/kakeibo/contexts/ledger/transaction/application/TransactionCommandServiceTest.java`
- Rename test: `backend/src/test/java/kakeibo/contexts/ledger/transaction/application/ListTransactionsQueryHandlerTest.java` → `backend/src/test/java/kakeibo/contexts/ledger/transaction/application/TransactionQueryServiceTest.java`
- Rename test: `backend/src/test/java/kakeibo/contexts/ledger/transaction/infrastructure/external/PersistenceCanonicalTransactionAdapterTest.java` → `backend/src/test/java/kakeibo/contexts/ledger/transaction/infrastructure/persistence/JpaTransactionRepositoryTest.java`

**Interfaces:**
- Consumes: Domain types from Task 2 and account/category repositories from Task 1.
- Produces: Stable Ledger `TransactionCommands`, `TransactionCommandService`, aggregate repositories, and direct read projections used by API/import/receipt/reporting callers.

- [ ] **Step 1: Change transaction tests to the new public boundary**

Use this exact boundary:

```java
public interface TransactionCommands {
  TransactionCommandResult recordEntry(RecordEntryCommand command);
  TransactionCommandResult recordTransfer(RecordTransferCommand command);
  TransactionCommandResult updateEntry(UpdateEntryCommand command);
  void deleteEntry(DeleteEntryCommand command);
  UUID recordImportedTransaction(RecordImportedTransactionCommand command);
}
```

Define imported transaction data with Ledger vocabulary:

```java
public record RecordImportedTransactionCommand(
    UUID userId,
    UUID accountId,
    UUID categoryId,
    TransactionType type,
    Money money,
    LocalDate transactionDate,
    String counterpartyName,
    String note,
    PostingStatus postingStatus,
    boolean userEdited,
    String idempotencyKey,
    OffsetDateTime acceptedAt,
    TransactionSource source) {}

public record TransactionSource(
    String sourceType,
    String provider,
    String providerAccountRef,
    String providerTransactionId,
    String providerPendingId,
    UUID importSessionId,
    String sourceFileHash,
    String sourceRowHash,
    String dedupeKey,
    String rawPayloadJson,
    OffsetDateTime firstSeenAt,
    OffsetDateTime lastSeenAt) {}
```

- [ ] **Step 2: Run focused tests and verify they fail on missing renamed types**

```bash
cd backend
./gradlew test --tests '*TransactionCommandServiceTest' --tests '*TransactionQueryServiceTest' --tests '*JpaTransactionRepositoryTest'
```

Expected: test compilation fails because the new command/query/repository types are absent.

- [ ] **Step 3: Map JPA entities to the domain aggregate**

Implement `JpaTransactionRepository` with only aggregate persistence operations:

```java
public interface TransactionRepository {
  Transaction save(Transaction transaction);
  Optional<Transaction> findActive(UUID userId, UUID transactionId);
  Optional<Transaction> findByIdempotencyKey(UUID userId, String idempotencyKey);
}
```

Move source metadata persistence to `TransactionSourceRepository`. Keep `TransactionJpaRepository`
as the Spring Data interface. Do not move duplicate queries, command logging, balance updates, or
outbox publishing into `TransactionRepository`.

- [ ] **Step 4: Implement same-level orchestration in `TransactionCommandService`**

The service workflow must read as:

```java
Transaction current = transactions.findActive(command.userId(), command.transactionId())
    .orElseThrow(() -> new NotFoundException("Transaction not found"));
WalletAccount account = accounts.requireOwned(command.userId(),
    command.accountId() == null ? current.accountId() : command.accountId());
UUID categoryId = command.categoryId() == null ? current.categoryId() : command.categoryId();
UUID toAccountId = command.entryType() == TransactionType.TRANSFER
    ? (command.toAccountId() == null ? current.toAccountId() : command.toAccountId())
    : null;
Category category = categoryId == null
    ? null
    : categories.findOwned(command.userId(), categoryId)
        .orElseThrow(() -> new NotFoundException("Category not found"));
OffsetDateTime now = OffsetDateTime.now(clock);
Transaction updated = current.update(
    account.id(), toAccountId, category == null ? null : category.id(),
    command.entryType() == null ? current.type() : command.entryType(),
    command.amount(), command.currency(), command.txnDate(),
    command.note(), now);
transactions.save(updated);
balances.apply(current.balanceImpact().reverse(), now);
balances.apply(updated.balanceImpact(), now);
commandLog.record(command.userId(), command.commandKey(), updated.id(), now);
```

Use injected `Clock` and the platform UUID generator instead of direct `OffsetDateTime.now()` and
third-party UUID calls. Call `TransactionEvents.append` only for the existing
deletion integration event.

- [ ] **Step 5: Replace the query handler and read adapter names**

`TransactionQueryService.list(ListTransactionsQuery)` delegates to
`TransactionQueryRepository.search` and returns the existing `PageResult<TransactionReadItem>`.
Keep direct projection reads and read-your-writes behavior.

Add `expenseTotalsByCategory(UUID userId, LocalDate from, LocalDate to)` to
`TransactionQueryRepository`. Inject that contract directly into `BudgetQueryService`, then remove
the transitional budget spending port and adapter.

- [ ] **Step 6: Remove same-Ledger forwarding ports**

Inject `AccountRepository` and `CategoryRepository` into the command service. Keep
`TransactionCommandLog`, `AccountBalanceUpdater`, and `TransactionEvents` because current separate
tables/side effects prove independent responsibilities. Delete `CanonicalTransactionPort`,
`TransactionAccountPort`, and `TransactionCategoryPort` after callers compile against the new
contracts.

Use these narrow side-effect contracts:

```java
public interface AccountBalanceUpdater {
  void apply(BalanceImpact impact, OffsetDateTime updatedAt);
}

public interface TransactionEvents {
  void append(TransactionDeletedV1 event);
}
```

- [ ] **Step 7: Run transaction unit and persistence tests**

```bash
cd backend
./gradlew spotlessApply
./gradlew test --tests 'kakeibo.contexts.ledger.transaction.*' --tests 'kakeibo.contexts.ledger.account.*'
```

Expected: all selected tests pass, including idempotent replay, balance reversal, transfer, source
metadata, deletion outbox, and projection reads.

- [ ] **Step 8: Commit the transaction boundary replacement**

```bash
git add backend/src/main/java/kakeibo/contexts/ledger backend/src/test/java/kakeibo/contexts/ledger
git commit -m "refactor(transaction): replace canonical write boundary"
```

### Task 4: Migrate Ledger callers and preserve API/error contracts

**Files:**
- Modify: `backend/src/main/java/kakeibo/api/controller/TransactionController.java`
- Modify: `backend/src/main/java/kakeibo/contexts/ledger/account/application/AccountCommandService.java`
- Modify: `backend/src/main/java/kakeibo/contexts/imports/infrastructure/external/ImportCommitProcessor.java`
- Modify: `backend/src/main/java/kakeibo/contexts/imports/mail/application/MailImportCandidateService.java`
- Delete: `backend/src/main/java/kakeibo/contexts/imports/mail/application/port/MailTransactionCreationPort.java`
- Delete: `backend/src/main/java/kakeibo/contexts/imports/mail/application/port/MailTransactionCreationRequest.java`
- Delete: `backend/src/main/java/kakeibo/contexts/imports/mail/infrastructure/external/LedgerMailTransactionCreationAdapter.java`
- Modify: `backend/src/main/java/kakeibo/contexts/receipt/application/workflow/ConfirmDraftUseCase.java`
- Modify: `backend/src/main/java/kakeibo/api/controller/GlobalExceptionHandler.java`
- Modify test: `backend/src/test/java/kakeibo/api/contract/ApiEndpointContractTest.java`
- Modify test: `backend/src/test/java/kakeibo/api/contract/GlobalErrorContractTest.java`
- Modify test: `backend/src/test/java/kakeibo/contexts/imports/mail/application/MailImportCandidateLedgerIntegrationTest.java`
- Modify test: `backend/src/test/java/kakeibo/contexts/imports/mail/MailImportEndToEndIntegrationTest.java`

**Interfaces:**
- Consumes: `TransactionCommands` from Task 3.
- Produces: All manual, account adjustment, statement import, mail import, and receipt flows calling Ledger through business-intent commands.

- [ ] **Step 1: Update integration tests to assert caller-owned workflow and Ledger-owned intent**

Replace mocks of `MailTransactionCreationPort.create` with:

```java
ArgumentCaptor<RecordImportedTransactionCommand> commandCaptor =
    ArgumentCaptor.forClass(RecordImportedTransactionCommand.class);
verify(transactionCommands).recordImportedTransaction(commandCaptor.capture());
assertThat(commandCaptor.getValue().source().sourceType()).isEqualTo("mail");
assertThat(commandCaptor.getValue().source().provider()).isEqualTo("mercari");
```

Keep receipt confirmation assertions on Receipt state transition plus the resulting transaction ID;
do not add `confirmReceiptTransaction` to Ledger.

- [ ] **Step 2: Run caller tests and verify compilation fails on old contracts**

```bash
cd backend
./gradlew test --tests '*ApiEndpointContractTest' --tests '*GlobalErrorContractTest' --tests '*MailImportCandidate*' --tests '*MailImportEndToEndIntegrationTest'
```

Expected: compilation fails until callers use `TransactionCommands` and renamed services.

- [ ] **Step 3: Map each caller to `recordImportedTransaction`**

Statement Import, Mail Import, and Receipt retain their own preview/review/confirm workflows. At the
Ledger boundary they map to `RecordImportedTransactionCommand` with source types `pdf`, `mail`, and
`receipt`, preserving current provider/dedupe/source metadata values.

- [ ] **Step 4: Keep optional side effects conditional**

Manual record/update/delete retains command replay because the HTTP mutation contract uses command
keys. Imported writes retain source idempotency when supplied. Only transaction deletion appends
the existing deletion event. Balance changes run only for transaction types with a non-zero
`BalanceImpact`.

- [ ] **Step 5: Preserve stable error responses**

Translate new domain exceptions through `GlobalExceptionHandler` to the same status/code currently
covered by `GlobalErrorContractTest`. Do not expose exception messages as frontend branching keys.

- [ ] **Step 6: Run API and cross-context transaction tests**

```bash
cd backend
./gradlew spotlessApply
./gradlew test --tests 'kakeibo.api.contract.*' --tests 'kakeibo.api.controller.*Transaction*' --tests '*MailImportCandidate*' --tests '*MailImportEndToEndIntegrationTest' --tests '*Receipt*'
```

Expected: endpoint/error contracts and cross-context transaction creation behavior pass unchanged.

- [ ] **Step 7: Commit the caller migration**

```bash
git add backend/src/main/java/kakeibo/api backend/src/main/java/kakeibo/contexts backend/src/test/java/kakeibo
git commit -m "refactor(backend): migrate transaction command callers"
```

## Phase 2: Workflow and Read-Side Contexts

### Task 5: Organize Identity by auth, profile, and password-reset features

**Files:**
- Rename: `backend/src/main/java/kakeibo/contexts/identity/application/AuthService.java` → `backend/src/main/java/kakeibo/contexts/identity/auth/application/AuthCommandService.java`
- Delete after merge: `backend/src/main/java/kakeibo/contexts/identity/application/AuthApplicationService.java`
- Move: `backend/src/main/java/kakeibo/contexts/identity/application/RefreshTokenRotationService.java` → `backend/src/main/java/kakeibo/contexts/identity/auth/application/RefreshTokenRotationService.java`
- Move: `backend/src/main/java/kakeibo/contexts/identity/application/AuthRateLimiter.java` → `backend/src/main/java/kakeibo/contexts/identity/auth/application/AuthRateLimiter.java`
- Move: `backend/src/main/java/kakeibo/contexts/identity/application/RefreshTokenHasher.java` → `backend/src/main/java/kakeibo/contexts/identity/auth/application/RefreshTokenHasher.java`
- Rename: `backend/src/main/java/kakeibo/contexts/identity/application/IdentityHealthApplicationService.java` → `backend/src/main/java/kakeibo/contexts/identity/profile/application/IdentityHealthQueryService.java`
- Create: `backend/src/main/java/kakeibo/contexts/identity/auth/domain/RefreshTokenFamily.java`
- Create: `backend/src/main/java/kakeibo/contexts/identity/user/domain/IdentityUser.java`
- Create: `backend/src/main/java/kakeibo/contexts/identity/user/domain/IdentityUserRepository.java`
- Create: `backend/src/main/java/kakeibo/contexts/identity/user/application/IdentityUserDirectory.java`
- Delete after contract split: `backend/src/main/java/kakeibo/contexts/identity/application/port/IdentityUserAccessPort.java`
- Rename: `backend/src/main/java/kakeibo/contexts/identity/application/UserProfileApplicationService.java` → `backend/src/main/java/kakeibo/contexts/identity/profile/application/ProfileCommandService.java`
- Create: `backend/src/main/java/kakeibo/contexts/identity/profile/application/ProfileQueryService.java`
- Create: `backend/src/main/java/kakeibo/contexts/identity/passwordreset/application/PasswordResetCommandService.java`
- Move: `backend/src/main/java/kakeibo/contexts/identity/infrastructure/persistence/UserEntity.java` → `backend/src/main/java/kakeibo/contexts/identity/user/infrastructure/persistence/UserEntity.java`
- Rename: `backend/src/main/java/kakeibo/contexts/identity/infrastructure/persistence/UserRepository.java` → `backend/src/main/java/kakeibo/contexts/identity/user/infrastructure/persistence/UserJpaRepository.java`
- Move `AuthSecurityEventEntity.java`, `AuthSecurityEventRepository.java`, `RefreshRotationRequestEntity.java`, `RefreshRotationRequestRepository.java`, `RefreshTokenEntity.java`, `RefreshTokenRepository.java`, `RefreshTokenFamilyEntity.java`, and `RefreshTokenFamilyRepository.java` from `backend/src/main/java/kakeibo/contexts/identity/infrastructure/persistence/` to `backend/src/main/java/kakeibo/contexts/identity/auth/infrastructure/persistence/`; rename Spring Data interfaces with the `JpaRepository` suffix.
- Move `PasswordResetTokenEntity.java` and `PasswordResetTokenRepository.java` from `backend/src/main/java/kakeibo/contexts/identity/infrastructure/persistence/` to `backend/src/main/java/kakeibo/contexts/identity/passwordreset/infrastructure/persistence/`; rename the Spring Data interface to `PasswordResetTokenJpaRepository`.
- Rename: `backend/src/main/java/kakeibo/contexts/identity/infrastructure/external/PersistenceIdentityUserAdapter.java` → `backend/src/main/java/kakeibo/contexts/identity/user/infrastructure/persistence/JpaIdentityUserRepository.java`
- Rename: `backend/src/main/java/kakeibo/contexts/identity/infrastructure/external/PersistenceRefreshTokenStoreAdapter.java` → `backend/src/main/java/kakeibo/contexts/identity/auth/infrastructure/persistence/JpaRefreshTokenRepository.java`
- Rename: `backend/src/main/java/kakeibo/contexts/identity/infrastructure/external/PersistencePasswordResetTokenStoreAdapter.java` → `backend/src/main/java/kakeibo/contexts/identity/passwordreset/infrastructure/persistence/JpaPasswordResetTokenRepository.java`
- Rename: `backend/src/main/java/kakeibo/contexts/identity/application/port/PasswordHashingPort.java` → `backend/src/main/java/kakeibo/contexts/identity/auth/application/PasswordHasher.java`
- Rename: `backend/src/main/java/kakeibo/contexts/identity/infrastructure/external/SpringSecurityPasswordHashingAdapter.java` → `backend/src/main/java/kakeibo/contexts/identity/auth/infrastructure/SpringSecurityPasswordHasher.java`
- Modify: `backend/src/main/java/kakeibo/api/controller/AuthController.java`
- Modify: `backend/src/main/java/kakeibo/api/controller/BffAuthController.java`
- Rename test: `backend/src/test/java/kakeibo/contexts/identity/application/AuthServiceTest.java` → `backend/src/test/java/kakeibo/contexts/identity/auth/application/AuthCommandServiceTest.java`
- Move tests under `backend/src/test/java/kakeibo/contexts/identity/` to mirror production feature packages.

**Interfaces:**
- Consumes: Existing auth commands/results and default-category cross-context contract.
- Produces: `AuthCommandService`, `ProfileCommandService`, `ProfileQueryService`, `PasswordResetCommandService`, and domain-owned refresh-family transitions.

- [ ] **Step 1: Change tests to target feature-local services**

Keep register/login/google/refresh/logout in `AuthCommandService`, move forgot/reset password into
`PasswordResetCommandService`, and split profile `me` from profile mutations. Assert the existing
result records and token expiry values remain identical.

- [ ] **Step 2: Run Identity tests and confirm renamed types are absent**

```bash
cd backend
./gradlew test --tests 'kakeibo.contexts.identity.*' --tests 'kakeibo.api.controller.*Auth*'
```

Expected: test compilation fails on the new feature-local service packages.

- [ ] **Step 3: Remove the forwarding auth façade**

Move command/result records from `AuthApplicationService` to `AuthCommandService` or
`PasswordResetCommandService`, then delete `AuthApplicationService`. Controllers inject the owning
service directly.

- [ ] **Step 4: Move refresh-family transition rules into the domain type**

`RefreshTokenFamily` owns generation, replay/revocation eligibility, idle/absolute expiry, and
state transition decisions. `RefreshTokenRotationService` keeps locking, persistence, token issue,
cipher, metrics, and transaction orchestration.

- [ ] **Step 5: Rename persistence and technology contracts by responsibility**

Use `JpaIdentityUserRepository`, `JpaRefreshTokenRepository`, and
`JpaPasswordResetTokenRepository` for persistence implementations and keep `PasswordHasher` as a
third-party security boundary. `JpaIdentityUserRepository` implements the internal
`IdentityUserRepository`; `IdentityUserDirectory` exposes only read operations to other contexts.
Preserve entity/table names and concurrency locking queries.

- [ ] **Step 6: Run Identity, security, and auth controller tests**

```bash
cd backend
./gradlew spotlessApply
./gradlew test --tests 'kakeibo.contexts.identity.*' --tests 'kakeibo.platform.security.*' --tests 'kakeibo.api.controller.*Auth*'
```

Expected: registration, login, Google login, rotation replay, logout, reset, concurrency, and API
tests pass.

- [ ] **Step 7: Commit Identity feature organization**

```bash
git add backend/src/main/java/kakeibo/contexts/identity backend/src/main/java/kakeibo/api/controller backend/src/test/java/kakeibo/contexts/identity backend/src/test/java/kakeibo/api/controller
git commit -m "refactor(identity): organize auth and profile workflows"
```

### Task 6: Replace Statement Import forwarding and PDF utility structures

**Files:**
- Move `EncryptedPdfException.java`, `ParseFailureException.java`, `ParseOptions.java`, `ParseResult.java`, `ParseStats.java`, `ParseWarning.java`, `ParsedTransaction.java`, `StatementMetadata.java`, and `UnsupportedFormatException.java` from `backend/src/main/java/kakeibo/contexts/imports/` to `backend/src/main/java/kakeibo/contexts/imports/statement/domain/`
- Rename: `backend/src/main/java/kakeibo/contexts/imports/application/TransactionImportApplicationService.java` → `backend/src/main/java/kakeibo/contexts/imports/statement/application/StatementImportCommandService.java`
- Create: `backend/src/main/java/kakeibo/contexts/imports/statement/application/StatementImportQueryService.java`
- Move: `backend/src/main/java/kakeibo/contexts/imports/infrastructure/external/ImportCommitProcessor.java` → `backend/src/main/java/kakeibo/contexts/imports/statement/application/StatementImportCommitter.java`
- Move: `backend/src/main/java/kakeibo/contexts/imports/infrastructure/external/ImportSessionMapper.java` → `backend/src/main/java/kakeibo/contexts/imports/statement/infrastructure/persistence/StatementImportMapper.java`
- Replace: `backend/src/main/java/kakeibo/contexts/imports/MobilePdfUtils.java` with `backend/src/main/java/kakeibo/contexts/imports/statement/infrastructure/pdf/PdfStatementParser.java`
- Delete: `backend/src/main/java/kakeibo/contexts/imports/application/port/ImportWorkflowPort.java`
- Delete after workflow merge: `backend/src/main/java/kakeibo/contexts/imports/infrastructure/external/TransactionImportService.java`
- Move: `backend/src/main/java/kakeibo/contexts/imports/persistence/TransactionImportSessionEntity.java` → `backend/src/main/java/kakeibo/contexts/imports/statement/infrastructure/persistence/TransactionImportSessionEntity.java`
- Rename: `backend/src/main/java/kakeibo/contexts/imports/persistence/TransactionImportSessionRepository.java` → `backend/src/main/java/kakeibo/contexts/imports/statement/infrastructure/persistence/TransactionImportSessionJpaRepository.java`
- Modify: `backend/src/main/java/kakeibo/api/controller/TransactionImportController.java`
- Rename test: `backend/src/test/java/kakeibo/contexts/imports/MobilePdfUtilsTest.java` → `backend/src/test/java/kakeibo/contexts/imports/statement/infrastructure/pdf/PdfStatementParserTest.java`
- Create test: `backend/src/test/java/kakeibo/contexts/imports/statement/application/StatementImportCommandServiceTest.java`
- Create test: `backend/src/test/java/kakeibo/contexts/imports/statement/application/StatementImportQueryServiceTest.java`

**Interfaces:**
- Consumes: `TransactionCommands.recordImportedTransaction`, Identity user lookup, Account and Category Ledger contracts.
- Produces: Direct Statement Import command/query services and a capability-named PDF parser with no forwarding port.

- [ ] **Step 1: Rename parser and service tests first**

Keep all existing Suica/PDF limits, encrypted-file, profile selection, warning, preview, commit,
dedupe, and history assertions. Make tests import `PdfStatementParser`,
`StatementImportCommandService`, and `StatementImportQueryService`.

- [ ] **Step 2: Run focused tests and verify compilation fails**

```bash
cd backend
./gradlew test --tests 'kakeibo.contexts.imports.statement.*'
```

Expected: test compilation fails because the statement feature packages are not implemented.

- [ ] **Step 3: Move the parsing model and rename the parser by capability**

Keep `PdfStatementParser.parse(InputStream, String, ParseOptions)` as the public parser API. Keep
profile parsers private until another caller or independent lifecycle justifies extraction.

- [ ] **Step 4: Merge the forwarding workflow into command/query services**

Move preview/commit to `StatementImportCommandService`; move history/historyDetail to
`StatementImportQueryService`. Delete `ImportWorkflowPort` and `TransactionImportService` after
controllers call the new services directly.

- [ ] **Step 5: Keep persistence representation inside infrastructure**

`StatementImportMapper` maps application/domain results to `TransactionImportSessionEntity`.
Application services do not expose or import that entity. Commit maps each accepted row to
`RecordImportedTransactionCommand`.

- [ ] **Step 6: Run statement import and API tests**

```bash
cd backend
./gradlew spotlessApply
./gradlew test --tests 'kakeibo.contexts.imports.statement.*' --tests 'kakeibo.api.controller.*Import*'
```

Expected: parser, preview, commit, dedupe, history, and controller tests pass.

- [ ] **Step 7: Commit Statement Import organization**

```bash
git add backend/src/main/java/kakeibo/contexts/imports backend/src/main/java/kakeibo/api/controller/TransactionImportController.java backend/src/test/java/kakeibo/contexts/imports
git commit -m "refactor(imports): organize statement import workflow"
```

### Task 7: Refactor Mail Import command, query, processing, and persistence naming

**Files:**
- Rename: `backend/src/main/java/kakeibo/contexts/imports/mail/application/MailImportConnectionService.java` → `backend/src/main/java/kakeibo/contexts/imports/mail/application/MailConnectionCommandService.java`
- Rename: `backend/src/main/java/kakeibo/contexts/imports/mail/application/MailImportCandidateService.java` → `backend/src/main/java/kakeibo/contexts/imports/mail/application/MailCandidateCommandService.java`
- Rename: `backend/src/main/java/kakeibo/contexts/imports/mail/application/MailImportRunService.java` → `backend/src/main/java/kakeibo/contexts/imports/mail/application/MailRunCommandService.java`
- Keep: `backend/src/main/java/kakeibo/contexts/imports/mail/application/MailImportQueryService.java`
- Rename: `backend/src/main/java/kakeibo/contexts/imports/mail/application/ProcessMailImportRunUseCase.java` → `backend/src/main/java/kakeibo/contexts/imports/mail/application/MailImportRunProcessor.java`
- Create: `backend/src/main/java/kakeibo/contexts/imports/mail/application/MailMessageProcessor.java`
- Rename: `backend/src/main/java/kakeibo/contexts/imports/mail/application/port/MailImportConnectionStore.java` → `backend/src/main/java/kakeibo/contexts/imports/mail/application/MailConnectionRepository.java`
- Create: `backend/src/main/java/kakeibo/contexts/imports/mail/application/MailVerificationRepository.java`
- Merge: `backend/src/main/java/kakeibo/contexts/imports/mail/application/port/MailImportRunCreationStore.java` and `backend/src/main/java/kakeibo/contexts/imports/mail/application/port/MailImportRunStore.java` → `backend/src/main/java/kakeibo/contexts/imports/mail/application/MailRunRepository.java`
- Rename: `backend/src/main/java/kakeibo/contexts/imports/mail/application/port/MailImportRunReadStore.java` → `backend/src/main/java/kakeibo/contexts/imports/mail/application/MailRunQueryRepository.java`
- Rename: `backend/src/main/java/kakeibo/contexts/imports/mail/application/port/MailImportRunItemStore.java` → `backend/src/main/java/kakeibo/contexts/imports/mail/application/MailRunItemRepository.java`
- Rename: `backend/src/main/java/kakeibo/contexts/imports/mail/application/port/MailImportCandidateReviewStore.java` → `backend/src/main/java/kakeibo/contexts/imports/mail/application/MailCandidateRepository.java`
- Create: `backend/src/main/java/kakeibo/contexts/imports/mail/application/MailCandidateQueryRepository.java`
- Rename: `backend/src/main/java/kakeibo/contexts/imports/mail/infrastructure/persistence/JpaMailImportConnectionStore.java` → `backend/src/main/java/kakeibo/contexts/imports/mail/infrastructure/persistence/JpaMailConnectionRepository.java`
- Merge: `backend/src/main/java/kakeibo/contexts/imports/mail/infrastructure/persistence/JpaMailImportRunCreationStore.java` and `backend/src/main/java/kakeibo/contexts/imports/mail/infrastructure/persistence/JpaMailImportRunStore.java` → `backend/src/main/java/kakeibo/contexts/imports/mail/infrastructure/persistence/JpaMailRunRepository.java`
- Rename: `backend/src/main/java/kakeibo/contexts/imports/mail/infrastructure/persistence/JpaMailImportRunReadStore.java` → `backend/src/main/java/kakeibo/contexts/imports/mail/infrastructure/persistence/JpaMailRunQueryRepository.java`
- Rename: `backend/src/main/java/kakeibo/contexts/imports/mail/infrastructure/persistence/JpaMailImportRunItemStore.java` → `backend/src/main/java/kakeibo/contexts/imports/mail/infrastructure/persistence/JpaMailRunItemRepository.java`
- Rename: `backend/src/main/java/kakeibo/contexts/imports/mail/infrastructure/persistence/JpaMailImportCandidateStore.java` → `backend/src/main/java/kakeibo/contexts/imports/mail/infrastructure/persistence/JpaMailCandidateRepository.java`
- Create: `backend/src/main/java/kakeibo/contexts/imports/mail/infrastructure/persistence/JpaMailVerificationRepository.java`
- Create: `backend/src/main/java/kakeibo/contexts/imports/mail/infrastructure/persistence/JpaMailCandidateQueryRepository.java`
- Rename Spring Data interfaces `MailImportConnectionRepository`, `MailImportRunRepository`, `MailImportRunItemRepository`, `MailImportCandidateRepository`, `MailImportMessageRepository`, and `MailImportVerificationSessionRepository` in `backend/src/main/java/kakeibo/contexts/imports/mail/infrastructure/persistence/` to `MailConnectionJpaRepository`, `MailRunJpaRepository`, `MailRunItemJpaRepository`, `MailCandidateJpaRepository`, `MailMessageJpaRepository`, and `MailVerificationSessionJpaRepository`.
- Keep: `backend/src/main/java/kakeibo/contexts/imports/mail/application/port/EmailInboxPort.java`
- Keep: `backend/src/main/java/kakeibo/contexts/imports/mail/application/port/MailImportProvider.java`
- Keep: `backend/src/main/java/kakeibo/contexts/imports/mail/application/port/MailImportOutboxPort.java`
- Modify: `backend/src/main/java/kakeibo/api/controller/MailImportController.java`
- Modify: `backend/src/main/java/kakeibo/api/controller/MailImportBffController.java`
- Rename and update tests under `backend/src/test/java/kakeibo/contexts/imports/mail/application/`
- Modify: `backend/src/test/java/kakeibo/architecture/MailImportArchitectureTest.java`

**Interfaces:**
- Consumes: Ledger `TransactionCommands`, Gmail `EmailInboxPort`, provider boundary, Mail domain models, and current persistence queries.
- Produces: Cohesive Mail command/query services plus a run processor whose page/lease orchestration is separate from one-message provider processing.

- [ ] **Step 1: Rename service tests and add one-message processor tests**

Move current provider-selection assertions from `ProcessMailImportRunUseCaseTest` into
`MailMessageProcessorTest`. Keep run lease, pagination, retry, deadline, and partial-page assertions
in `MailImportRunProcessorTest`.

- [ ] **Step 2: Run Mail application tests and verify renamed types are absent**

```bash
cd backend
./gradlew test --tests 'kakeibo.contexts.imports.mail.application.*'
```

Expected: test compilation fails for renamed command services and processors.

- [ ] **Step 3: Extract only the independently testable message stage**

Implement:

```java
public final class MailMessageProcessor {
  public ProviderProcessingResult process(ExternalEmail email) {
    return providers.stream()
        .filter(provider -> provider.probe(email).supported())
        .findFirst()
        .map(provider -> provider.process(email))
        .orElseGet(UnsupportedMessageType::new);
  }
}
```

Keep lease renewal, Gmail batching, retry/backoff, deadline, page token, and run finalization in
`MailImportRunProcessor`. Do not create a separate class for each branch.

- [ ] **Step 4: Rename mutation/read services and persistence contracts**

Keep candidate state transitions in `MailCandidateCommandService` through
`MailCandidateRepository`; candidate projections use `MailCandidateQueryRepository`. Connection
state uses `MailConnectionRepository`; verification-session state uses
`MailVerificationRepository`. Run projection reads remain in `MailRunQueryRepository`.
Gmail/provider/outbox interfaces remain technology boundaries.

- [ ] **Step 5: Update controllers, consumers, jobs, and wiring**

Replace old service injections in Mail controllers, `MailImportRunConsumer`, retry dispatcher,
watchdog, retention job, and transaction-deleted consumer. Keep queue names, event payloads,
feature flags, and scheduling behavior unchanged.

- [ ] **Step 6: Run all Mail Import tests including architecture and E2E**

```bash
cd backend
./gradlew spotlessApply
./gradlew test --tests 'kakeibo.contexts.imports.mail.*' --tests 'kakeibo.api.controller.MailImport*' --tests 'kakeibo.architecture.MailImportArchitectureTest'
```

Expected: unit, persistence, maintenance, messaging, Gmail fixture, architecture, and E2E tests
pass. Live Gmail release-gate tests remain governed by their existing environment conditions.

- [ ] **Step 7: Commit Mail Import responsibility naming**

```bash
git add backend/src/main/java/kakeibo/contexts/imports/mail backend/src/main/java/kakeibo/api/controller backend/src/test/java/kakeibo/contexts/imports/mail backend/src/test/java/kakeibo/architecture/MailImportArchitectureTest.java
git commit -m "refactor(mail-import): align command query and processor boundaries"
```

### Task 8: Replace the Receipt façade and God support class with cohesive services

**Files:**
- Delete after migration: `backend/src/main/java/kakeibo/contexts/receipt/application/ReceiptOcrApplicationService.java`
- Create: `backend/src/main/java/kakeibo/contexts/receipt/application/ReceiptCommandService.java`
- Create: `backend/src/main/java/kakeibo/contexts/receipt/application/ReceiptQueryService.java`
- Rename: `backend/src/main/java/kakeibo/contexts/receipt/application/workflow/ProcessQueuedJobUseCase.java` → `backend/src/main/java/kakeibo/contexts/receipt/application/ReceiptJobProcessor.java`
- Create: `backend/src/main/java/kakeibo/contexts/receipt/application/ReceiptMaintenanceService.java`
- Delete after decomposition: `backend/src/main/java/kakeibo/contexts/receipt/application/workflow/ReceiptOcrUseCaseSupport.java`
- Create: `backend/src/main/java/kakeibo/contexts/receipt/application/ReceiptResultMapper.java`
- Create: `backend/src/main/java/kakeibo/contexts/receipt/application/ReceiptAuditTrail.java`
- Create: `backend/src/main/java/kakeibo/contexts/receipt/application/ReceiptJsonCodec.java`
- Create: `backend/src/main/java/kakeibo/contexts/receipt/application/ReceiptCursorCodec.java`
- Rename: `backend/src/main/java/kakeibo/contexts/receipt/application/port/ReceiptSessionStore.java` → `backend/src/main/java/kakeibo/contexts/receipt/application/ReceiptSessionRepository.java`
- Rename: `backend/src/main/java/kakeibo/contexts/receipt/application/port/ReceiptJobStore.java` → `backend/src/main/java/kakeibo/contexts/receipt/application/ReceiptJobRepository.java`
- Rename: `backend/src/main/java/kakeibo/contexts/receipt/application/port/ReceiptDraftStore.java` → `backend/src/main/java/kakeibo/contexts/receipt/application/ReceiptDraftRepository.java`
- Rename: `backend/src/main/java/kakeibo/contexts/receipt/application/port/ReceiptConfirmationStore.java` → `backend/src/main/java/kakeibo/contexts/receipt/application/ReceiptConfirmationRepository.java`
- Rename: `backend/src/main/java/kakeibo/contexts/receipt/infrastructure/persistence/JpaReceiptSessionStore.java` → `backend/src/main/java/kakeibo/contexts/receipt/infrastructure/persistence/JpaReceiptSessionRepository.java`
- Rename: `backend/src/main/java/kakeibo/contexts/receipt/infrastructure/persistence/JpaReceiptJobStore.java` → `backend/src/main/java/kakeibo/contexts/receipt/infrastructure/persistence/JpaReceiptJobRepository.java`
- Rename: `backend/src/main/java/kakeibo/contexts/receipt/infrastructure/persistence/JpaReceiptDraftStore.java` → `backend/src/main/java/kakeibo/contexts/receipt/infrastructure/persistence/JpaReceiptDraftRepository.java`
- Rename: `backend/src/main/java/kakeibo/contexts/receipt/infrastructure/persistence/JpaReceiptConfirmationStore.java` → `backend/src/main/java/kakeibo/contexts/receipt/infrastructure/persistence/JpaReceiptConfirmationRepository.java`
- Move existing workflow command/query/result records into `ReceiptCommandService` and `ReceiptQueryService` ownership.
- Modify: `backend/src/main/java/kakeibo/api/controller/ReceiptOcrController.java`
- Modify: `backend/src/main/java/kakeibo/contexts/receipt/infrastructure/messaging/ReceiptOcrJobConsumer.java`
- Modify: `backend/src/main/java/kakeibo/contexts/receipt/infrastructure/maintenance/ReceiptOcrMaintenanceJob.java`
- Create test: `backend/src/test/java/kakeibo/contexts/receipt/application/ReceiptCommandServiceTest.java`
- Create test: `backend/src/test/java/kakeibo/contexts/receipt/application/ReceiptQueryServiceTest.java`
- Create test: `backend/src/test/java/kakeibo/contexts/receipt/application/ReceiptCursorCodecTest.java`
- Create test: `backend/src/test/java/kakeibo/contexts/receipt/application/ReceiptAuditTrailTest.java`

**Interfaces:**
- Consumes: Existing Receipt domain/store/technology contracts and Ledger `TransactionCommands`.
- Produces: Direct Receipt command/query entry points, job processor, maintenance service, and narrowly named reusable capabilities; no forwarding façade.

- [ ] **Step 1: Write focused tests for four cohesive Receipt owners**

Test `ReceiptCommandService` for register/upload/retry/update/confirm, `ReceiptQueryService` for
list/detail/draft/preview, `ReceiptJobProcessor` for queued processing, and
`ReceiptMaintenanceService` for cleanup/timeouts. Port the existing result-shape assertions without
changing API records.

- [ ] **Step 2: Add codec and audit tests before extracting support methods**

Representative tests:

```java
OffsetDateTime createdAt = OffsetDateTime.parse("2026-08-12T00:00:00Z");
UUID receiptId = UUID.fromString("00000000-0000-7000-8000-000000000010");
String cursor = codec.encode(createdAt, receiptId);
assertThat(codec.decode(cursor))
    .isEqualTo(new ReceiptCursorCodec.Cursor(createdAt, receiptId));

ReceiptDraft before = new ReceiptDraft();
before.setMerchantName("Old Store");
before.setTotal(new BigDecimal("1000"));
ReceiptDraft after = new ReceiptDraft();
after.setMerchantName("New Store");
after.setTotal(new BigDecimal("1200"));
assertThat(auditTrail.diff(before, after))
    .extracting(ReceiptAuditTrail.Change::field)
    .containsExactly("merchantName", "total");
```

- [ ] **Step 3: Run focused Receipt tests and verify new owners are absent**

```bash
cd backend
./gradlew test --tests 'kakeibo.contexts.receipt.application.*'
```

Expected: test compilation fails for the new services/capabilities.

- [ ] **Step 4: Move façade methods into command/query services**

Delete the twelve-dependency façade once controllers call `ReceiptCommandService` and
`ReceiptQueryService`, consumers call `ReceiptJobProcessor`, and scheduled jobs call
`ReceiptMaintenanceService`. Do not replace it with another façade.

- [ ] **Step 5: Decompose `ReceiptOcrUseCaseSupport` by proven responsibility**

Move projection mapping into `ReceiptResultMapper`, audit snapshot/correction logic into
`ReceiptAuditTrail`, JSON serialization into `ReceiptJsonCodec`, and cursor encoding into
`ReceiptCursorCodec`. Move validation/state-transition helpers into Receipt domain objects or the
owning command service. Keep one-off methods private.

Use these small immutable results at the reusable boundaries:

```java
public final class ReceiptCursorCodec {
  public record Cursor(OffsetDateTime createdAt, UUID id) {}
}

public final class ReceiptAuditTrail {
  public record Change(String field, String changeType, Object before, Object after) {}
}
```

- [ ] **Step 6: Preserve external technology adapters**

Keep interfaces for OCR, text parser, object storage, preview token, metrics, configuration, and
outbox. Rename only where the current name is historical or duplicates another interface; do not
collapse these technologies into Receipt application code.

- [ ] **Step 7: Run Receipt application, persistence, OCR, messaging, and API tests**

```bash
cd backend
./gradlew spotlessApply
./gradlew test --tests 'kakeibo.contexts.receipt.*' --tests 'kakeibo.api.controller.*Receipt*'
```

Expected: upload, OCR processing, review, confirmation, retry, preview, audit, persistence,
messaging, and maintenance tests pass.

- [ ] **Step 8: Commit Receipt responsibility decomposition**

```bash
git add backend/src/main/java/kakeibo/contexts/receipt backend/src/main/java/kakeibo/api/controller/ReceiptOcrController.java backend/src/test/java/kakeibo/contexts/receipt
git commit -m "refactor(receipt): replace facade with cohesive services"
```

### Task 9: Make Reporting an explicit projection-oriented read side

**Files:**
- Delete after migration: `backend/src/main/java/kakeibo/contexts/reporting/application/ReportingApplicationService.java`
- Rename: `backend/src/main/java/kakeibo/contexts/reporting/application/NetWorthQueryHandler.java` → `backend/src/main/java/kakeibo/contexts/reporting/application/NetWorthQueryService.java`
- Rename: `backend/src/main/java/kakeibo/contexts/reporting/application/CashflowRangeQueryHandler.java` → `backend/src/main/java/kakeibo/contexts/reporting/application/CashflowQueryService.java`
- Merge: `backend/src/main/java/kakeibo/contexts/reporting/application/CalendarMonthQueryHandler.java` and `backend/src/main/java/kakeibo/contexts/reporting/application/CalendarDayQueryHandler.java` → `backend/src/main/java/kakeibo/contexts/reporting/application/CalendarQueryService.java`
- Create: `backend/src/main/java/kakeibo/contexts/reporting/application/MonthlySummaryQueryService.java`
- Rename: `backend/src/main/java/kakeibo/contexts/reporting/application/MonthlyReportSnapshotApplicationService.java` → `backend/src/main/java/kakeibo/contexts/reporting/application/MonthlySnapshotCommandService.java`
- Rename: `backend/src/main/java/kakeibo/contexts/reporting/application/port/ReportingReadPort.java` → `backend/src/main/java/kakeibo/contexts/reporting/application/ReportingQueryRepository.java`
- Rename: `backend/src/main/java/kakeibo/contexts/reporting/application/port/ReportingCategoryPort.java` → `backend/src/main/java/kakeibo/contexts/reporting/application/ReportingCategoryQuery.java`
- Rename: `backend/src/main/java/kakeibo/contexts/reporting/application/port/MonthlySnapshotStorePort.java` → `backend/src/main/java/kakeibo/contexts/reporting/application/MonthlySnapshotRepository.java`
- Rename: `backend/src/main/java/kakeibo/contexts/reporting/infrastructure/external/LedgerReportingReadAdapter.java` → `backend/src/main/java/kakeibo/contexts/reporting/infrastructure/integration/LedgerReportingQueryRepository.java`
- Rename: `backend/src/main/java/kakeibo/contexts/reporting/infrastructure/external/LedgerReportingCategoryAdapter.java` → `backend/src/main/java/kakeibo/contexts/reporting/infrastructure/integration/LedgerReportingCategoryQuery.java`
- Rename: `backend/src/main/java/kakeibo/contexts/reporting/infrastructure/external/PersistenceMonthlySnapshotStoreAdapter.java` → `backend/src/main/java/kakeibo/contexts/reporting/infrastructure/persistence/JpaMonthlySnapshotRepository.java`
- Modify: `backend/src/main/java/kakeibo/api/controller/ReportingController.java`
- Rename/update tests under `backend/src/test/java/kakeibo/contexts/reporting/application/`

**Interfaces:**
- Consumes: Ledger transaction/category projections, Identity base currency lookup, FX conversion, and monthly snapshot persistence.
- Produces: Report-family query services and one snapshot mutation service with no aggregate hydration.

- [ ] **Step 1: Rename reporting tests around query services**

Keep existing net-worth, cashflow, monthly-summary, calendar-month, calendar-day, FX conversion, and
snapshot fallback assertions. Make controller tests inject report-family services instead of the
facade.

- [ ] **Step 2: Run Reporting tests and verify renamed types are absent**

```bash
cd backend
./gradlew test --tests 'kakeibo.contexts.reporting.*' --tests 'kakeibo.api.controller.*Reporting*'
```

Expected: test compilation fails on the new query service names.

- [ ] **Step 3: Replace handlers/facade with cohesive query services**

`CalendarQueryService` owns month/day calendar projections. `MonthlySummaryQueryService` owns
snapshot-first summary with read-model fallback. `NetWorthQueryService` and
`CashflowQueryService` own their existing projections. Remove `ReportingApplicationService` once
the controller calls these services directly.

- [ ] **Step 4: Rename read and snapshot persistence contracts**

Keep `ReportingQueryRepository` projection-oriented. Keep `MonthlySnapshotRepository` separate
because it owns persisted read-model lifecycle. `MonthlySnapshotCommandService` remains the write
entry point for rebuilds invoked after relevant transaction workflows.

- [ ] **Step 5: Run all Reporting tests**

```bash
cd backend
./gradlew spotlessApply
./gradlew test --tests 'kakeibo.contexts.reporting.*' --tests 'kakeibo.api.controller.*Reporting*'
```

Expected: all report projections and snapshot fallback tests pass.

- [ ] **Step 6: Commit Reporting read-side normalization**

```bash
git add backend/src/main/java/kakeibo/contexts/reporting backend/src/main/java/kakeibo/api/controller/ReportingController.java backend/src/test/java/kakeibo/contexts/reporting
git commit -m "refactor(reporting): expose projection query services"
```

## Phase 3: Cleanup and Enforcement

### Task 10: Enforce pragmatic layered dependencies and naming

**Files:**
- Modify: `backend/src/test/java/kakeibo/architecture/ArchitectureRulesTest.java`
- Modify: `backend/src/test/java/kakeibo/architecture/MailImportArchitectureTest.java`
- Create: `backend/src/test/java/kakeibo/architecture/NamingConventionTest.java`
- Modify: `backend/src/main/java/kakeibo/platform/config/AppConfig.java`
- Modify: `backend/src/test/java/kakeibo/platform/config/AppConfigJpaScanningTest.java`

**Interfaces:**
- Consumes: Final packages and class names from Tasks 1–9.
- Produces: Machine-enforced dependency rules plus review-only guidance for semantic judgments.

- [ ] **Step 1: Add architecture tests for the final package graph**

Add ArchUnit rules equivalent to:

```java
noClasses().that().resideInAPackage("kakeibo.contexts..domain..")
    .should().dependOnClassesThat()
    .resideInAnyPackage("org.springframework..", "jakarta.persistence..", "kakeibo.api..", "..infrastructure..");

noClasses().that().resideInAPackage("kakeibo.contexts.ledger..")
    .should().dependOnClassesThat()
    .resideInAnyPackage("kakeibo.contexts.receipt..", "kakeibo.contexts.imports..", "kakeibo.contexts.reporting..");
```

Add API-to-persistence and cross-context persistence prohibitions already present in the old suite.

- [ ] **Step 2: Add narrow naming enforcement**

`NamingConventionTest` rejects production classes whose simple names contain `Canonical` or end in
`ApplicationService`, `Utils`, `Helper`, or `Common`. Do not reject `Port`/`Adapter` globally because
technology boundaries remain valid.

- [ ] **Step 3: Run architecture tests and inspect every failure**

```bash
cd backend
./gradlew test --tests 'kakeibo.architecture.*' --tests 'kakeibo.platform.config.AppConfigJpaScanningTest'
```

Expected: failures list only stale imports, historical names, or scan packages that must be fixed;
no rule is weakened to accommodate an unintended dependency.

- [ ] **Step 4: Fix package scanning and remaining dependency violations**

Update entity/repository scanning for feature-local persistence packages. Remove stale application
port packages and historical adapters after verifying no external technology boundary needs them.

- [ ] **Step 5: Re-run architecture and Spring context tests**

```bash
cd backend
./gradlew spotlessApply
./gradlew test --tests 'kakeibo.architecture.*' --tests 'kakeibo.platform.config.*'
```

Expected: architecture and scanning tests pass.

- [ ] **Step 6: Commit executable architecture guardrails**

```bash
git add backend/src/main/java/kakeibo/platform backend/src/test/java/kakeibo/architecture backend/src/test/java/kakeibo/platform/config
git commit -m "test(architecture): enforce pragmatic layered boundaries"
```

### Task 11: Update canonical documentation and remove historical terminology

**Files:**
- Create: `docs/40_standards/backend/package-and-class-naming-policy.md`
- Modify: `docs/20_engineering/architecture/backend-modular-monolith-architecture.md`
- Modify: `docs/20_engineering/architecture/current-backend-architecture.md`
- Modify: `docs/20_engineering/backend/backend-package-and-context-map.md`
- Modify: `docs/20_engineering/backend/receipt-and-imports-technical-debt.md`
- Modify: `docs/20_engineering/api/receipt-ocr-api-and-processing.md`
- Modify: `docs/20_engineering/backend/receipt-ocr-saas-gap-priority.md`
- Modify: `docs/README.md`
- Keep unchanged as historical records: existing files under `docs/90_archive/superpowers/specs/` and `docs/90_archive/superpowers/plans/` other than this design and plan.

**Interfaces:**
- Consumes: Final code/package map and architecture tests.
- Produces: One canonical Vietnamese architecture/naming standard aligned with the implemented backend.

- [ ] **Step 1: Write the canonical naming policy from the approved design**

Document command/query naming, repository-only persistence responsibility, aggregate/value object
before policy, external adapter exception, conditional outbox/idempotency, utility naming, cohesion
review signals, and `TransactionCommands` Ledger-language rule.

- [ ] **Step 2: Replace Hexagonal target wording in canonical docs**

Describe the target as “pragmatic Layered DDD + CQRS”. Retain Hexagonal references only when
explaining historical decisions or a specific third-party adapter boundary. Update diagrams and
examples to use final class/package names.

- [ ] **Step 3: Verify canonical docs contain no stale public names**

Run:

```bash
rg -n "CanonicalTransaction|ApplicationService|Hexagonal boundaries|MobilePdfUtils" docs/20_engineering docs/40_standards docs/README.md
```

Expected: no stale class name or statement that Hexagonal is the backend target; any remaining
“Hexagonal” occurrence explicitly describes historical context rather than the current standard.

- [ ] **Step 4: Check Markdown diff and links**

```bash
git diff --check
rg -n "package-and-class-naming-policy" docs/README.md docs/20_engineering
```

Expected: clean whitespace and at least one canonical index link to the new policy.

- [ ] **Step 5: Commit canonical documentation**

```bash
git add docs/20_engineering docs/40_standards docs/README.md
git commit -m "docs(backend): align architecture and naming standards"
```

### Task 12: Full verification, cohesion audit, and pull-request preparation

**Files:**
- Modify only if verification finds a concrete defect: files already owned by Tasks 1–11.
- Review: `docs/90_archive/superpowers/specs/2026-08-11-backend-pragmatic-layered-ddd-cqrs-design.md`
- Review: `docs/90_archive/superpowers/plans/2026-08-11-backend-pragmatic-layered-ddd-cqrs.md`

**Interfaces:**
- Consumes: Complete refactor branch.
- Produces: Verified branch, clean review evidence, and draft PR material for issue #46.

- [ ] **Step 1: Scan for forbidden historical names and dependency leaks**

```bash
rg -n "Canonical|ApplicationService|class .*Utils|class .*Helper|interface .*StorePort|class Persistence.*Adapter" backend/src/main/java
rg -n "kakeibo\.contexts\..*\.infrastructure\.persistence" backend/src/main/java/kakeibo/contexts --glob '*.java'
```

Expected: the first scan returns only explicitly justified technology-boundary names, ideally no
matches; the second scan has no cross-context persistence import.

- [ ] **Step 2: Perform the manual cohesion audit**

For every production class with more than five constructor dependencies or more than four
substantial workflows, record whether dependencies share one reason-to-change. Split only when a
separate semantic owner and focused test boundary exist. Confirm no new façade merely forwards to
multiple unrelated services.

- [ ] **Step 3: Verify no schema migration was introduced**

```bash
git diff origin/master --name-only -- backend/src/main/resources/db/migration
```

Expected: no output.

- [ ] **Step 4: Run formatting checks**

```bash
cd backend
./gradlew spotlessApply
./gradlew spotlessCheck
```

Expected: both commands exit 0.

- [ ] **Step 5: Run the full backend test suite**

```bash
cd backend
./gradlew test
```

Expected: Gradle reports `BUILD SUCCESSFUL` with zero failed tests.

- [ ] **Step 6: Run the production build**

```bash
cd backend
./gradlew build
```

Expected: Gradle reports `BUILD SUCCESSFUL`.

- [ ] **Step 7: Verify the final Git diff**

```bash
git diff --check
git status --short
git diff --stat origin/master...HEAD
```

Expected: no whitespace errors; status contains only intentionally modified files if the final
format run created changes.

- [ ] **Step 8: Commit any final mechanical cleanup**

If Step 4 changed formatting or Step 2 found a concrete cohesion defect, stage only those reviewed
files and commit:

```bash
git add backend docs
git commit -m "refactor(backend): complete layered ddd migration"
```

If there are no final changes, do not create an empty commit.

- [ ] **Step 9: Prepare the draft pull request**

Use title:

```text
refactor(backend): adopt pragmatic layered DDD and CQRS
```

Use a body containing: issue #46, the three migration phases, preserved API/schema behavior,
focused and full test commands with actual results, no Flyway migration, and a reviewer checklist
for command/query naming, repository responsibility, cross-context language, conditional outbox,
and absence of class explosion.
