# Frontend UI/UX Design Policy

## Purpose
- Define the default UI language for the frontend.
- Keep screens consistent even when different engineers or AI agents implement them in separate passes.
- Prevent generic components from pushing product screens toward the wrong visual language.

## Status
- This document is the **source of truth** for frontend visual language and screen-level UI hierarchy.
- Feature-specific specs may refine a screen, but they **must not** contradict this policy unless the product team explicitly approves an exception.

## Audience
- Frontend engineers
- Designers
- AI coding agents working in the repository

## Related Sources
- Notification feedback policy: [frontend-notification-policy.md](./frontend-notification-policy.md)
- Color tokens and palette source of truth:
  - [docs/vi/20_technical/frontend/color-system.md](../vi/20_technical/frontend/color-system.md)
  - [docs/en/20_technical/frontend/color-system.md](../en/20_technical/frontend/color-system.md)

## Normative Terms
- `MUST`: required default behavior
- `SHOULD`: preferred default unless there is a strong reason not to
- `MUST NOT`: disallowed by default

## Design Direction
- Default direction for user-facing product screens is:
  - `consumer finance UI`
  - `feed-first`
  - `information hierarchy`
  - `quiet UI`
  - `task-oriented`
- Default direction is **not**:
  - `admin dashboard`
  - `table-first CRUD UI`
  - `component showcase`
  - `effect-heavy marketing UI`

## Decision Order
When designing or changing a screen, decide in this order:

1. What kind of screen is it?
2. What is the main user task?
3. What is the single primary focus?
4. What hierarchy must the user read in order?
5. What layout pattern best supports that hierarchy?
6. Which existing components fit that intent?
7. Which visual tokens should be used?

If component choice conflicts with screen intent, screen intent wins.

## Screen Modes

### Consumer Screen
Use this mode for user-facing product flows such as:
- `dashboard`
- `transactions`
- `calendar`
- `accounts`
- `categories`
- `budgets`
- `profile`
- `settings`

Default characteristics:
- calm
- direct
- little visual noise
- minimum required interaction chrome
- copy close to the user’s real task

### Operational Screen
Use this mode only for flows such as:
- import review
- OCR review
- tool console
- system debug/inspection
- exception handling workflows

Operational screens may tolerate:
- denser controls
- more explicit state labels
- stronger section framing
- more admin-like utility actions

Consumer screens **MUST NOT** borrow operational UI language unless needed by the task.

## Core Rules

### 1. One Primary Focus Per Screen
- A screen `MUST` have one clearly dominant focal point.
- Title, summary, filters, CTA, and supporting cards `MUST NOT` compete equally.
- Examples:
  - `dashboard`: main money state or hero block
  - `transactions`: transaction list
  - `transactions/new`: amount capture

### 2. Minimize Container Depth
- UI `SHOULD` avoid unnecessary `container inside container` layering.
- Do not wrap the same region repeatedly in `surface`, `card`, `panel`, and `inner panel` unless each layer has a clear semantic role.
- Preferred depth for a typical consumer screen:
  1. content region
  2. control strip or section frame
  3. grouped content block
  4. row/item
- Common anti-pattern:
  1. page shell
  2. header card
  3. filter card
  4. summary card
  5. group card
  6. item card
  7. meta card

### 3. Limit Visual Weight Levels
- A screen `SHOULD` stay within 3 levels of visual weight:
  - primary
  - secondary
  - tertiary
- If many blocks simultaneously use strong border, strong shadow, strong radius, and tinted background, hierarchy is broken.

### 4. Search And Filter Are Support Tools
- Search and filter controls `MUST` support the main content, not compete with it.
- Quick search `SHOULD` feel like lightweight query input, not a heavy enterprise form field.
- Secondary filters `MUST NOT` look stronger than the primary CTA.

### 5. History Screens Use List Rhythm
- History-style screens `MUST` prefer list rhythm over card rhythm.
- For `transactions`, `activity`, `timeline`, `history`:
  - items `SHOULD` read as rows
  - groups `SHOULD` be semantic dividers by date or period
  - separators `SHOULD` be light
- A history screen `MUST NOT` default to one isolated card per item unless item-level complexity truly requires it.

### 6. Summary Supports The Main Content
- Summary strips, counts, and totals `SHOULD` be visually lighter than the main content.
- Metadata such as:
  - transaction count
  - income total
  - expense total
  should read as supporting scan information, not as independent widgets.

### 7. Color Is A Signal, Not A Default Effect
- Semantic color `SHOULD` indicate meaning:
  - income
  - expense
  - transfer
  - active
  - selected
- UI `MUST NOT` stack strong gradient, strong tint, glow, blur, and semantic color on the same element without a clear reason.
- Use palette tokens from the color system docs; do not invent ad hoc screen-level colors unless necessary.

### 8. Typography Modes Must Stay Tight
- Each screen `SHOULD` use a small set of text roles:
  - title
  - section label
  - body/meta
  - key value
- Avoid near-duplicate text sizes with unclear purpose.
- Consumer screens `SHOULD NOT` use `eyebrow + title + description` by default unless the screen truly needs all three.
- Persistent desktop navigation and sidebar labels `SHOULD` default to `14px`. Use `15px` to `16px` only for touch-first navigation, explicit accessibility modes, or unusually dense scripts that need more legibility. Use `18px+` only when a navigation element is intentionally promoted to a primary page-level heading or hero treatment.

### 9. Whitespace Must Explain Reading Order
- Spacing is not decoration.
- It `MUST` show reading sequence and grouping.
- Key vertical relationships `SHOULD` stay clear:
  - title to search
  - search to chips
  - chips to summary
  - summary to grouped content

### 10. Radius And Shadow Must Have A Role
- Border radius is not a blanket styling rule.
- Shadow is not a default decoration.
- Suggested pattern:
  - primary block: larger radius if needed
  - secondary block: medium radius
  - list rows/items: smaller radius or no card treatment
- If an element already has a visible border and distinct surface, it often does not need a heavy shadow.

### 11. Action Hierarchy Must Be Explicit
- Each region `SHOULD` have one primary CTA.
- Secondary actions `MUST` look secondary.
- Destructive actions `MUST NOT` dominate the visual hierarchy before the user enters an edit or confirm state.
- Hover-only actions `MUST NOT` be the only available path for mobile users.

### 12. Copy Must Match The Screen Mental Model
- User-facing screens `MUST NOT` drift into admin copy such as:
  - `records`
  - `page size`
  - `prev / next`
  - `edit row`
- If the product is presented in Vietnamese on a given screen, copy `SHOULD` remain fully Vietnamese on that screen.
- Text `SHOULD` stay close to the user’s task:
  - `Lịch sử giao dịch`
  - `Tìm kiếm giao dịch`
  - `Hôm nay`
  - `Hôm qua`

### 13. Generic Components Must Not Dictate The Wrong Language
- Generic primitives such as `PageHeader`, `Surface`, `TextField`, `TxItem`, and `Button` are tools, not policy.
- A screen `MUST NOT` use a generic component in its default form if that form changes the screen’s mental model.
- When needed, create:
  - a lighter variant
  - a screen-specific composition
  - a dedicated layout for the use case

### 14. Consumer Finance UI Must Feel Trustworthy
- Financial UI `SHOULD` feel:
  - calm
  - clear
  - stable
  - trustworthy
- It `SHOULD NOT` feel:
  - noisy
  - over-decorated
  - highly promotional
  - generic backoffice

## Screen Patterns

### Dashboard
- `MUST` have one dominant overview block.
- Main money state `MUST` be the clearest value on the screen.
- Supporting metrics `SHOULD` remain visually subordinate.

### Transactions / History
- `MUST` read as a transaction feed or grouped list.
- Title row `SHOULD` be compact.
- Search `SHOULD` sit on its own row when space requires.
- Chips `SHOULD` be lightweight.
- Summary `SHOULD` be a thin strip, not a heavy widget.

### Forms / New Transaction
- Primary capture field `MUST` be obvious.
- Supporting fields `SHOULD` help complete the task, not compete with the primary field.
- Rapid-entry flows `MUST NOT` feel like large enterprise forms with many equal-weight inputs.

### Operational / Review Tools
- May use denser controls and clearer status labels.
- Still `SHOULD` preserve hierarchy and avoid decorative noise.
- Even in operational mode, do not overuse heavy cards and nested surfaces.

## Component Usage Guidance

### `PageHeader`
- Use when the screen needs:
  - page-level title
  - supporting description
  - route framing
- Do not use for compact history/list screens if it makes the top of the page feel like a hero or admin toolbar.

### `Surface`
- Use to separate meaningful regions.
- Do not wrap every section in `Surface` by default.
- Ask whether the region needs a new surface or just spacing and a divider.

### `TextField`
- Use default `TextField` for forms and settings-style input blocks.
- For quick search, use a lighter composition if the default field feels too form-heavy.

### `TxItem`
- Use when the row genuinely needs card treatment or a reusable content contract.
- Do not force dense history feeds into `TxItem` if it adds badges, borders, or card rhythm the screen does not want.

### `Button`
- One primary CTA per region.
- Secondary and destructive variants must remain visually subordinate to the right actions.

## State Handling Rules

### Loading
- Loading state `SHOULD` preserve the screen structure where possible.
- Avoid turning the entire page into a blank spinner if only one section is loading.

### Empty
- Empty states `SHOULD` explain what is missing and what the user can do next.
- Empty states `MUST NOT` feel like errors.

### Error
- Errors `SHOULD` stay scoped to the affected region when possible.
- Do not let one failed section collapse the hierarchy of the whole page.

### Notifications
- Follow [frontend-notification-policy.md](./frontend-notification-policy.md) for toast vs inline feedback.
- This document does not override notification placement rules.

## Anti-Patterns
- Strong card treatment on every block, every group, and every item
- Search that looks like a primary form instead of a quick query tool
- Multiple competing CTAs in the same control band
- Large summary widgets that compete with the main content
- Dense badges and labels in otherwise simple read-only lists
- Mixed English and Vietnamese on the same main surface without a clear reason
- Reusing a generic component even when it clearly pushes the wrong mental model
- Pagination language that makes a consumer history screen feel like a data table

## AI Agent Workflow
When an AI agent edits a frontend screen, it `SHOULD` follow this sequence:

1. Classify the screen as `consumer` or `operational`.
2. Write down the primary user task in one sentence.
3. Identify the single primary focus.
4. Choose the layout pattern that best supports that focus.
5. Decide whether existing generic components fit the screen intent.
6. Replace or specialize generic components that push the wrong language.
7. Check:
   - container depth
   - hierarchy
   - copy consistency
   - mobile action access
   - color usage
8. Verify the result on both desktop and mobile.

## Review Checklist
- What screen mode is this: consumer or operational?
- Is the primary focus obvious within 3 seconds?
- Is there unnecessary container depth?
- Are search and filters supporting the content rather than dominating it?
- Does the main content read like a feed, form, or overview as intended?
- Are summary elements clearly secondary?
- Are color and motion acting as signals rather than effects?
- Are typography, radius, and shadow systems still coherent?
- Does the copy match the user’s real task and language?
- Are generic components helping the screen or distorting it?

## Short Conclusion
- The frontend must optimize for `clarity`, `calm`, and `hierarchy`.
- Use the design system to support product intent, not to replace product intent.
