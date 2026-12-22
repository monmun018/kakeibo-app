# Signs of Slop — Kakeibo Redline Catalog

Use these as diagnostic examples. Check the actual task, shell and rendered state before prescribing a fix. Record each confirmed hit as `file:line — sign → impact → focused correction`.

## Controls & Primitives

- Raw `<select>` element with OS arrow glued to rounded corner → Replace with `SelectField` (`size="sm"` for toolbars/filters, `size="md"` for forms/dialogs) which includes Lucide `ChevronDown` and progressive `.kakeibo-select` picker styling.
- Local wrapper like `InlineSelectWrapper` duplicating chevron logic → Preserve labels, refs and error IDs when consolidating into `SelectField`. Match the wrapper to the control width and measure both at narrow widths.
- Overriding `pr-8` / `pr-10` on `SelectField`'s `controlClassName` → Remove right-padding override so text never collides with the built-in chevron.
- Hand-rolled `Tháng | Tuần | Ngày` or mode toggle buttons → Replace with `SegmentedTabs size="sm"`.
- Sibling filter bar controls with mismatched heights (`34px` tabs next to `40px` select) → Standardize compact bar controls on `36px` (`h-9`, `rounded-[12px]`).
- `ChoiceDialog` modal popup for a simple 2–3 option preference (currency, language) → Use inline `SelectField size="sm"` right inside the settings row.
- Raw `<button>`, `<input>`, or `<textarea>` copying border/ring/radius classes → Reuse `Button` / `buttonClassName`, `TextField`, `TextareaField`, or `fieldControlClassName`.

## Surfaces, Depth & Color

- Nested cards (`Surface` inside `Surface`, or bordered white card inside bordered muted footer box) → Flatten inner layer using a hairline divider (`border-t border-[var(--color-border-subtle)]`) and subtle background tint.
- Every dashboard block sharing identical heavy `shadow-[var(--shadow-card)]` and strong border → Reserve elevated framing for the focal region; soften supporting blocks with `--color-border-subtle` and `--shadow-soft`.
- Legacy blue palette (`bg-blue-*`, `text-blue-*`, `border-blue-*`) or raw `bg-zinc-*` / `text-zinc-*` → Replace with Kakeibo CSS custom properties from [tokens.md](tokens.md).
- Hue-to-hue gradients, glowing colored shadows, radial blobs behind content → Remove; create depth from calm surface steps and hairlines.
- Permanently visible red `Logout` button at the bottom of the desktop sidebar → Tuck Profile, Settings, and Logout inside `SidebarAccountMenu` popover.
- Floating white bordered card for `NotificationBell` inside the sidebar → Use `.app-sidebar-link` so it shares the flat rhythm of adjacent nav items.

## Layout, Mobile & Seams

- Stale viewport offset (`calc(100vh - 73px)`) left over from the old `72px` header → Update to `calc(100vh - 57px)` matching the `56px` sticky header.
- Sticky rail jumps between sections → Check scroll owner, sticky offset and grid alignment. Settings uses a stable detail height. Size other screens from their content and available viewport.
- `self-start` inside a mobile `flex-col` shrinking `<aside>` narrower than the screen → Always pair with `w-full` (`w-full min-w-0 self-start lg:sticky lg:top-0`).
- Horizontal scrolling pill tabs on mobile `/settings` cutting off icons at the right edge → Use iOS Master-Detail drill-down (full-width grouped inset list at Level 1).
- Duplicate stacked headers on mobile detail views (`Settings` bar + `‹ Settings` button + repeated heading) → Put a circular back button + centered section title directly into `ShellHeader` (`leading` + `centeredTitle`).
- Misaligned page rail → Check header and content gutters. Preserve intentional narrower reading widths and dense operational layouts.
- Document fits but the shell still scrolls sideways → Check the shell and open dialog independently. Wrap long unbroken labels without clipping focus rings or actions.

## Typography, Numbers & CJK (`en` / `vi` / `ja`)

- Untranslated Japanese strings leaking into `vi.ts` (e.g., `銀行連携`) or hardcoded component labels (e.g., `連携プロバイダー`) → Move to synchronized keys in `en.ts`, `vi.ts`, and `ja.ts`.
- Ambiguous duplicate Vietnamese labels (e.g., `Tài khoản` used for both Accounts/Wallets and User Account Menu) → Disambiguate (`Tài khoản` for wallets, `Cá nhân` / user display name for profile menu).
- Mixed currency/number formatting or jumping column widths → Use `formatMoney` with `tabular-nums`.
- Uppercase wide-tracked labels plastered over every heading → Use sentence case; reserve uppercase subtle headers only for compact form labels or iOS group eyebrows.
- Italic Japanese text (browsers synthesize slanted glyphs) → Remove italic; differentiate with weight or text role color.
- Unbalanced CJK line wraps or misplaced punctuation → Keep `line-break: strict` for `ja`, full-width punctuation (`、。「」`) only inside full sentences (no trailing period on labels/buttons).

## Icons, Copy & Motion

- Emoji in navigation, badges, or headings (`🏠`, `✨`, `💰`, `🚀`) → Replace with one consistent Lucide icon set (`16px`–`18px`) or remove.
- Icons in mismatched sizes, strokes, or arbitrary rainbow colors → Keep fixed icon box width and inherit text role color (`--color-text-muted` / `--color-text-strong`).
- Greeting headlines (`Welcome back, X!`), exclamation marks (`!`), hype words (`unlock`, `magic`, `seamless`), or admin jargon (`records`, `page size`, `edit row`) → Use calm, direct task copy naming the page or period.
- `animate-pulse` / `animate-ping` on non-live UI badges, `transition-all`, or `hover:scale` on cards → Static badges, named transitions (`transition-colors`, `transition-[transform,opacity]`), `120–200ms` ease-out.

## Architecture Anti-Patterns

- `useEffect` added for dropdown outside-click, state sync, or DOM listeners → Forbidden by `ledger-feature-boundaries.test.ts`; prefer Headless UI for menus and `useSyncExternalStore` for external subscriptions. A backdrop and local Escape handler alone miss focus leaving the menu.
- Fake interactive controls for unbuilt features (e.g., non-functional dark mode switch) → Omit or mark explicitly inert (`data-setting-state="coming-soon"`, `aria-disabled="true"`).

---

*Inspired by [unslop](https://github.com/heydamir/unslop) by Damir Sokolovsky ([@heydamir](https://x.com/heydamir)), CC BY 4.0.*
