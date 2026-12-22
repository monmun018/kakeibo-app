# Kakeibo Design Tokens & Geometry Quick Reference

Runtime source of truth: [globals.css](../../../../frontend/src/app/globals.css) and [desktop.css](../../../../frontend/src/app/desktop.css). See also [frontend-and-bff.md](../../../../knowledge/architecture/frontend-and-bff.md).

## Color Tokens

| Role | Token | Value | Usage |
| --- | --- | --- | --- |
| Canvas | `--color-bg-canvas` | `#f5f6f2` | App background canvas |
| Surface Default | `--color-surface-default` | `#ffffff` | Primary cards, inputs, detail pane |
| Surface Muted | `--color-surface-muted` | `#f7f8f7` | Subtle hover, quiet fills, muted strips |
| Surface Soft | `--color-surface-soft` | `#f1f4f2` | Secondary soft surfaces |
| Border Subtle | `--color-border-subtle` | `#e6e9e6` | Hairline dividers, quiet cards, sticky header seam |
| Border Default | `--color-border-default` | `#d7dbd8` | Inputs, secondary buttons, controls |
| Border Strong | `--color-border-strong` | `#b6bcb8` | Hover border emphasis |
| Text Strong | `--color-text-strong` | `#171a18` | Headings, active labels, primary values |
| Text Base | `--color-text-base` | `#404643` | Body copy, default options |
| Text Muted | `--color-text-muted` | `#66706a` | Metadata, helper text, inactive nav icons |
| Text Inverse | `--color-text-inverse` | `#ffffff` | Text on primary emerald fill |
| Primary Brand | `--color-primary-700` | `#1d8c70` | Brand accents, checkmarks, icons |
| Primary CTA | `--color-primary-800` | `#17755f` | Primary button fill, active avatars |
| Primary Strong | `--color-primary-900` | `#12614f` | Active sidebar nav text, hover CTA |
| Primary Soft Mint | `--color-primary-100` | `#daf4eb` | Brand active pill fill (`rgba(218,244,235,0.78)`) |
| Primary Tint | `--color-primary-50` | `#f2fbf8` | Selected dropdown option highlight |
| Primary Border Mint | `--color-primary-300` | `#83d8bf` | Subtle active nav pill border (`0.7` opacity) |
| Accent Warm | `--color-accent-500` | `#ddbf42` | Budget warnings, warm highlights |
| Success | `--color-success-700` / `100` | `#20803c` / `#ddf6e2` | Income, positive net |
| Error | `--color-error-700` / `100` | `#d92e2e` / `#fce9e9` | Expense, negative net, destructive actions |
| Info | `--color-info-700` / `100` | `#2a75d8` / `#ebf4fe` | Transfers, neutral informational states |

## Radius & Control Height Scale

| Level | Radius | Height | Components |
| --- | --- | --- | --- |
| Secondary / In-page | `8px` | `32px`–`36px` | Settings left-rail active item, popover menu items, `<option>` inside `.kakeibo-select` picker |
| Compact Toolbar / Filter | `12px` | `36px` (`h-9`) | `Button size="sm"`, `SelectField size="sm"`, `SegmentedTabs size="sm"`, `TextField size="sm"`, `MonthNavigator` |
| Brand Nav & Primary Form | `14px` | `40px`–`44px` (`h-10`/`h-11`) | Desktop primary sidebar pill (`.app-sidebar-link-active`), `SelectField size="md"`, `TextField size="md"`, `TextareaField`, `.kakeibo-select::picker(select)` |
| Cards & Dialogs | `18px` | auto | `Surface`, Dashboard cards, Headless UI dialogs |

**Nested radius formula:** `inner = outer - padding` (never below `4px`).

## Shell examples

Measure actual components. Stacked mobile actions and safe-area insets can change the available height. Reserve drill-down for hierarchical tasks.

| Element | Desktop (`>= lg`) | Mobile (`< lg`) |
| --- | --- | --- |
| Sidebar | `244px` expanded / `68px` collapsed (`bg-[var(--color-surface-default)]`) | Bottom tab navigation |
| Sticky `ShellHeader` | `56px` (`h-[56px]`, `text-lg font-semibold`) | `56px` (`h-[56px]`, centered title + circular back button on Level 2 drill-down) |
| Content alignment | `max-w-7xl` flush with header title | `w-full` full-width cards/lists/controls |
| Viewport calc offset | `calc(100vh - 57px)` (below `56px` header + `1px` border) | Reserve bottom navigation clearance |

## Typography & Script Rules

- **Latin (`en`, `vi`):** [layout.tsx](../../../../frontend/src/app/layout.tsx) loads Plus Jakarta Sans. The locale stacks in `globals.css` also name fallback families. Check rendered glyphs before assuming a fallback is installed.
- **Japanese (`ja`):** See [Japanese typography](japanese-typography.md) for configured weights, glyph verification, punctuation and wrapping.
- **Role sizes:**
  - Desktop nav labels: `14px` (`font-medium`, active `font-semibold`).
  - Mobile touch rows & controls: `15px`–`16px`.
  - Section headings: `18px+`.
  - Financial figures: `tabular-nums` + `formatMoney(value, currency, { locale })` in one consistent format per screen.

## Progressive Branded Select (`.kakeibo-select`)

- Wrapped in `@supports (appearance: base-select)` inside `globals.css`.
- Hides native `::picker-icon` so Lucide `<ChevronDown>` inside `SelectField` renders consistently across all browsers.
- Test both feature support and the native picker fallback. Record the engines and devices actually checked.

## Shadows & Motion

- **Soft shadow:** `--shadow-soft` (`0 2px 8px rgba(17, 19, 18, 0.045)`) for cards and `SelectField size="md"`.
- **Raised shadow:** `--shadow-raised` (`0 8px 24px rgba(17, 19, 18, 0.08)`) for popovers, dropdown pickers, and dialogs.
- **Motion:** Named transitions only (`transition-colors`, `transition-[transform,opacity]`), `120–180ms` for hover/press, `150–200ms` for menus/popovers, zero `transition-all`, zero `animate-pulse` on non-live elements.

---

*Inspired by [unslop](https://github.com/heydamir/unslop) by Damir Sokolovsky ([@heydamir](https://x.com/heydamir)), CC BY 4.0.*
