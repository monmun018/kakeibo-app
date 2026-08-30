# Task 5 Report: Ledger impact facts and Budget-owned threshold events

## Status

Completed and verified in `/home/mun/wp/kakeibo-notifications-110`. Implemented versioned Ledger budget impact integration event (`TransactionBudgetImpactChangedV1`) and outbox serialization (`OutboxTransactionEvents`), atomic emission in `TransactionCommandService` for manual create, imported create, update (with deterministic sorted unique union of old and new expense periods), and delete (preserving `TransactionDeletedV1`). Implemented Budget-owned threshold domain facts (`BudgetThresholdReachedV1`), outbox serialization (`OutboxBudgetThresholdEvents`), threshold evaluation logic (`BudgetThresholdEvaluator`), and domain-event message consumer (`BudgetImpactChangedConsumer`) validating `yyyy-MM` format and de-duplicating unique periods without any dependency on Notifications.

## Changes

- **Ledger Impact Event & Outbox Adapter:**
  - `TransactionBudgetImpactChangedV1`: Record representing version-1 budget impact fact (`eventId`, `transactionId`, `userId`, `affectedPeriods`, `occurredAt`) under routing key `ledger.budget-impact.changed.v1`, with nested `AffectedBudgetPeriodV1(categoryId, month)`.
  - `TransactionEvents`: Updated interface to declare `void append(TransactionBudgetImpactChangedV1 event)` alongside `void append(TransactionDeletedV1 event)`.
  - `OutboxTransactionEvents`: Implemented outbox serialization for `TransactionBudgetImpactChanged` events with `BUDGET_IMPACT_ROUTING_KEY = "ledger.budget-impact.changed.v1"`.
  - `TransactionCommandService`: Emits `TransactionBudgetImpactChangedV1` on manual/imported expense transaction recording, update (computes deterministic de-duplicated union of old and new expense periods sorted by `categoryId` then `month`), and soft deletion. Preserves existing `TransactionDeletedV1` event. Income, transfer, and uncategorized mutations emit no budget-impact fact.
- **Budget Threshold Events & Evaluator:**
  - `BudgetThresholdReachedV1`: Record representing version-1 threshold fact (`eventId`, `userId`, `budgetId`, `month`, `threshold`, `occurredAt`) under routing key `budget.threshold.reached.v1`.
  - `BudgetThresholdEvents`: Port interface declaring `void append(BudgetThresholdReachedV1 event)`.
  - `OutboxBudgetThresholdEvents`: Outbox adapter serializing `BudgetThresholdReached` facts to the durable outbox table under `budget.threshold.reached.v1`.
  - `BudgetThresholdEvaluator`: Application service querying `BudgetRepository` and `TransactionQueryRepository` expense totals. Evaluates 80% and 100% thresholds, emitting 80 at >=80%, and both 80 and 100 on jump to >=100%. Emits no events below 80%, on missing budget, or on zero budget amount. Repeated evaluations re-emit facts without owning deduplication.
  - `BudgetImpactChangedConsumer`: RabbitMQ listener consuming from the Budget domain events queue (`${app.domain-events.budget-queue}`) using `domainEventsRabbitListenerContainerFactory`. Deserializes `TransactionBudgetImpactChangedV1`, validates `userId`, non-null category IDs, and `yyyy-MM` format (`^\d{4}-(0[1-9]|1[0-2])$`), and invokes `BudgetThresholdEvaluator` for each unique period.
- **Architecture Assertions:**
  - `ArchitectureRulesTest`: Added `budget_does_not_depend_on_notifications` and `ledger_does_not_depend_on_notifications` rules asserting that neither Budget nor Ledger packages depend on `kakeibo.contexts.notifications..`.
- **Tests:**
  - `TransactionCommandServiceTest`: Verified manual create expense/income, transfer, update (expense category/month change, expense to income, income to income), delete expense (both deletion and budget impact events), delete income (deletion event only), imported expense, and uncategorized import.
  - `BudgetThresholdEvaluatorTest`: Verified 80% only, 80%+100% jump, below 80% (79.99%), missing budget, zero budget, and repeated runs re-emission.
  - `BudgetImpactChangedConsumerTest`: Verified valid message processing, de-duplication of periods, invalid month format rejection (`2026-8`, `2026-13`), null category ID rejection, null user ID rejection, and malformed JSON rejection.
  - `OutboxBudgetThresholdEventsTest`: Verified outbox payload serialization, routing key, aggregate ID, user ID, and timestamps.
  - `MailImportCandidateLedgerIntegrationTest`: Updated to filter outbox rows by deletion routing key and handle dual-method `TransactionEvents` interface.

## RED evidence

### 1. Ledger Event Tests RED Phase
Command:
```bash
./gradlew test --tests '*TransactionCommandServiceTest'
```
Output:
```text
/home/mun/wp/kakeibo-notifications-110/backend/src/test/java/kakeibo/contexts/ledger/transaction/application/TransactionCommandServiceTest.java:440: error: cannot find symbol
            new TransactionBudgetImpactChangedV1(
                ^
  symbol:   class TransactionBudgetImpactChangedV1
  location: class TransactionCommandServiceTest
12 errors
BUILD FAILED in 2s
```

### 2. Budget Context Tests RED Phase
Command:
```bash
./gradlew test --tests '*BudgetThresholdEvaluatorTest' --tests '*BudgetImpactChangedConsumerTest' --tests '*OutboxBudgetThresholdEventsTest'
```
Output:
```text
/home/mun/wp/kakeibo-notifications-110/backend/src/test/java/kakeibo/contexts/ledger/budget/application/BudgetThresholdEvaluatorTest.java:37: error: cannot find symbol
    private BudgetThresholdEvents events;
            ^
  symbol:   class BudgetThresholdEvents
  location: class BudgetThresholdEvaluatorTest
22 errors
BUILD FAILED in 3s
```

## GREEN verification

### 1. Focused Ledger, Budget, and Architecture Tests
Command:
```bash
./gradlew test --tests '*TransactionCommandServiceTest' --tests '*BudgetThresholdEvaluatorTest' --tests '*BudgetImpactChangedConsumerTest' --tests '*ArchitectureRulesTest'
```
Output:
```text
> Task :compileJava UP-TO-DATE
> Task :processResources UP-TO-DATE
> Task :classes UP-TO-DATE
> Task :compileTestJava
> Task :processTestResources UP-TO-DATE
> Task :testClasses
> Task :test

BUILD SUCCESSFUL in 7s
5 actionable tasks: 2 executed, 3 up-to-date
```

### 2. Full Backend Test Suite
Command:
```bash
./gradlew test
```
Output:
```text
> Task :compileJava UP-TO-DATE
> Task :processResources UP-TO-DATE
> Task :classes UP-TO-DATE
> Task :compileTestJava UP-TO-DATE
> Task :processTestResources UP-TO-DATE
> Task :testClasses UP-TO-DATE
> Task :test

BUILD SUCCESSFUL in 57s
5 actionable tasks: 1 executed, 4 up-to-date
```

### 3. Spotless Code Formatting & Check
Command:
```bash
./gradlew spotlessApply spotlessCheck
```
Output:
```text
> Task :spotlessJava
> Task :spotlessJavaApply
> Task :spotlessApply
> Task :spotlessJavaCheck
> Task :spotlessCheck

BUILD SUCCESSFUL in 545ms
3 actionable tasks: 3 executed
```

## Risks/Blockers

None. Task 5 acceptance criteria are fully satisfied. Ledger emits deterministic sorted unique affected periods for expense mutations while skipping non-expense mutations and preserving deletion facts. Budget owns threshold calculation (80 and 100) and emits threshold facts to the transactional outbox without any dependency on Notifications. Downstream Task 6 (Idempotent notification projection) can consume these facts directly.
