# Color System

## Purpose
- Define the current application color system used by the frontend shell, surfaces, borders, text, and semantic finance states.
- The current source of truth lives in `frontend/src/app/globals.css` and is surfaced through `frontend/tailwind.config.ts`.

## Core Palette
- `Brand / Primary`: `#1D8C70` (`--color-primary-700`)
- `Brand Strong`: `#12614F` (`--color-primary-900`)
- `Brand Soft`: `#DAF4EB` (`--color-primary-100`)
- `Canvas Background`: `#F6F7F5` (`--color-bg-canvas`)
- `Surface Default`: `#FFFFFF` (`--color-surface-default`)
- `Surface Soft`: `#F1F4F2` (`--color-surface-soft`)
- `Border Default`: `#D7DBD8` (`--color-border-default`)
- `Text Strong`: `#171A18` (`--color-text-strong`)
- `Text Muted`: `#66706A` (`--color-text-muted`)
- `Accent Warm`: `#DDBF42` (`--color-accent-500`)

## Usage Rules
- Use `Brand / Primary` for primary CTAs, active states, selected states, focus-adjacent emphasis, and selected navigation.
- Use `Brand Soft` for selected chips, tinted emphasis blocks, and low-stress highlighted backgrounds.
- Use `Accent Warm` for budget warnings, forecast highlights, savings goals, and emphasis that should feel warm without reading as danger.
- Use `Canvas Background` for the shell canvas; use `Surface Default` and `Surface Soft` for cards, dialogs, forms, and content panels.
- Use `Text Strong` for headings, labels, and default neutral icons; use `Text Muted` for supporting copy, metadata, captions, and helper text.

## Implementation Notes
- Use the `success`, `error`, and `info` families for semantic state work:
  `success-100 = #DDF6E2`, `error-100 = #FCE9E9`, and `info-100 = #EBF4FE` are the current soft-background defaults that fit the application shell.
- Keep semantic colors out of large background fills; prefer subtle tints or small accents.
- Existing compatibility aliases include `--brand`, `--brand-soft`, `--app-bg`, `--surface-1`, `--success-soft`, and `--danger-soft`.
- Some older docs and a few legacy pages still reference a blue palette, but those values are no longer the source of truth for the current system theme.
- For a visual reference file, open `docs/ui/kakeibo-theme-color-system.html`.
