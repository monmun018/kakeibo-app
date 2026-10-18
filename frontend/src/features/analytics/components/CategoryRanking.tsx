"use client";

import Link from "next/link";
import React from "react";
import { formatMoney } from "../../../lib/money-format";
import type { Translate } from "../../../lib/api-error";
import { EmptyState } from "../../../components/ui/empty-state";
import { cn } from "../../../lib/cn";
import { getCategoryIcon } from "../../../lib/category-icons";
import {
  buildCategoryRanking,
  type CategoryRankingItem,
} from "../dashboard-overview-model";
import type { DashboardData } from "../model";

/**
 * Props for {@link CategoryRanking}.
 */
export type CategoryRankingProps = {
  /** Dashboard aggregated dataset. */
  data: DashboardData;
  /** Primary reporting/base currency. */
  currency: string;
  /** Localization translator. */
  t: Translate;
  /** Optional callback when a category row is activated for transaction drill-down. */
  onSelectCategory?: (category: CategoryRankingItem) => void;
  /** Currently selected category identifier for active focus styling. */
  selectedCategoryId?: string | null;
  /** Additional container classes. */
  className?: string;
};

function formatAmount(value: number, currency: string) {
  return formatMoney(value, currency);
}

function SectionHeader({
  title,
  description,
  action,
}: {
  title: string;
  description?: string;
  action?: React.ReactNode;
}) {
  return (
    <div className="flex items-start justify-between gap-3">
      <div>
        <h2 className="title-lg text-[var(--color-text-strong)]">{title}</h2>
        {description ? <p className="body-sm mt-0.5 text-[var(--color-text-muted)]">{description}</p> : null}
      </div>
      {action}
    </div>
  );
}

function Empty({ label }: { label: string }) {
  return (
    <EmptyState
      variant="compact"
      className="mt-3 rounded-[14px] border border-dashed border-[var(--color-border-default)] bg-[var(--color-surface-muted)]"
      title={label}
    />
  );
}

/**
 * Renders the top-spending category ranking card with interactive drill-down buttons.
 * Preserves category color, progress bar proportions, and accessible name labels.
 */
export function CategoryRanking({
  data,
  currency,
  t,
  onSelectCategory,
  selectedCategoryId,
  className = "",
}: CategoryRankingProps) {
  const rankingCurrency = data.monthly.baseCurrency || currency;
  const items = buildCategoryRanking(data.monthly.categoryRankingInBase, data.categories);

  return (
    <section
      data-dashboard-section="category-ranking"
      className={cn(
        "rounded-[18px] border border-[var(--color-border-subtle)] bg-[var(--color-surface-default)] px-4 py-4 sm:px-5 shadow-[var(--shadow-soft)]",
        className,
      )}
    >
      <SectionHeader
        title={t("dashboardOverview.categoryRanking")}
        description={t("dashboardOverview.categoryRankingDescription")}
        action={
          <Link href="/budgets" className="label-md shrink-0 text-[var(--color-primary-800)] hover:underline">
            {t("dashboardOverview.manage")}
          </Link>
        }
      />
      {items.length === 0 ? (
        <Empty label={t("dashboardOverview.noCategoryData")} />
      ) : (
        <ol className="mt-4 space-y-2">
          {items.map((item, index) => {
            const isInteractive = Boolean(onSelectCategory);
            const isSelected = selectedCategoryId === item.id;
            const CategoryIcon = getCategoryIcon(item.icon);
            const formattedAmount = formatAmount(item.amount, rankingCurrency);
            const percentage = Math.round(item.share * 100);
            const accessibleLabel = `${index + 1}. ${item.name}, ${formattedAmount}, ${percentage}%`;

            const content = (
              <>
                <div className="flex items-center justify-between gap-3">
                  <div className="flex min-w-0 items-center gap-2.5">
                    <span
                      data-testid="category-ranking-icon"
                      className="inline-flex h-8 w-8 shrink-0 items-center justify-center rounded-[10px] border border-[var(--color-border-subtle)]"
                      style={{
                        backgroundColor: item.color ? `${item.color}18` : "var(--color-surface-muted)",
                      }}
                    >
                      <CategoryIcon
                        className="h-4 w-4"
                        style={{ color: item.color || "var(--color-primary-600)" }}
                      />
                    </span>
                    <span className="title-sm min-w-0 truncate text-[var(--color-text-strong)] group-hover:text-[var(--color-primary-800)]">
                      {index + 1}. {item.name}
                    </span>
                  </div>
                  <span className="label-md shrink-0 font-semibold text-[var(--color-text-strong)]">
                    {formattedAmount}
                  </span>
                </div>
                <div className="mt-1.5 flex items-center gap-3">
                  <div className="h-2 flex-1 overflow-hidden rounded-full bg-[var(--color-surface-muted)]">
                    <div
                      className="h-full rounded-full bg-[var(--color-primary-600)] transition-all"
                      style={{
                        width: `${Math.max(2, item.share * 100)}%`,
                        backgroundColor: item.color || undefined,
                      }}
                    />
                  </div>
                  <span className="supporting-text w-10 text-right text-[var(--color-text-muted)]">
                    {percentage}%
                  </span>
                </div>
              </>
            );

            return (
              <li key={item.id}>
                {isInteractive ? (
                  <button
                    type="button"
                    onClick={() => onSelectCategory?.(item)}
                    aria-label={accessibleLabel}
                    className={cn(
                      "group w-full rounded-[14px] p-2 text-left transition hover:bg-[var(--color-surface-muted)] focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[var(--focus-ring)] cursor-pointer",
                      isSelected ? "bg-[var(--color-surface-muted)] ring-1 ring-[var(--color-primary-300)]" : "",
                    )}
                  >
                    {content}
                  </button>
                ) : (
                  <div className="p-2">{content}</div>
                )}
              </li>
            );
          })}
        </ol>
      )}
    </section>
  );
}
