# UI Design Workspace

This directory contains Pencil design files for Kakeibo UI work.

## Files
- `dashboard-overview.pen`: The canonical dashboard design file. Keep the production screen first. Explorations and archived variants must be clearly labeled.
- `auth-entry.pen`: Login and register entry screens across locales.
- `components.pen`: Shared reusable UI parts that can be referenced or copied into other screens.
- `transactions-entry.pen`: Transaction entry screen for `/transactions/new`.
- `transactions-ledger.pen`: Transaction history, filters, grouped rows, and review/edit entry points.
- `budgets-management.pen`: Monthly budget control screens and category-level budget editing.
- `accounts-management.pen`: Account list, balances, filters, and create/edit states.
- `categories-management.pen`: Category list, type tabs, reorder mode, and create/edit states.
- `calendar-workbench.pen`: Calendar-based money review and quick-add planning surfaces.

## What To Keep In Mind
- Design product screens, not Dribbble shots. Every screen must answer a user question and make the next action obvious.
- Follow `Design_direction.md` for the visual tone: calm, trustworthy, structured, operational.
- Prefer solid surfaces. Avoid glass, blur, heavy gradients, and decorative floating effects on data-heavy screens.
- Separate layers clearly: page background, section container, card, inline row/field.
- Dashboard and finance screens should optimize for scanability first: numbers > status/comparison > label/meta.
- Be honest with unsupported states. If data does not exist yet, show a clear placeholder or empty state instead of inventing fake product capability.

## Naming Rules
- Use clear file names by module or flow: `dashboard-overview.pen`, `auth-entry.pen`, `budgets-management.pen`.
- Inside a file, keep one canonical production frame and name it with a `production / ...` prefix.
- Archived explorations should use an `archive / ...` prefix.
- Reusable pieces in `components.pen` should use searchable hierarchical names:
  - `Button / Primary`
  - `Button / Secondary`
  - `Badge / Status / Positive`
  - `Card / Metric`
  - `Card / Section`
  - `Row / Review Item`
  - `Filter / Compact Select`
  - `Nav / Sidebar Item / Active`

## Reuse Rules
- If a part is likely to appear on more than one screen, move it into `components.pen`.
- Keep shared components generic enough to reuse, but not so abstract that they lose product meaning.
- Do not duplicate one-off screen compositions in `components.pen`; keep that file for reusable parts only.
- When a screen evolves from exploration to production, either:
  - promote its reusable parts into `components.pen`, or
  - archive the exploration and keep the production frame clean.

## Working Style
- Keep each `.pen` file focused on one module or flow.
- If a file starts to contain many unrelated production screens, split it.
- Prefer a small number of well-named, reusable components over many slightly different copies.
