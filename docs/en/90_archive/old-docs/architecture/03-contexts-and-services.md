## 3. Bounded Contexts & Services

### 3.1 Bounded Contexts

- **Identity & Access**: Authentication, user accounts, ownership and roles (household sharing to be added).
- **Household Ledger (Kakeibo)**: Accounts, categories, transactions, budgets/recurring transactions.
- **Notification**: Email alerts and digests (not implemented in the current codebase).

Identity and Ledger contexts currently live inside one Spring Boot application, separated by package boundaries and deployed together.

### 3.2 Current runtime services (monolith)

| Component    | Tech Stack                    | Responsibilities                                                      | Notes |
| ------------ | ----------------------------- | --------------------------------------------------------------------- | ----- |
| Frontend     | Next.js, TypeScript, Tailwind | Auth flows, dashboard, CRUD for accounts/categories/transactions      | Hits backend via `NEXT_PUBLIC_API_BASE_URL`. |
| Backend API  | Spring Boot 3 (Java 21)       | JWT auth, account/category/transaction/budget CRUD, reporting, PDF import preview/commit | Single Gradle module; single process, no gateway/queues. |
| Database     | PostgreSQL + Flyway           | `users`, `accounts`, `categories`, `transactions`, `budgets`, import sessions | Defaults to local `jdbc:postgresql://localhost:5432/kakeibo`. |
| Observability| Actuator, Prometheus, Logback JSON | Health/info/prometheus endpoints; structured logs to stdout   | Dashboards/alerting not wired. |

### 3.3 Deferred/target services

- Notification worker (e.g., SQS + SES) for digests and alerts when needed.
- API Gateway/WAF/CDN layer for production hardening when moving to AWS edge-first setup.
- Cache or object storage (Redis/S3) once workload/features justify added complexity.

---
