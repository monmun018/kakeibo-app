# Sidebar Reload and Toggle Design

## Goal

Keep the saved desktop sidebar state visually stable during reload and move the collapse/expand control fully inside the sidebar, with a ChatGPT-style compact interaction.

## Current Problem and Root Cause

`AppShell` initializes `sidebarCollapsed` as `false`, while the server cannot read the value in `localStorage`. The expanded server HTML can therefore paint before hydration restores the collapsed value. The compact toggle also uses a negative right offset, which places it across the sidebar border.

## Design

- Keep `sidebar-collapsed` as the preference name and continue writing `localStorage` for client compatibility.
- Also persist the non-sensitive preference as a one-year, `SameSite=Lax`, path-wide cookie, adding `Secure` on HTTPS.
- Read the cookie in the protected server layout and pass `initialSidebarCollapsed` to `AppShell`, so the first server HTML already has the correct width and controls before hydration.
- When upgrading a browser that has only the legacy local-storage value, hide only the desktop sidebar-dependent layout for that first hydration, migrate the value in a layout effect, and reveal it after state and cookie agree. Keep width/margin transitions disabled through that reveal and enable them two animation frames later, so the hidden 260 px fallback cannot animate into view. Mobile content/navigation remain visible, and later reloads use the cookie directly with no gate.
- Treat local-storage and cookie writes as best-effort so blocked browser storage never prevents the sidebar from rendering or toggling.
- Persist both stores in the toggle action itself rather than a passive effect.
- In expanded mode, keep the toggle at the end of the brand row and entirely within the 260 px sidebar.
- In collapsed mode, make the brand slot the toggle target. It shows the `K` brand mark at rest and swaps visually to the expand icon on hover or keyboard focus.
- Show the localized expand/collapse label in a small custom tooltip. Preserve `aria-label` and `aria-expanded` for assistive technology.
- Respect the existing desktop breakpoint and leave mobile bottom navigation unchanged.

## Testing

- Add a server-layout regression test that supplies `sidebar-collapsed=1` and verifies the returned shell starts collapsed.
- Cover the legacy `localStorage=1` and missing-cookie case by asserting server markup is gated, then the hydrated shell is revealed collapsed and the cookie is created.
- Verify blocked preference storage still reveals and toggles the shell.
- Verify a toggle writes both the compatibility `localStorage` value and the server-readable preference cookie.
- Verify the collapsed trigger contains both brand and expand visuals, has tooltip text, and uses no negative right positioning.
- Preserve the existing click-to-collapse and shell-lifecycle tests.

## Scope

The change is limited to the protected layout, app shell, a small shared sidebar-preference helper, existing frontend tests, and these design/plan documents. No new dependency, backend contract, migration, or configuration is required.
