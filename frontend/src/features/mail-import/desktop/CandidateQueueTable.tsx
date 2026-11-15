"use client";

import { useI18n } from "../../../components/i18n-provider";
import { CandidateRow } from "../MailCandidateQueueItems";
import type { MailQueueViewProps } from "../mail-import-format";

/**
 * PC-only mail candidate review table without responsive mobile card duplication.
 */
export function MailQueueDesktopTable({
  items,
  selected,
  busy,
  accounts,
  categories,
  jpyAccounts,
  onToggleAll,
  onToggleItem,
  onAccountChange,
  onCategoryChange,
  onReview,
  onAction,
  onDiscard,
}: MailQueueViewProps) {
  const { t } = useI18n();

  return (
    <div data-layout="mail-queue-desktop-table" className="mt-4 overflow-x-auto">
      <table className="w-full text-left">
        <thead className="body-sm border-b border-[var(--color-border-default)] text-[var(--color-text-muted)]">
          <tr>
            <th className="py-2.5 w-16">
              <label className="inline-flex items-center gap-1.5">
                <input
                  type="checkbox"
                  checked={selected.size === items.length && items.length > 0}
                  onChange={onToggleAll}
                  aria-label={t("mailImport.queue.select")}
                />
                <span>{t("mailImport.queue.select")}</span>
              </label>
            </th>
            <th className="py-2.5 w-28">{t("mailImport.detail.date")}</th>
            <th className="py-2.5 min-w-[140px]">{t("mailImport.detail.merchant")}</th>
            <th className="py-2.5 w-44">{t("mailImport.detail.account")}</th>
            <th className="py-2.5 w-40">{t("mailImport.detail.category")}</th>
            <th className="py-2.5 text-right w-28">{t("mailImport.detail.amount")}</th>
            <th className="py-2.5 text-right min-w-[280px]">{t("mailImport.queue.actions")}</th>
          </tr>
        </thead>
        <tbody>
          {items.map((item) => (
            <CandidateRow
              key={item.id}
              item={item}
              selected={selected.has(item.id)}
              busy={busy}
              accounts={accounts}
              categories={categories}
              jpyAccounts={jpyAccounts}
              onToggle={() => onToggleItem(item.id)}
              onAccountChange={(accId) => onAccountChange(item.id, accId)}
              onCategoryChange={(catId) => onCategoryChange(item.id, catId)}
              onReview={() => onReview(item)}
              onAction={(action) => onAction(item, action)}
              onDiscard={() => onDiscard(item)}
              t={t}
            />
          ))}
        </tbody>
      </table>
    </div>
  );
}
