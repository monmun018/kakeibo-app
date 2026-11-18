## Summary

<!-- Describe the change and why it is needed. -->

## Issue and Project handoff

Closes #<issue-number>

<!-- Link any scope or rollout decision that is needed to understand this PR. Project status is tracked on the Project item. -->

## Verification log

| Check | Command or manual step | Result |
| --- | --- | --- |
| Backend (`./gradlew check`) | <!-- e.g. `cd backend && ./gradlew check` (Spotless, Checkstyle, ArchUnit, JUnit/Testcontainers) --> | <!-- pass/fail/not run --> |
| Frontend (`typecheck`, `lint`, `prettier`, `test`, `build`) | <!-- e.g. `npm run typecheck && npm run lint && npx prettier --check <changed-files> && npm test && npm run build` --> | <!-- pass/fail/not run --> |
| OCR / Tools (`pytest`, `unittest`) | <!-- e.g. `pytest` or `python3 -m unittest tools/tests/test_standards_docs.py` --> | <!-- pass/fail/not run --> |
| Manual verification | <!-- steps, if applicable --> | <!-- result --> |

### Review focus

<!-- For changes to behavior, contracts, or boundaries, call out invariants and compatibility cases. Check applicable standards in docs/40_standards/README.md:
- Frontend UI: shared primitives (components/ui/*), notification/table policies, and en/ja/vi i18n parity
- Backend: package/class naming, Flyway migration, transaction/concurrency boundaries
- Privacy & Security: synthetic test fixtures only (no real PII/financial exports or secrets in Git) -->

## Migration and configuration impact

- Database/schema migration impact: <!-- None, or describe Flyway migration (`V<n>__*.sql`) and rollout considerations. -->
- Configuration/environment impact: <!-- None, or list variables, defaults, and deployment changes. -->
- Runtime/deployment impact: <!-- None, or describe service, job, or infrastructure changes. -->

## Risks and rollback

<!-- Note risks, compatibility concerns, and how to roll back if needed. -->
