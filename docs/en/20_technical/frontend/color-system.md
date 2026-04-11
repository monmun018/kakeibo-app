# Color System

## Purpose
- Define the default application color system for Kakeibo UI surfaces and semantic finance states.

## Core Palette
- `Primary / Brand`: `#2563EB`
- `Income`: `#22C55E`
- `Expense`: `#EF4444`
- `Background`: `#F8FAFC`
- `Card`: `#FFFFFF`
- `Text`: `#0F172A`

## Usage Rules
- Use `Primary / Brand` for primary CTAs, active states, focused controls, links, and selected navigation.
- Use `Income` only for positive cashflow, income categories, positive deltas, and success-like financial summaries.
- Use `Expense` only for negative cashflow, expense categories, destructive finance indicators, and deficit states.
- Use `Background` as the default page canvas.
- Use `Card` for cards, dialogs, elevated forms, and protected content surfaces.
- Use `Text` for primary headings, labels, body text, and default icon color on neutral surfaces.

## Implementation Notes
- Keep semantic colors out of large background fills; prefer subtle tints or small accents.
- Prefer neutral borders such as `#E2E8F0` and secondary text such as `#64748B` around the core palette.
- Brand gradients are optional. If used, they should remain visually anchored to `#2563EB` rather than introducing a second brand hue.
- New frontend and Pencil mockups should default to this palette unless a screen-specific exception is documented.
