"use client";

import type { ReactNode } from "react";
import { Check, Pencil, Trash2 } from "lucide-react";
import { Button } from "../../../components/button";
import { useI18n } from "../../../components/i18n-provider";
import { ActionMenu } from "../../../components/ui/action-menu";
import { BudgetProgress, type BudgetProgressStatus } from "../../../components/ui/budget-progress";
import { getCategoryIcon } from "../../../lib/category-icons";
import { formatNumberAmount } from "../../../lib/money-format";

export type BudgetCategoryRow = {
  categoryId: string;
  categoryName: string;
  categoryIcon: string;
  categoryColor: string;
  amount: number;
  spent: number;
  remaining: number;
  percentage: number;
  hasBudget: boolean;
};

export type BudgetCardSharedProps = {
  row: BudgetCategoryRow;
  draftAmount: string;
  fractionDigits: number;
  inputPlaceholder: string;
  quickAdjustValues: number[];
  isSaving: boolean;
  isSuccessSaved: boolean;
  isHighlighted: boolean;
  onSave: () => void;
  onDraftChange: (next: string) => void;
  onQuickAdjust: (delta: number) => void;
  onUseSpent: () => void;
  onEditCategory: () => void;
  onClearBudget: () => void;
  onDeleteCategory: () => void;
};

function fmt(value: number) {
  return formatNumberAmount(Number(value || 0));
}

export function buildBudgetRowActionItems(
  rowActionHandlers: Pick<
    BudgetCardSharedProps,
    "onEditCategory" | "onClearBudget" | "onDeleteCategory"
  >,
  t: (key: string) => string,
) {
  return [
    {
      label: t("common.edit"),
      icon: Pencil,
      onClick: rowActionHandlers.onEditCategory,
    },
    {
      label: t("budgetsPage.removeBudget"),
      onClick: rowActionHandlers.onClearBudget,
    },
    {
      label: t("transactions.buttons.delete"),
      icon: Trash2,
      variant: "danger" as const,
      onClick: rowActionHandlers.onDeleteCategory,
    },
  ];
}

export function BudgetRowMenu(props: {
  testId?: string;
  onEditCategory: () => void;
  onClearBudget: () => void;
  onDeleteCategory: () => void;
}) {
  const { t } = useI18n();
  return (
    <div data-testid={props.testId}>
      <ActionMenu items={buildBudgetRowActionItems(props, t)} />
    </div>
  );
}

/**
 * Shared category badge, KPI summary strip, and budget utilization bar used by both PC and Mobile cards.
 */
export function BudgetCategoryOverview({
  row,
  headerAction,
}: {
  row: BudgetCategoryRow;
  headerAction?: ReactNode;
}) {
  const { t } = useI18n();
  const CategoryIcon = getCategoryIcon(row.categoryIcon);
  const status: BudgetProgressStatus =
    row.percentage > 100 ? "over" : row.percentage > 70 ? "warning" : "healthy";
  const statusLabel =
    row.percentage > 100
      ? t("budgetsPage.status.overBudget")
      : row.percentage > 70
        ? t("budgetsPage.status.warningZone")
        : t("budgetsPage.status.healthy");

  return (
    <div className="flex-1 space-y-3">
      <div className="flex items-center justify-between">
        <div className="flex items-center gap-2.5">
          <span
            className="inline-flex h-9 w-9 items-center justify-center rounded-[10px] border border-[var(--color-border-subtle)]"
            style={{
              backgroundColor: row.categoryColor
                ? `${row.categoryColor}18`
                : "var(--color-surface-muted)",
            }}
          >
            <CategoryIcon
              className="h-4.5 w-4.5"
              style={{ color: row.categoryColor || "var(--color-primary-600)" }}
            />
          </span>
          <span className="text-base font-bold text-[var(--color-text-strong)]">
            {row.categoryName}
          </span>
        </div>

        {headerAction}
      </div>

      <div className="grid grid-cols-3 gap-2">
        <div className="rounded-[12px] border border-[var(--color-border-subtle)] bg-[var(--color-surface-muted)] px-3 py-2">
          <p className="text-[11px] font-semibold uppercase tracking-[0.08em] text-[var(--color-text-muted)]">
            {t("budgetsPage.budgetLabel")}
          </p>
          <p className="mt-0.5 text-sm font-bold text-[var(--color-text-strong)]">
            {fmt(row.amount)}
          </p>
        </div>
        <div className="rounded-[12px] border border-[var(--color-border-subtle)] bg-[var(--color-surface-muted)] px-3 py-2">
          <p className="text-[11px] font-semibold uppercase tracking-[0.08em] text-[var(--color-text-muted)]">
            {t("budgetsPage.spent")}
          </p>
          <p className="mt-0.5 text-sm font-bold text-[var(--color-text-strong)]">
            {fmt(row.spent)}
          </p>
        </div>
        <div className="rounded-[12px] border border-[var(--color-border-subtle)] bg-[var(--color-surface-muted)] px-3 py-2">
          <p className="text-[11px] font-semibold uppercase tracking-[0.08em] text-[var(--color-text-muted)]">
            {t("budgetsPage.remaining")}
          </p>
          <p
            className={`mt-0.5 text-sm font-bold ${
              row.remaining < 0
                ? "text-[var(--color-error-700)]"
                : "text-[var(--color-text-strong)]"
            }`}
          >
            {fmt(row.remaining)}
          </p>
        </div>
      </div>

      <BudgetProgress
        percentage={row.percentage}
        status={status}
        label={t("budgetsPage.usage")}
        statusLabel={statusLabel}
        meta={
          <div className="flex items-center justify-between text-[10px] font-medium text-[var(--color-text-muted)]">
            <span>0%</span>
            <span>{row.percentage.toFixed(1)}%</span>
            <span>100%</span>
          </div>
        }
      />
    </div>
  );
}

/**
 * Shared budget amount editor panel with quick-adjust presets.
 */
export function BudgetDraftEditor({
  row,
  draftAmount,
  fractionDigits,
  inputPlaceholder,
  quickAdjustValues,
  isSaving,
  isSuccessSaved,
  onDraftChange,
  onQuickAdjust,
  onUseSpent,
  headerAction,
  panelClassName,
}: {
  row: BudgetCategoryRow;
  draftAmount: string;
  fractionDigits: number;
  inputPlaceholder: string;
  quickAdjustValues: number[];
  isSaving: boolean;
  isSuccessSaved: boolean;
  onDraftChange: (next: string) => void;
  onQuickAdjust: (delta: number) => void;
  onUseSpent: () => void;
  headerAction?: ReactNode;
  panelClassName?: string;
}) {
  const { t } = useI18n();

  return (
    <div
      className={`rounded-[14px] border border-[var(--color-border-subtle)] bg-[var(--color-surface-muted)] p-3 ${panelClassName ?? ""}`}
    >
      <div className="flex items-center justify-between">
        <p className="text-[11px] font-semibold uppercase tracking-[0.08em] text-[var(--color-text-muted)]">
          {t("budgetsPage.editBudget")}
        </p>
        {headerAction}
      </div>

      <div className="mt-2 flex gap-2">
        <input
          type="text"
          data-testid={`budget-input-${row.categoryId}`}
          inputMode={fractionDigits === 0 ? "numeric" : "decimal"}
          value={draftAmount}
          onChange={(event) => onDraftChange(event.target.value)}
          placeholder={inputPlaceholder}
          disabled={isSaving}
          className="w-full rounded-[10px] border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-3 py-1.5 text-sm text-[var(--color-text-strong)] outline-none transition focus:border-[var(--color-primary-400)] focus:ring-4 focus:ring-[var(--focus-ring)]"
        />
        <Button type="submit" size="sm" disabled={isSaving}>
          {isSuccessSaved ? <Check className="h-4 w-4" aria-hidden="true" /> : t("budgetsPage.update")}
        </Button>
      </div>

      <div className="mt-2 flex flex-wrap gap-1">
        {quickAdjustValues.map((value) => (
          <button
            key={value}
            type="button"
            onClick={() => onQuickAdjust(value)}
            disabled={isSaving}
            className="rounded-[6px] border border-[var(--color-border-subtle)] bg-[var(--color-surface-default)] px-2 py-0.5 text-[11px] font-semibold text-[var(--color-text-base)] transition hover:border-[var(--color-primary-300)] hover:bg-[var(--color-primary-50)] hover:text-[var(--color-primary-700)]"
          >
            +{value >= 1000 ? `${value / 1000}K` : value}
          </button>
        ))}
        <button
          type="button"
          onClick={onUseSpent}
          disabled={isSaving}
          className="rounded-[6px] border border-[var(--color-success-200)] bg-[var(--color-success-50)] px-2 py-0.5 text-[11px] font-semibold text-[var(--color-success-700)] transition hover:bg-[var(--color-success-100)]"
        >
          {t("budgetsPage.useSpent")}
        </button>
      </div>
    </div>
  );
}
