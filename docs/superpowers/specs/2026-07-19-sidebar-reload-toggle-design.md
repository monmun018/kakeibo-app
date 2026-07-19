# Sidebar Reload and Toggle Design

## Goal

Keep the saved desktop sidebar state visually stable during reload and move the collapse/expand control fully inside the sidebar, with a ChatGPT-style compact interaction.

## Current Problem and Root Cause

`AppShell` initializes `sidebarCollapsed` as `false`. A passive effect reads `sidebar-collapsed` from `localStorage` only after the browser has painted, so a saved collapsed sidebar briefly appears expanded. The compact toggle also uses a negative right offset, which places it across the sidebar border.

## Design

- Keep `sidebar-collapsed` as the persistence key; no cookie, API, or mobile-navigation changes.
- Restore the saved value in a layout-phase effect so React applies the collapsed state before the browser paints.
- Persist state in the toggle action itself rather than a passive effect, avoiding an initial write of the wrong default value.
- In expanded mode, keep the toggle at the end of the brand row and entirely within the 260 px sidebar.
- In collapsed mode, make the brand slot the toggle target. It shows the `K` brand mark at rest and swaps visually to the expand icon on hover or keyboard focus.
- Show the localized expand/collapse label in a small custom tooltip. Preserve `aria-label` and `aria-expanded` for assistive technology.
- Respect the existing desktop breakpoint and leave mobile bottom navigation unchanged.

## Testing

- Add a regression test that seeds `sidebar-collapsed=1` before render and verifies the first layout phase exposes the expand control without overwriting the saved value.
- Verify the collapsed trigger contains both brand and expand visuals, has tooltip text, and uses no negative right positioning.
- Preserve the existing click-to-collapse and shell-lifecycle tests.

## Scope

Only `frontend/src/components/app-shell.tsx` and its existing frontend tests change. No new dependency, backend contract, migration, or configuration is required.
