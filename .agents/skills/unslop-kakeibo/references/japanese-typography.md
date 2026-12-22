# Japanese screen review

Check an actual Japanese screen with synthetic content at desktop and narrow widths. A passing translation-key test gives no evidence about font selection, punctuation or wrapping.

## Verify the glyphs

1. Switch to Japanese and reload. Check the resulting root `lang="ja"` after hydration and after changing languages in the [locale provider](../../../../frontend/src/components/i18n-provider.tsx).
2. Compare the [font configuration](../../../../frontend/src/app/layout.tsx) with the [Japanese CSS](../../../../frontend/src/app/globals.css). Kakeibo requests Noto Sans JP at 400, 500 and 700. A requested CSS weight of 600 does not establish that a 600 face is loaded.
3. Inspect **Rendered Fonts** in browser developer tools for actual kana and kanji in the affected element. Check the font request and computed styles after fonts settle. A family name in CSS, a Latin sample or a successful download alone cannot identify the font used for Japanese glyphs. Record any fallback and test its effect before calling it a defect.

## Compare at reading size

- Use upright text. Start with a loaded regular weight for body copy and try a loaded medium or bold weight for emphasis. Check that dense glyphs remain legible and that line height and tracking leave enough space.
- Keep a short label such as `保存` free of a sentence-ending period. Preserve Japanese punctuation in a full message such as `金額を入力してください。` Check both visible copy and accessible names.
- Resize around the failure width. Inspect closing punctuation at line starts and opening brackets at line ends. Compare `line-break: strict` on the Japanese text when needed. Check inherited break rules and avoid forcing every Japanese string to break anywhere.
- Test a long merchant name beside a signed yen amount. Allow the name to wrap while the sign, digits and currency stay readable together. Verify the amount and the action remain visible at 390px and at the reported width.
- Compare the same interaction in Vietnamese and English. Report which viewport, glyphs and font were actually inspected. Without a render, describe how to verify the issue and leave the cause open.
