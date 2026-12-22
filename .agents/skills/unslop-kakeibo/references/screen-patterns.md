# Screen patterns and financial meaning

Choose the row that matches the user's task. Use existing features and data as the boundary of the review. The [UI policy](../../../../docs/40_standards/frontend/ui-ux-language-policy.md) and [table policy](../../../../docs/40_standards/frontend/data-table-policy.md) govern the choice of layout.

| Screen | First question | What to preserve or verify |
| --- | --- | --- |
| Dashboard | What is my financial position or how did this period go? | Choose one overview. Distinguish a balance at a point in time from income, expenses and net flow over a period. Show period and currency, keep existing charts accessible and reserve color for a meaningful comparison. |
| Transaction history | What did I spend recently? | Start with grouped dates, merchant or category and visible signed amounts with currency. Keep search, filters and row actions reachable. Use a table when comparing columns or reviewing a batch is the main job. |
| Rapid entry | How much am I recording? | Keep amount first and account, category, validation and save nearby. Verify keyboard save and the next entry. Extra summary cards can push the input out of reach. |
| Budgets | How much remains for this category this period? | Read the configured limit and actual spend. Distinguish unset, exactly spent and over budget. Name the overrun and preserve the month and currency. Avoid inferring a daily allowance. |
| Calendar | What happened on this date? | Keep the active date, period controls and existing filters understandable while opening and returning from day detail. |
| Settings | Which preference am I changing? | Keep the current section and saved value legible. Test deep links and Back. Ordinary settings need no financial illustration. |
| Receipt, statement or mail review | What source item am I about to record? | Retain evidence, editable fields, validation and confirmation together. Keep column comparison where it helps. Preserve row identity on narrow screens. |

Use the existing [reporting and budgets contract](../../../../knowledge/features/budgets-and-reporting.md). A missing amount, a failed query and a confirmed zero require different presentations. Keep the supplied reporting currency and conversion basis. Do not sum unrelated currencies or treat a transfer as new income.

## Operational review

Check the existing [mail](../../../../knowledge/features/mail-import.md), [receipt](../../../../knowledge/features/receipt-ocr.md) or [statement](../../../../knowledge/features/statement-import.md) workflow before applying any row rule. Use synthetic examples.

- **Pointer and keyboard** — A hover tint can be temporary. Focus needs a visible outline that survives selection. Tab through editable fields on a selected row and check focus after canceling.
- **Selection and provenance** — Give selection an accessible checked state. Keep a text label for a machine suggestion alongside the editable category. A suggestion, a selected row and a confirmed entry mean different things. Verify that all applicable cues can coexist without color.
- **Validation and confirmation** — Show a missing field beside its row. For mail candidates verify a valid JPY account, expense category and positive amount before confirmation. Check both individual and bulk paths. Keep the user's confirmation explicit.
- **Batch scope** — Select two rows, filter one out, then sort or change page. Check the affected IDs, count and total against the confirmation view and existing selection rules. A visible button alone does not establish which rows it will affect. Test cancel without writing real data.
