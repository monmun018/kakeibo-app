"use client";

import { useI18n } from "../../../components/i18n-provider";
import { CandidateMobileCard } from "../MailCandidateQueueItems";
import type { MailQueueViewProps } from "../mail-import-format";

/**
 * Mobile-only mail candidate review card stack without desktop table markup.
 */
export function MailQueueMobileCards({
  items,
  selected,
  busy,
  categories,
  jpyAccounts,
  onToggleItem,
  onAccountChange,
  onCategoryChange,
  onReview,
  onAction,
  onDiscard,
}: Omit<MailQueueViewProps, "accounts" | "onToggleAll">) {
  const { t } = useI18n();

  return (
    <div data-layout="mail-queue-mobile-cards" className="mt-4 grid gap-3">
      {items.map((item) => (
        <CandidateMobileCard
          key={item.id}
          item={item}
          selected={selected.has(item.id)}
          busy={busy}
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
    </div>
  );
}
