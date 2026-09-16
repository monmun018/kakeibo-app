# Task 9 SDD Implementation Report

## Summary of Changes
- Refactored `reporting` context into an explicit projection-oriented read side following CQRS pattern.
- Removed forwarding façade `ReportingApplicationService` and updated `ReportingController` to directly inject cohesive query services:
  - `MonthlySummaryQueryService`
  - `CalendarQueryService` (merged `CalendarMonthQueryHandler` and `CalendarDayQueryHandler`)
  - `NetWorthQueryService` (renamed from `NetWorthQueryHandler`)
  - `CashflowQueryService` (renamed from `CashflowRangeQueryHandler`)
- Renamed snapshot rebuild application service to `MonthlySnapshotCommandService`.
- Renamed read-side interfaces and infrastructure adapters to responsibility-specific names:
  - `ReportingReadPort` → `ReportingQueryRepository`
  - `ReportingCategoryPort` → `ReportingCategoryQuery`
  - `MonthlySnapshotStorePort` → `MonthlySnapshotRepository`
  - `LedgerReportingReadAdapter` → `LedgerReportingQueryRepository` (under `infrastructure/integration`)
  - `LedgerReportingCategoryAdapter` → `LedgerReportingCategoryQuery` (under `infrastructure/integration`)
  - `PersistenceMonthlySnapshotStoreAdapter` → `JpaMonthlySnapshotRepository` (under `infrastructure/persistence`)
- Updated caller services (`StatementImportCommitter`, `ReceiptCommandService`) and their corresponding unit tests to use `MonthlySnapshotCommandService`.
- Added Javadocs for public types and methods per repository guidelines.

## Verification Results
- `./gradlew compileTestJava`: PASSED
- `./gradlew test --tests 'kakeibo.contexts.reporting.*' --tests 'kakeibo.api.controller.*Reporting*' --tests 'kakeibo.architecture.*'`: PASSED (33 tests)
- `./gradlew spotlessCheck`: PASSED
- `git diff --check`: PASSED

## Commit Info
- Commit message: `refactor(reporting): expose projection query services`
