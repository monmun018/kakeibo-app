## 13. Repository Structure (current)

```text
kakeibo-app/
├── backend/                       # Spring Boot 3 monolith (single Gradle module)
│   ├── src/main/java/com/example/kakeibo/
│   │   ├── bootstrap/             # Spring Boot entrypoint
│   │   ├── api/                   # HTTP adapters (controller/contract/error)
│   │   ├── contexts/              # DDD bounded contexts
│   │   │   ├── identity/
│   │   │   ├── accounts/
│   │   │   ├── categories/
│   │   │   ├── transactions/
│   │   │   ├── budgets/
│   │   │   ├── reporting/
│   │   │   ├── imports/
│   │   │   └── receipt/
│   │   ├── sharedkernel/          # Shared domain primitives
│   │   └── platform/              # Config/security/observability/scheduling
│   └── src/main/resources/db/migration/ # Flyway migrations
├── frontend/                      # Next.js App Router client
├── docs/                          # Architecture and progress docs
│   └── architecture/              # ADRs and system overviews
├── infra/                         # IaC placeholder
└── frontendd/                     # Legacy static prototype (avoid editing)
```
