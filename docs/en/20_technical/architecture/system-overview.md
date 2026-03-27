# System Overview

## Purpose
- Provide the canonical high-level technical architecture of the project.

## Scope
- Runtime shape
- Core architectural decisions
- Main components and communication patterns
- Security, deployment, and observability at a summary level

## Current Runtime Model
- Frontend: Next.js App Router application
- Backend: Spring Boot monolith
- Database: PostgreSQL with Flyway
- Observability: Actuator, Prometheus endpoint, structured logs

## Key Architectural Decisions
- Monolith-first delivery for lower operational complexity.
- Single PostgreSQL database first.
- Clear separation by bounded context inside the monolith.
- JWT-based auth in the backend.
- Cloud-ready posture without premature platform complexity.

## High-Level Topology

```mermaid
flowchart LR
  FE["Next.js frontend"]
  API["Spring Boot backend"]
  DB[("PostgreSQL")]
  OBS["Actuator / Prometheus / JSON logs"]

  FE -->|REST/JSON| API
  API --> DB
  API --> OBS
```

## Main Components
- `api`
  - HTTP adapters, DTOs, validation, exception handling
- `contexts`
  - Bounded contexts for business behavior
- `platform`
  - Security, configuration, observability
- `sharedkernel`
  - Shared domain primitives

## Communication Patterns
- Current primary path is synchronous REST between frontend and backend.
- Asynchronous patterns are still mostly future-facing or internalized inside the monolith.

## Security Summary
- JWT authentication and authorization in backend security flow
- Validation, user-scoped data access, and env-based secrets

## Observability Summary
- Structured logs to stdout
- Health/info/prometheus endpoints
- Metrics and alerts are present conceptually, with further hardening still desirable

## Related Documents
- [current-backend-architecture.md](current-backend-architecture.md)
- [deployment-observability-and-security.md](../operations/deployment-observability-and-security.md)
