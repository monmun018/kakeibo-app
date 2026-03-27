## 8. Communication Patterns

### 8.1 Synchronous – REST over HTTPS

* Current runtime: Frontend → Backend (single Spring Boot app).
* JWT is validated within backend security filters/services.
* Optional production topology: Frontend → API Gateway/WAF → Backend.
* Typical flows:

  * Login / Register.
  * Fetch and manipulate ledger data (transactions, accounts, categories, budgets).
  * Import preview/commit for PDF transactions.

### 8.2 Asynchronous – Events over SQS

* **Future example flows (not required for current runtime)**:

  * Auth module/event producer → ledger/reporting consumers:

    * `UserCreated` event → Main App creates `UserProfile`.
  * Main App → Notification worker:

    * `BudgetExceeded`, `MonthlySummaryReady`, etc.

(Exact event schemas, naming conventions, and retry policies will be in the Event Contract spec.)

---
