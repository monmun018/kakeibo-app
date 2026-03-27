# Product Gaps And Known Limitations

## Purpose
- Record important user-facing gaps and product limitations visible from the current repository state.

## Scope
- Covers incomplete product areas and operational readiness gaps that affect delivered behavior.
- Technical root causes are linked to technical docs instead of repeated here.

## Current Gaps

### Dashboard remains beta-like
- The dashboard still relies on mock-oriented behavior in the current frontend.
- Users should treat it as incomplete compared with reporting screens.

### Receipt OCR is not production-ready
- The flow is designed and partly implemented.
- Default OCR/parser setup is still placeholder-oriented in the current codebase.

### PDF import coverage is incomplete
- Suica is the clearest supported profile.
- Other transit PDF formats remain incomplete or placeholder-level.

### Automation is planned, not delivered
- Navigation/design references automation as future scope.
- It is not yet a delivered user feature.

### Ledger rollout hardening is incomplete
- Rollout evidence and reconciliation tasks are not fully closed in the legacy execution checklist.
- This affects confidence in go-live maturity, not the basic product concept itself.

### Test and operational hardening remain incomplete
- Some critical integration, idempotency, concurrency, and migration checks are still missing or incomplete.

## Need Confirmation
- Whether dashboard mock behavior should remain visible in product docs or move to an internal-only release note.
- Whether import support should be documented as Suica-only for now in user-facing surfaces.

## Related Documents
- [capability-map.md](../use-cases/capability-map.md)
- [receipt-and-imports-technical-debt.md](../../20_technical/backend/receipt-and-imports-technical-debt.md)
