"use client";

import React from "react";
import { ArrowDownLeft, ArrowUpRight } from "lucide-react";
import { useI18n } from "../../../components/i18n-provider";

export type ConvertedTransferBadgeProps = {
  originKind?: string | null;
  originTransferDirection?: string | null;
  originAccountName?: string | null;
};

/**
 * Visual badge and tooltip indicating a transaction was converted from a transfer
 * involving a permanently deleted account.
 */
export function ConvertedTransferBadge({
  originKind,
  originTransferDirection,
  originAccountName,
}: ConvertedTransferBadgeProps) {
  const { t } = useI18n();

  if (originKind !== "account_deletion_transfer") return null;

  const isIn = originTransferDirection === "in";
  const DirectionIcon = isIn ? ArrowDownLeft : ArrowUpRight;

  const tooltip = originAccountName
    ? isIn
      ? t("transactions.convertedTransfer.fromDeletedWallet", { name: originAccountName })
      : t("transactions.convertedTransfer.toDeletedWallet", { name: originAccountName })
    : t("transactions.convertedTransfer.badge");

  return (
    <span
      className="inline-flex shrink-0 items-center gap-1 rounded-full border border-[var(--color-border-subtle)] bg-[var(--color-surface-muted)] px-2 py-0.5 text-[11px] font-medium leading-4 text-[var(--color-text-muted)]"
      title={tooltip}
      data-testid="converted-transfer-badge"
    >
      <DirectionIcon className="h-3 w-3" />
      <span>{t("transactions.convertedTransfer.badge")}</span>
    </span>
  );
}
