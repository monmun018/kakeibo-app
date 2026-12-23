---
name: unslop-kakeibo
description: Use when auditing, polishing, or redesigning Kakeibo frontend screens or components that look generic, AI-generated, or visually inconsistent — such as raw native dropdowns, mismatched control heights or radii, nested cards, heavy shadows, legacy blue colors, uneven spacing, mixed locales, Japanese typography issues, unclear financial hierarchy, ambiguous review states, or mobile layout overflow.
license: CC-BY-4.0
---

# Unslop Kakeibo

> Adapted for Kakeibo from the pass-by-pass redline methodology of [unslop](https://github.com/heydamir/unslop) by Damir Sokolovsky ([@heydamir](https://x.com/heydamir)), licensed under CC BY 4.0. Keep this credit in copies or adaptations.

Preserve the task, data and interactions while improving Kakeibo UI. Use the smallest change supported by evidence. Backend-only and unrelated tasks are outside this skill.

## Scope and evidence

1. **Review only** means findings and verification gaps, with no edits. For a targeted fix, limit edits to that symptom and its tests. For broader redesigns, retain all user actions, permissions and data contracts.
2. Read the target code, [UI policy](../../../docs/40_standards/frontend/ui-ux-language-policy.md), [shared UI and i18n](../../../docs/40_standards/frontend/shared-ui-and-i18n-policy.md) and [frontend architecture](../../../knowledge/architecture/frontend-and-bff.md). Check [runtime CSS](../../../frontend/src/app/globals.css) and component implementations before using [design tokens](references/tokens.md). Repository policy wins over examples.
3. Inspect the rendered route before editing, using synthetic data at 1440×900 and 390×844. Open the screenshots. Record the route, state, locale and measurements. If a preview or viewport is unavailable, report the specific gap and continue source review. Never infer rendered success from JSX.
4. Compare against [signs](references/signs.md). Report reproducible issues with file and line when available, impact and a focused correction. A cohesive screen can have zero findings. Run only relevant passes for isolated issues, all seven for widespread inconsistencies.

## Pick the relevant guidance

- For visual reviews and redesigns, use [design direction](references/design-direction.md) to name the financial question, the reading order and one useful product detail. A narrow fix should preserve an effective layout.
- For hierarchy, money or import states, use [screen patterns](references/screen-patterns.md). Distinguish consumer browsing from operational review. Check that financial meaning and confirmation rules survive the change.
- For Japanese text, use [Japanese typography](references/japanese-typography.md) before choosing weights or changing wrapping. Verify the font used for the affected glyphs.
- For a description-only review, work from the supplied evidence and identify what remains unverified. Skip implementation and browser work when the request excludes them.

## Seven passes

1. **Spacing** — Follow the 4px grid. Align sibling controls by role. Check short and long content after scrolling.
2. **Surfaces** — Use semantic CSS tokens and hairline dividers. Remove redundant card layers while keeping useful grouping, state cues and contrast.
3. **Controls** — Use shared primitives. Choose compact 36px toolbar controls and 44px form selects. Preserve values, events, labels, disabled states and validation. No raw select JSX in features or useEffect in frontend source.
4. **Copy** — Use Lucide icons and task-oriented localized text. Inspect visible and accessible names in en, vi and ja, including icon buttons. Dictionary parity cannot detect hardcoded labels.
5. **Typography** — Match the role scale. Use tabular figures and formatMoney for amounts. Check long labels and Japanese line wrapping.
6. **Layout** — Keep the shell and navigation appropriate to the task. Settings drill-down, rail height and content width are examples. Measure the target before reusing them in a feed, dialog or OCR review.
7. **Motion** — Name transition properties, respect reduced motion and avoid decorative pulse or scale.

## Verify the changed interactions

For each affected row, give observed results or mark the check unverified. Include these checks in a review even under time pressure.

| Change | Evidence to collect |
| --- | --- |
| Responsive layout | Measure **both document and the actual scroll owner** (usually main[data-testid="app-shell"]). Paste an 80-character unbroken query, test long localized data and inspect clipping. Each non-horizontal region must satisfy `scrollWidth <= clientWidth + 1`. Exclude deliberate inner horizontal scrollers from that rule. |
| Select migration | Confirm the expected count before measuring. Check absolute height and sibling difference ≤2px, .kakeibo-select and all four chevron edges. Exercise keyboard selection and verify the saved value. In loading, empty and invalid states verify disabled, aria-invalid and that aria-describedby references the visible notice or error. |
| Review rows | Move the pointer on and off a focused, selected row with an AI suggestion. Check that keyboard focus, selection and the suggestion remain distinguishable. Distinguish a suggestion from confirmation. Verify row errors and the affected count after filtering. |
| Menu | Open with Enter, navigate with arrows, Escape back to trigger, reopen and Tab out. Confirm dismissal on Tab and outside click, no lingering overlay and working actions. Prefer Headless UI. |
| Navigation | Open the same route with a changed query, reload the deep link, check content, URL and hydration errors. Test Back, reset sensitive drafts and compare sticky rail position across long and short sections. |

Example for the protected shell in Playwright. Find the overflowing child and retest after wrapping it. Hiding overflow can conceal unreachable actions.

```ts
for (const region of [page.locator("html"), page.getByTestId("app-shell")]) {
  await expect(region).toBeVisible();
  expect(await region.evaluate(el => el.scrollWidth - el.clientWidth)).toBeLessThanOrEqual(1);
}
```

For code changes, add a failing regression test first. Run [frontend verification](../../../docs/40_standards/frontend/architecture-and-verification-policy.md) and repeat the rendered checks on affected routes. Report skipped checks and residual risk. For skill maintenance see [evals](evals/README.md).
