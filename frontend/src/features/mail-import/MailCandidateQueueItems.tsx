"use client";

import { Button } from "../../components/button";
import { Badge } from "../../components/ui/badge";
import { Surface } from "../../components/ui/surface";
import type { MailCandidate, MailImportAccount, MailImportCategory } from "./mail-import-types";

export type CandidateRowProps = {
  item: MailCandidate;
  selected: boolean;
  busy: boolean;
  accounts: MailImportAccount[];
  categories: MailImportCategory[];
  jpyAccounts: MailImportAccount[];
  onToggle: () => void;
  onAccountChange: (accountId: string) => void;
  onCategoryChange: (categoryId: string | null) => void;
  onReview: () => void;
  onAction: (action: "confirm" | "defer" | "reopen") => void;
  onDiscard: () => void;
  t: (key: string, params?: Record<string, string | number>) => string;
};

function AiCategoryBadge({
  item,
  t,
}: {
  item: MailCandidate;
  t: (key: string, params?: Record<string, string | number>) => string;
}) {
  if (!item.categoryId || item.categorySuggestionSource !== "GEMINI_DECISION") {
    return null;
  }
  const confidencePercent =
    typeof item.categorySuggestionConfidence === "number"
      ? Math.round(item.categorySuggestionConfidence * 100)
      : null;
  const label =
    confidencePercent !== null
      ? t("mailImport.queue.aiBadgeWithConfidence", { percent: confidencePercent })
      : t("mailImport.queue.aiBadge");
  return (
    <Badge
      tone="info"
      className="text-[10px] py-0 px-1.5 shrink-0"
      title={t("mailImport.queue.aiBadgeTooltip")}
    >
      {label}
    </Badge>
  );
}

export function CandidateRow({
  item,
  selected,
  busy,
  accounts,
  categories,
  jpyAccounts,
  onToggle,
  onAccountChange,
  onCategoryChange,
  onReview,
  onAction,
  onDiscard,
  t,
}: CandidateRowProps) {
  const isReviewable = item.status === "PENDING_REVIEW" || item.status === "DEFERRED";

  return (
    <tr className="body-sm border-b border-[var(--color-border-subtle)] text-[var(--color-text-base)] hover:bg-[var(--color-surface-muted)]/50 transition-colors">
      <td className="py-3">
        <input
          type="checkbox"
          checked={selected}
          onChange={onToggle}
          aria-label={t("mailImport.queue.selectCandidate", { merchant: item.merchant })}
        />
      </td>
      <td className="py-3 text-[var(--color-text-muted)] text-[13px]">{item.transactionDate}</td>
      <td className="py-3">
        <button
          type="button"
          onClick={onReview}
          className="font-medium text-[var(--color-text-strong)] hover:text-[var(--color-primary-700)] hover:underline text-left transition-colors truncate max-w-[200px] block"
          aria-label={`${t("common.edit")}: ${item.merchant}`}
        >
          {item.merchant}
        </button>
      </td>
      <td className="py-3">
        {isReviewable ? (
          <select
            aria-label={`${t("mailImport.detail.account")} (${item.merchant})`}
            value={item.accountId || ""}
            onChange={(e) => onAccountChange(e.target.value)}
            className="h-8 w-full rounded-[8px] border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-2 text-[12px] text-[var(--color-text-strong)] focus:outline-none focus:ring-1 focus:ring-[var(--color-primary-500)]"
          >
            <option value="">{t("mailImport.detail.chooseAccount")}</option>
            {jpyAccounts.map((account) => (
              <option key={account.id} value={account.id}>
                {account.name}
              </option>
            ))}
          </select>
        ) : (
          <span className="text-[12px] text-[var(--color-text-muted)] truncate block">
            {accounts.find((a) => a.id === item.accountId)?.name || item.accountId || "-"}
          </span>
        )}
      </td>
      <td className="py-3">
        {isReviewable ? (
          <div className="flex flex-col gap-1">
            <select
              aria-label={`${t("mailImport.detail.category")} (${item.merchant})`}
              value={item.categoryId || ""}
              onChange={(e) => onCategoryChange(e.target.value || null)}
              className="h-8 w-full rounded-[8px] border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-2 text-[12px] text-[var(--color-text-strong)] focus:outline-none focus:ring-1 focus:ring-[var(--color-primary-500)]"
            >
              <option value="">{t("common.none")}</option>
              {categories.map((category) => (
                <option key={category.id} value={category.id}>
                  {category.name}
                </option>
              ))}
            </select>
            <AiCategoryBadge item={item} t={t} />
          </div>
        ) : (
          <span className="text-[12px] text-[var(--color-text-muted)] truncate block">
            {categories.find((c) => c.id === item.categoryId)?.name || "-"}
          </span>
        )}
      </td>
      <td className="py-3 text-right tabular-nums font-mono font-medium text-[var(--color-text-strong)]">
        ¥{item.amount.toLocaleString()}
      </td>
      <td className="py-3 text-right">
        <div className="flex items-center justify-end gap-1.5">
          {item.status === "PENDING_REVIEW" ? (
            <>
              <Button
                size="sm"
                loading={busy}
                onClick={() => onAction("confirm")}
                className="h-8 px-2.5 text-[12px]"
              >
                {t("mailImport.detail.confirm")}
              </Button>
              <Button
                size="sm"
                variant="secondary"
                loading={busy}
                onClick={() => onAction("defer")}
                className="h-8 px-2.5 text-[12px]"
              >
                {t("mailImport.detail.defer")}
              </Button>
              <Button
                size="sm"
                variant="secondary"
                loading={busy}
                onClick={onDiscard}
                className="h-8 px-2.5 text-[12px]"
              >
                {t("mailImport.detail.discard")}
              </Button>
              <Button
                size="sm"
                variant="secondary"
                loading={busy}
                onClick={onReview}
                className="h-8 px-2 text-[12px]"
                aria-label={`${t("common.edit")} ${item.merchant}`}
              >
                {t("common.edit")}
              </Button>
            </>
          ) : item.status === "DEFERRED" ? (
            <>
              <Button
                size="sm"
                loading={busy}
                onClick={() => onAction("confirm")}
                className="h-8 px-2.5 text-[12px]"
              >
                {t("mailImport.detail.confirm")}
              </Button>
              <Button
                size="sm"
                variant="secondary"
                loading={busy}
                onClick={onDiscard}
                className="h-8 px-2.5 text-[12px]"
              >
                {t("mailImport.detail.discard")}
              </Button>
              <Button
                size="sm"
                variant="secondary"
                loading={busy}
                onClick={onReview}
                className="h-8 px-2 text-[12px]"
                aria-label={`${t("common.edit")} ${item.merchant}`}
              >
                {t("common.edit")}
              </Button>
            </>
          ) : item.status === "DISCARDED" ? (
            <>
              <Button
                size="sm"
                variant="secondary"
                loading={busy}
                onClick={() => onAction("reopen")}
                className="h-8 px-2.5 text-[12px]"
              >
                {t("mailImport.detail.reopen")}
              </Button>
              <Button
                size="sm"
                variant="secondary"
                loading={busy}
                onClick={onReview}
                className="h-8 px-2 text-[12px]"
                aria-label={`${t("common.edit")} ${item.merchant}`}
              >
                {t("common.edit")}
              </Button>
            </>
          ) : (
            <>
              <Badge tone="success" className="text-[10px] py-0.5 px-2">
                {t(`mailImport.queue.statuses.${item.status}`)}
              </Badge>
              <Button
                size="sm"
                variant="secondary"
                loading={busy}
                onClick={onReview}
                className="h-8 px-2 text-[12px]"
                aria-label={`${t("common.edit")} ${item.merchant}`}
              >
                {t("common.edit")}
              </Button>
            </>
          )}
        </div>
      </td>
    </tr>
  );
}

export function CandidateMobileCard({
  item,
  selected,
  busy,
  categories,
  jpyAccounts,
  onToggle,
  onAccountChange,
  onCategoryChange,
  onReview,
  onAction,
  onDiscard,
  t,
}: Omit<CandidateRowProps, "accounts">) {
  return (
    <Surface padding="md" className="border border-[var(--color-border-subtle)] space-y-3">
      <div className="flex items-start justify-between gap-3">
        <label className="flex items-start gap-3 min-w-0">
          <input
            aria-label={t("mailImport.queue.selectCandidate", { merchant: item.merchant })}
            type="checkbox"
            checked={selected}
            onChange={onToggle}
            className="mt-1"
          />
          <div className="min-w-0">
            <button
              type="button"
              onClick={onReview}
              className="title-sm text-[var(--color-text-strong)] hover:underline truncate block text-left"
            >
              {item.merchant}
            </button>
            <span className="body-sm text-[var(--color-text-muted)] block mt-0.5">
              {item.transactionDate}
            </span>
          </div>
        </label>
        <span className="font-mono font-semibold text-[15px] tabular-nums text-[var(--color-text-strong)] shrink-0">
          ¥{item.amount.toLocaleString()}
        </span>
      </div>

      {item.status === "PENDING_REVIEW" || item.status === "DEFERRED" ? (
        <div className="grid grid-cols-1 sm:grid-cols-2 gap-2 pt-2 border-t border-[var(--color-border-subtle)]">
          <div>
            <label className="text-[11px] font-medium text-[var(--color-text-muted)] block mb-1">
              {t("mailImport.detail.account")}
            </label>
            <select
              aria-label={`${t("mailImport.detail.account")} (${item.merchant})`}
              value={item.accountId || ""}
              onChange={(e) => onAccountChange(e.target.value)}
              className="h-9 w-full rounded-[8px] border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-2 text-[13px] text-[var(--color-text-strong)]"
            >
              <option value="">{t("mailImport.detail.chooseAccount")}</option>
              {jpyAccounts.map((account) => (
                <option key={account.id} value={account.id}>
                  {account.name}
                </option>
              ))}
            </select>
          </div>
          <div>
            <div className="flex items-center justify-between gap-1.5 mb-1">
              <label className="text-[11px] font-medium text-[var(--color-text-muted)] block">
                {t("mailImport.detail.category")}
              </label>
              <AiCategoryBadge item={item} t={t} />
            </div>
            <select
              aria-label={`${t("mailImport.detail.category")} (${item.merchant})`}
              value={item.categoryId || ""}
              onChange={(e) => onCategoryChange(e.target.value || null)}
              className="h-9 w-full rounded-[8px] border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-2 text-[13px] text-[var(--color-text-strong)]"
            >
              <option value="">{t("common.none")}</option>
              {categories.map((category) => (
                <option key={category.id} value={category.id}>
                  {category.name}
                </option>
              ))}
            </select>
          </div>
        </div>
      ) : null}

      <div className="flex flex-wrap items-center gap-2 pt-2 border-t border-[var(--color-border-subtle)]">
        {item.status === "PENDING_REVIEW" ? (
          <>
            <Button
              size="sm"
              loading={busy}
              onClick={() => onAction("confirm")}
              className="h-8 px-3 text-[13px]"
            >
              {t("mailImport.detail.confirm")}
            </Button>
            <Button
              size="sm"
              variant="secondary"
              loading={busy}
              onClick={() => onAction("defer")}
              className="h-8 px-3 text-[13px]"
            >
              {t("mailImport.detail.defer")}
            </Button>
            <Button
              size="sm"
              variant="secondary"
              loading={busy}
              onClick={onDiscard}
              className="h-8 px-3 text-[13px]"
            >
              {t("mailImport.detail.discard")}
            </Button>
            <Button
              size="sm"
              variant="secondary"
              loading={busy}
              onClick={onReview}
              className="h-8 px-3 text-[13px]"
              aria-label={`${t("common.edit")} ${item.merchant}`}
            >
              {t("common.edit")}
            </Button>
          </>
        ) : item.status === "DEFERRED" ? (
          <>
            <Button
              size="sm"
              loading={busy}
              onClick={() => onAction("confirm")}
              className="h-8 px-3 text-[13px]"
            >
              {t("mailImport.detail.confirm")}
            </Button>
            <Button
              size="sm"
              variant="secondary"
              loading={busy}
              onClick={onDiscard}
              className="h-8 px-3 text-[13px]"
            >
              {t("mailImport.detail.discard")}
            </Button>
            <Button
              size="sm"
              variant="secondary"
              loading={busy}
              onClick={onReview}
              className="h-8 px-3 text-[13px]"
              aria-label={`${t("common.edit")} ${item.merchant}`}
            >
              {t("common.edit")}
            </Button>
          </>
        ) : item.status === "DISCARDED" ? (
          <>
            <Button
              size="sm"
              variant="secondary"
              loading={busy}
              onClick={() => onAction("reopen")}
              className="h-8 px-3 text-[13px]"
            >
              {t("mailImport.detail.reopen")}
            </Button>
            <Button
              size="sm"
              variant="secondary"
              loading={busy}
              onClick={onReview}
              className="h-8 px-3 text-[13px]"
              aria-label={`${t("common.edit")} ${item.merchant}`}
            >
              {t("common.edit")}
            </Button>
          </>
        ) : (
          <>
            <Badge tone="success">{t(`mailImport.queue.statuses.${item.status}`)}</Badge>
            <Button
              size="sm"
              variant="secondary"
              loading={busy}
              onClick={onReview}
              className="h-8 px-3 text-[13px]"
              aria-label={`${t("common.edit")} ${item.merchant}`}
            >
              {t("common.edit")}
            </Button>
          </>
        )}
      </div>
    </Surface>
  );
}
