## 1. Key Architectural Decisions

1. **Monolith-first backend**
   - Backend is a single Spring Boot application (single Gradle module).
   - Keep domain separation by packages (`auth`, `ledger`, `reporting`, `persistence`, `api`) inside one deployable unit.
   - Prioritize delivery speed and lower operational complexity for the current app scope.

2. **Single database first**
   - Use one PostgreSQL schema for all current backend domains.
   - Maintain clear ownership by table/package boundaries, not by separate databases.
   - Consider DB/service split only when scale, team ownership, or isolation needs are proven.

3. **Cloud-ready without premature platform complexity**
   - Current runtime can run as one backend process + PostgreSQL.
   - AWS components (API Gateway/WAF/SQS/SES/Redis) are optional and introduced only when needed.
   - Keep frontend as a separate Next.js app calling backend APIs via `NEXT_PUBLIC_API_BASE_URL`.

4. **Security by design**
   - JWT-based authentication (custom auth now; Cognito remains an option later).
   - Strict input validation and authorization in service layer.
   - Secrets via environment variables locally and Secrets Manager/Parameter Store in cloud environments.

5. **Observability and safe delivery**
   - Structured logs + Actuator + Prometheus metrics in the app.
   - CI/CD enforces build/test checks before deployment.
   - Define actionable alerts as production traffic grows.

---
