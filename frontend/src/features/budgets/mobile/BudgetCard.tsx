"use client";

import {
  BudgetCategoryOverview,
  BudgetDraftEditor,
  BudgetRowMenu,
  type BudgetCardSharedProps,
} from "../components/BudgetCategoryShared";

/**
 * Mobile-only budgeted category card: stacks category summary above the editor panel and places
 * the single action menu beside the category title.
 */
export function BudgetMobileCard({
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
      <div className="flex flex-col gap-4">
        <BudgetCategoryOverview
          row={row}
          headerAction={
            <BudgetRowMenu
              testId={`budgeted-actions-${row.categoryId}`}
              onEditCategory={onEditCategory}
              onClearBudget={onClearBudget}
              onDeleteCategory={onDeleteCategory}
            />
          }
        />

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
          panelClassName="w-full"
        />
      </div>
    </form>
  );
}
