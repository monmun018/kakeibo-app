## 6. Main App (Ledger) Domain

### 6.1 Main Responsibilities

* **Accounts**

  * Cash, bank accounts, credit cards, e-wallets.

* **Categories**

  * Income/expense categories, optional hierarchical structure.

* **Transactions**

  * Income, expense, and internal transfers between accounts.

* **Budgets**

  * Budget settings by category and time period (e.g., monthly).
  * Alerts when spending exceeds defined threshold.

* **Recurring Transactions**

  * Rules for recurring income/expenses (e.g., monthly salary, rent).

* **Household Sharing**

  * Multiple users within the same household accessing shared data.
  * Role-based permissions (owner/admin/member/viewer).

* **Reports**

  * Monthly summaries, category breakdown, trends.

### 6.2 Data Perspective (High-Level)

* App DB contains (conceptual entities, no detailed schema here):

  * `UserProfile`
  * `Household` & `HouseholdMember`
  * `Account`
  * `Category`
  * `Transaction`
  * `Budget`
  * `RecurringTransaction`
  * `SavingsGoal` (optional/advanced)
  * `ImportHistory` (CSV import metadata)
* Each row is scoped by user or household (e.g., `household_id`) for multi-tenant.

(Detailed table structures, indexes, and JSON contracts will be defined in separate DB/API specs.)

### 6.3 Background Tasks & Future Async Options

Current runtime keeps most flows synchronous inside the monolith. Async/event-driven patterns are optional extensions:

1. **Notification-related**

   * When transactions or budgets change, generate events:

     * `BudgetExceededEvent`
     * `MonthlySummaryGeneratedEvent`
   * In future: publish to SQS and let a notification worker consume.

2. **File Import**

   * Current implementation supports PDF import preview/commit within backend APIs.
   * In future, heavier import flows can store files in S3 and create async jobs.
   * Parsing and transaction creation can run:

     * In the same service (background worker on ECS), or
     * In a Lambda triggered via SQS or S3 event.
   * Job results (success/failure) can be recorded in `ImportHistory`.

3. **Heavy Reports**

   * Long-running report generation can be offloaded:

     * Request triggers job creation and event → processed async.
     * User retrieves results later or via email link.

(Exact job/event schemas and retry policies are defined when async processing is introduced.)

---
