## Summary

<!-- Describe the change and why it is needed. -->

## Issue and Project handoff

Closes #<issue-number>

- [ ] The closing reference above is an exact `Closes #<positive-number>` link.
- [ ] Issue status transition recorded: `In progress` → `In review` → `Done`.
- [ ] Kakeibo Project status transition recorded: `In progress` → `In review` → `Done`.
- [ ] Issue progress comment includes Status, Changes, Verification, and Risks/Blockers.

## Verification log

| Check | Command or manual step | Result |
| --- | --- | --- |
| Tests | <!-- e.g. `npm test` or `./gradlew test` --> | <!-- pass/fail/not run --> |
| Lint/format | <!-- command --> | <!-- pass/fail/not run --> |
| Manual verification | <!-- steps, if applicable --> | <!-- result --> |

### Java clean-code review

PRs that change Java source require a clean-code review by an agent before merge. Review the Java diff against the backend coding standards and record the outcome here.

- [ ] Agent review completed for the current Java diff.
  - Agent and evidence:
  - Findings and disposition:

For PRs without Java changes, record `N/A`.

## Migration and configuration impact

- Database/schema migration impact: <!-- None, or describe migration and rollout considerations. -->
- Configuration/environment impact: <!-- None, or list variables, defaults, and deployment changes. -->
- Runtime/deployment impact: <!-- None, or describe service, job, or infrastructure changes. -->

## Risks and rollback

<!-- Note risks, compatibility concerns, and how to roll back if needed. -->
