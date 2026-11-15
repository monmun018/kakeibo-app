"use client";

import {
  BudgetCategoryOverview,
  BudgetDraftEditor,
  BudgetRowMenu,
  type BudgetCardSharedProps,
} from "../components/BudgetCategoryShared";

/**
 * PC-only budgeted category card: displays metrics alongside a fixed-width right editor panel
 * containing the single desktop row action menu (`budgeted-actions-<categoryId>`).
 */
export function BudgetDesktopCard({
  row,
  draftAmount,
  fractionDigits,
  inputPlaceholder,
  quickAdjustValues,
  isSaving,
  isSuccessSaved,
  isHighlighted,
  onSave,
  onDraftChange,
  onQuickAdjust,
  onUseSpent,
  onEditCategory,
  onClearBudget,
  onDeleteCategory,
}: BudgetCardSharedProps) {
  return (
    <form
      onSubmit={(event) => {
        event.preventDefault();
        onSave();
      }}
      className={`rounded-[18px] border bg-[var(--color-surface-default)] p-4 shadow-[var(--shadow-soft)] transition ${
        isHighlighted
          ? "border-[var(--color-success-300)] ring-2 ring-[var(--color-success-100)]"
          : "border-[var(--color-border-subtle)]"
      }`}
    >
      <div className="flex flex-row items-start justify-between gap-4">
        <BudgetCategoryOverview row={row} />

        <BudgetDraftEditor
          row={row}
          draftAmount={draftAmount}
          fractionDigits={fractionDigits}
          inputPlaceholder={inputPlaceholder}
          quickAdjustValues={quickAdjustValues}
          isSaving={isSaving}
          isSuccessSaved={isSuccessSaved}
          onDraftChange={onDraftChange}
          onQuickAdjust={onQuickAdjust}
          onUseSpent={onUseSpent}
          panelClassName="w-72 shrink-0"
          headerAction={
            <BudgetRowMenu
              testId={`budgeted-actions-${row.categoryId}`}
              onEditCategory={onEditCategory}
              onClearBudget={onClearBudget}
              onDeleteCategory={onDeleteCategory}
            />
          }
        />
      </div>
    </form>
  );
}
