# Frontend And Navigation

## Purpose
- Consolidate frontend stack and navigation implementation notes.

## Scope
- Covers frontend architecture, navigation model, and rapid-mode implementation intent.
- Does not duplicate business workflow semantics beyond what implementation needs.

## Frontend Stack
- Next.js App Router
- TypeScript
- Tailwind CSS
- Protected-shell style application layout

## Navigation Implementation Notes
- Grouped sidebar is the intended primary desktop navigation model.
- Mobile/tablet should reuse the same information architecture through a drawer.
- Deep navigation should support import history/detail paths.
- UI state persistence is intended for scroll, filters, and sidebar state.

## Rapid Capture Direction
- `transactions/new` rapid mode is an intended frontend interaction model.
- Batch mode can remain as a fallback during transition.

## UX Guideline Notes
- Button interactions should include at least default, hover, pressed, disabled, loading, and success feedback where relevant.
- Motion and feedback should support certainty in financial actions rather than add noise.
- Notifications follow a toast-first policy: use `NotificationProvider` / `useNotification()` for transient success and informational feedback.
- Inline alerts should be reserved for validation errors, section-local load/save failures, and persistent recovery states such as undo actions that must remain attached to the current surface.

## Need Confirmation
- Whether the rapid mode plan is still the active direction for the current frontend branch.

## Related Documents
- [navigation-and-core-ux.md](../../10_business/workflows/navigation-and-core-ux.md)
- [calendar.md](../../10_business/workflows/calendar.md)
