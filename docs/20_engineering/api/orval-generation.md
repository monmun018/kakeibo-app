# OpenAPI and Orval generation

The backend publishes its Springdoc OpenAPI document at `http://localhost:8080/v3/api-docs`.
The frontend Orval configuration reads that document and generates typed DTOs and TanStack
Query operations under `frontend/src/generated/api`.

Start the backend with its normal local dependencies, then run:

```bash
cd frontend
npm run api:generate
```

Set `OPENAPI_URL` when the backend is running elsewhere. Generated operations use
`frontend/src/lib/orval-fetch.ts`, which delegates to the same-origin `/api/bff` route and
therefore retains the existing session expiry, error mapping, and proxy allowlist behavior.

The existing feature API modules remain the compatibility layer until each endpoint is
explicitly migrated and its BFF policy is covered. Do not call the generated client directly
from a server component or bypass `bffRequest`.
