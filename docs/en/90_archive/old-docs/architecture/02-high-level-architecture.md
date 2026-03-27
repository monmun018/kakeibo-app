## 2. High-Level Architecture Overview

### 2.1 Current implementation (dev/staging)

```mermaid
flowchart LR
  FE["Next.js (App Router)"]
  API["Spring Boot 3 monolith<br/>packages: api/auth/ledger/reporting"]
  DB[("PostgreSQL + Flyway<br/>kakeibo schema")]
  OBS["Observability<br/>Actuator + Prometheus + JSON logs"]

  FE -->|REST/JSON| API
  API --> DB
  API --> OBS
```

- Frontend and backend are built and deployed independently; the UI calls the API via `NEXT_PUBLIC_API_BASE_URL`.
- Authentication is stateless JWT (HS signing) issued by the backend; access and refresh tokens share the same signing secret and expiry is configurable via env vars.
- Persistence is PostgreSQL with Flyway migrations; no cache/message broker is used yet.
- Observability is local to the app: Spring Boot Actuator exposes health/info/prometheus and Logback emits structured JSON to stdout.

### 2.2 Backend package breakdown (single module)

- `api`: REST controllers, DTOs, exception handling, request validation, and API security glue.
- `auth`: Registration/login/refresh/password reset and JWT utilities.
- `ledger`: Account/category/transaction domain logic.
- `reporting`: Monthly summary aggregation.
- `persistence`: JPA entities/repositories and Flyway migrations.
- `observability`: Logging/metrics defaults.
- `common`, `user`, `config`: shared helpers and application config.

### 2.3 External dependencies & environment

- Database: PostgreSQL (`DB_URL`, `DB_USER`, `DB_PASSWORD` env vars) with Flyway enabled; schema versions live in `backend/src/main/resources/db/migration`.
- Security: JWT secret and expirations provided via `JWT_SECRET`, `JWT_EXP_SECONDS`, `JWT_REFRESH_EXP_SECONDS`.
- No API gateway, CDN, object storage, queues, or Redis are wired yet; local dev runs everything from a single Spring Boot process.

### 2.4 Frontend interaction

- Next.js app handles authentication, dashboard, and CRUD pages; it relies on the backend for session state via JWT.
- API surface (examples):
  - `POST /auth/register`, `POST /auth/login`, `POST /auth/refresh`
  - `GET/POST/PATCH /accounts`, `/categories`, `/budgets`
  - `GET/POST/PATCH /transactions` (+ `POST /transactions/transfer`) with pagination/filters
  - `POST /transactions/import/pdf/preview`, `POST /transactions/import/pdf/commit`
  - `GET /reports/monthly-summary?month=YYYY-MM`

### 2.5 Future/cloud alignment

The original target (API Gateway + split services + notifications) remains an optional evolution path for production hardening. The baseline architecture stays monolith-first unless clear scaling/ownership constraints require extraction.

---
