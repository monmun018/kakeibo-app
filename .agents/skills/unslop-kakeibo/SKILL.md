---
name: unslop-kakeibo
description: Use when auditing, polishing, or redesigning Kakeibo frontend screens or components that look generic, AI-generated, or visually inconsistent — such as raw native dropdowns, mismatched control heights or radii, nested cards, heavy shadows, legacy blue colors, uneven spacing, mixed locales, or mobile layout overflow.
license: CC-BY-4.0
---

# Unslop Kakeibo

> Adapted for Kakeibo from the pass-by-pass redline methodology of [unslop](https://github.com/heydamir/unslop) by Damir Sokolovsky ([@heydamir](https://x.com/heydamir)), licensed under CC BY 4.0. Keep this credit in copies or adaptations.

Turn inconsistent or AI-looking Kakeibo UI into calm, trustworthy, unmistakably Kakeibo interfaces — preserving every feature, data contract, and user task while making every pixel, primitive, and word deliberate.

**Canonical sources (always take precedence over generic advice):**
- [ui-ux-language-policy.md](../../../docs/40_standards/frontend/ui-ux-language-policy.md)
- [shared-ui-and-i18n-policy.md](../../../docs/40_standards/frontend/shared-ui-and-i18n-policy.md)
- [frontend-and-bff.md](../../../knowledge/architecture/frontend-and-bff.md)
- Runtime tokens: [globals.css](../../../frontend/src/app/globals.css)

## Core Philosophy: Calm Surface + Soft-Rounded Brand

Slop spreads color, heavy shadows, and decoration across all chrome. Kakeibo keeps the chrome quiet and puts richness into key financial signals and brand navigation:

- **Quiet chrome:** Warm neutral canvas (`--color-bg-canvas`), matching white sidebar and content surface (`--color-surface-default`), hairline borders (`--color-border-subtle`), `56px` sticky header.
- **Soft-rounded brand hierarchy:** `14px` soft-mint active pill for primary sidebar navigation, neutral `8px` pill for secondary in-page navigation, `12px` / `36px` toolbar controls, `14px` / `44px` form inputs, `18px` main cards and dialogs.
- **Two-platform navigation:** Desktop 2-pane (`244px` sidebar + fluid canvas aligned to `max-w-7xl`); mobile iOS Master-Detail (grouped inset list at Level 1, unified centered-title `ShellHeader` with circular back button at Level 2).

## Workflow

### 1. Inspect the Rendered Screen First
Read the target `.tsx` files **and** inspect rendered Desktop (`1440×900`) and Mobile (`390×844`) views via Playwright screenshot (local dev server or `mun-pc` staging preview). Never judge layout, spacing, or control alignment from JSX alone.

### 2. Audit & Triage
Scan against [references/signs.md](references/signs.md) and list every sign found with its exact `file:line`. Classify scope before editing:
- **Heavy slop** (many signs across primitives, depth, color, copy, mobile): run all 7 passes.
- **Light slop** (mostly cohesive, a few tells left): run only the affected passes.
- **Already cohesive:** say so and propose at most 2–3 micro-refinements instead of redesigning.

### 3. Execute 7 Ordered Redline Passes
Apply exact values from [references/tokens.md](references/tokens.md):

1. **Spacing & Alignment:** Stay on the `4px` grid. Align content left edges with the `ShellHeader` title (`max-w-7xl`). Keep sibling toolbar controls at one height (`36px`). Prevent vertical tab-switch jumps (`self-start lg:sticky lg:top-0` + stable `min-h` on the detail pane).
2. **Surface & Color:** Use CSS tokens from `globals.css` only. Flatten nested cards (`Surface` inside `Surface` or white card inside bordered muted box). Remove legacy blue/raw zinc classes, hue gradients, and glowing shadows. Reserve semantic green/red/amber for financial meaning only.
3. **Primitives & Controls:** Replace raw HTML controls with `components/ui/*` (`SelectField` with `size="sm" | "md"` + built-in chevron & progressive `appearance: base-select`, `TextField`, `Button` / `buttonClassName`, `SegmentedTabs`, `Surface`, `TransactionRow`, `BudgetProgress`, `EmptyState`). Enforce zero raw `<select>` tags under `frontend/src/features/` and zero `useEffect` (use `useSyncExternalStore`, event handlers, or Headless UI).
4. **Icons & Copy (`en` / `vi` / `ja`):** One Lucide icon set (`16px`–`18px`, matching box width). Zero emoji in UI chrome. Zero hardcoded UI copy — keep `en.ts`, `vi.ts`, and `ja.ts` key-synchronized. Use calm, task-oriented language with no exclamation marks, hype words, greeting headlines, or admin jargon (`records`, `page size`).
5. **Typography & Numbers:** Follow the role scale (`14px` desktop nav, `15–16px` mobile touch, `18px+` deliberate headings). Use `tabular-nums` and `formatMoney` for all amounts. For Japanese (`ja`): no fake italic, `line-break: strict`, `600–700` heading weights permitted for dense kanji/kana, full-width punctuation (`、。「」`) on full sentences only.
6. **Layout & Responsive:** Keep feature scope and section order intact. Desktop: `244px` expanded / `68px` collapsed sidebar, `56px` sticky header (no stale `calc(100vh - 73px)`). Mobile: full-width (`w-full`) controls and lists, iOS Master-Detail drill-down instead of cramped horizontal pill tabs, single unified `ShellHeader`.
7. **Motion & Polish:** Animate named properties only (`transition-colors`, `transition-[transform,opacity]`, `120–200ms` ease-out). Remove `transition-all`, `animate-pulse` on non-live elements, and `hover:scale` on cards. Apply nested radius math (`inner = outer - padding`, never `< 4px`).

### 4. Verify (Automated + Live Geometry Audit)
1. **Code checks** (from `frontend/`):
   ```bash
   npx prettier --check <changed-files>
   npm run typecheck
   npm run lint
   npm test
   npm run build
   ```
2. **Playwright audit** at `1440×900` and `390×844` on every touched route:
   - Assert `document.documentElement.scrollWidth <= document.documentElement.clientWidth + 1`.
   - Assert every visible `<select>` has `.kakeibo-select` and its `<ChevronDown>` SVG sits inside the select bounding box.
   - Assert sibling toolbar/filter controls match height (`±2px`).
   - Assert zero vertical jump on sticky rails when switching tabs/sections.
   - Open and visually inspect every screenshot before claiming done.

## Red Flags — Stop and Fix

| Rationalization | Reality |
| --- | --- |
| "It's just one quick `<select>`" | Fails `shared-ui-adoption.test.ts`; always use `SelectField`. |
| "Looks clean in JSX, skip mobile screenshot" | Bugs like `self-start` shrinking `<aside>` or floating select chevrons only appear at `390×844`. |
| "Wrap each settings section in a `Surface` card" | Creates nested card noise and breaks Kakeibo's calm flat hierarchy. |
| "Add a quick `useEffect` for outside click" | Fails `ledger-feature-boundaries.test.ts`; use a backdrop div + `onKeyDown` or Headless UI. |
| "Hardcode one label in Japanese/English for now" | Breaks 3-locale parity (`en` / `vi` / `ja`) and leaks foreign text into other locales. |
| "Swap in generic flat `8px` everywhere like Notion" | Erases Kakeibo's `14px` soft-rounded brand identity on primary navigation and main inputs. |
