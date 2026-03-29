# Frontend Notification Policy

## Purpose
- Keep system feedback consistent across the frontend.
- Avoid mixing toast success messages, inline success banners, and page-local status text for the same action.

## Default Rule
- Use `NotificationProvider` / `useNotification()` for transient `success` and `info` feedback.
- Do not render inline success banners for actions that are already confirmed by a toast.

## Keep Inline Alerts Only When
- A validation error blocks the current form submission.
- A load or save error belongs to a specific section on the current screen.
- A recovery state must stay attached to the current surface, such as an `undo` action.

## Use Toasts For
- Created, updated, deleted, queued, submitted, restored, or imported actions.
- Informational feedback that does not need to stay pinned to one section.

## Use Inline Messages For
- Field-level or form-level validation failures.
- Section-local load failures.
- Persistent warnings or recovery controls that the user may need to act on without leaving the surface.

## Implementation Notes
- Prefer `notification.success(...)`, `notification.info(...)`, and `notification.error(...)` over page-local `status` state for transient feedback.
- If a page still needs local `error` state, keep it scoped to the affected form or content block.
- Do not show both a toast and an inline success message for the same user action.

## Review Checklist
- Does this feedback disappear safely after the user notices it? Use a toast.
- Does this feedback explain why the current form or section cannot proceed? Keep it inline.
- Is the same action currently reported in two places? Remove one and keep the policy-compliant version.
