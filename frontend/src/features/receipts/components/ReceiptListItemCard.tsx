"use client";

import { ChevronRight, FileText } from "lucide-react";
import { useState } from "react";
import { useI18n } from "../../../components/i18n-provider";
import { Button, buttonClassName } from "../../../components/ui/button";
import type { ReceiptSummary } from "../model";
import { formatReceiptStatus, statusBadgeClass } from "../status";

export function ReceiptListItemCard({
  receipt,
  onOpen,
  selected,
  onSelect,
}: {
  receipt: ReceiptSummary;
  onOpen: (id: string) => void;
  selected: boolean;
  onSelect: (id: string, selected: boolean) => void;
}) {
  const { lang, t } = useI18n();
  const [invalidImage, setInvalidImage] = useState<string | null>(null);
  const { id, status, thumbnailUrl, totalAmount, currency, transactionDate } = receipt;
  const title = receipt.merchantName || receipt.fileName || t("receiptOcr.list.unnamed");
  const action =
    status === "REVIEW_READY"
      ? t("receiptOcr.list.reviewAction")
      : status === "POSTED"
        ? t("receiptOcr.list.transactionAction")
        : t("receiptOcr.inbox.openDetail");
  const validCurrency = currency && /^[A-Z]{3}$/.test(currency);
  const numericAmount =
    totalAmount !== null && Number.isFinite(Number(totalAmount))
      ? new Intl.NumberFormat(
          lang,
          validCurrency ? { style: "currency", currency } : { style: "decimal" },
        ).format(Number(totalAmount))
      : null;
  const amount = numericAmount && currency && !validCurrency ? `${numericAmount} ${currency}` : numericAmount;
  const date = transactionDate ? new Date(`${transactionDate}T00:00:00Z`) : null;
  const dateLabel =
    date && Number.isFinite(date.getTime())
      ? new Intl.DateTimeFormat(lang, { dateStyle: "medium", timeZone: "UTC" }).format(date)
      : null;

  return (
    <li
      data-testid={`receipt-card-${id}`}
      className={`grid grid-cols-[auto_minmax(0,1fr)_minmax(0,auto)] items-center gap-x-2 gap-y-1 rounded-xl px-2 py-3 sm:grid-cols-[auto_minmax(0,1fr)_minmax(0,auto)_auto] sm:gap-x-3 sm:px-4 ${selected ? "bg-[var(--color-primary-50)]" : "hover:bg-[var(--color-surface-muted)]"}`}
    >
      <label className="flex size-11 shrink-0 items-center justify-center">
        <input
          type="checkbox"
          className="size-5 accent-[var(--color-primary-800)]"
          aria-label={t("receiptOcr.list.selectReceipt", { name: title })}
          checked={selected}
          disabled={status === "POSTED" || status === "CANCELLED"}
          onChange={(event) => onSelect(id, event.target.checked)}
        />
      </label>
      <button
        type="button"
        onClick={() => onOpen(id)}
        className={buttonClassName({
          variant: "ghost",
          className: "h-auto min-w-0 justify-start gap-2.5 px-1 py-1 text-left",
        })}
      >
        <span className="flex size-12 shrink-0 items-center justify-center overflow-hidden rounded-lg bg-[var(--color-surface-muted)] sm:size-14">
          {thumbnailUrl && thumbnailUrl !== invalidImage ? (
            // eslint-disable-next-line @next/next/no-img-element
            <img
              src={thumbnailUrl}
              alt=""
              width={56}
              height={56}
              loading="lazy"
              decoding="async"
              onError={() => setInvalidImage(thumbnailUrl)}
              className="size-full object-cover object-top"
            />
          ) : (
            <FileText aria-hidden="true" className="size-5 text-[var(--color-text-muted)]" />
          )}
        </span>
        <span className="block min-w-0">
          <span
            className="block truncate text-[15px] font-semibold text-[var(--color-text-strong)]"
            title={title}
          >
            {title}
          </span>
          {dateLabel && (
            <time
              dateTime={transactionDate ?? undefined}
              className="block truncate text-xs font-normal text-[var(--color-text-muted)]"
            >
              {dateLabel}
            </time>
          )}
        </span>
      </button>
      <div className="min-w-0 text-right">
        {amount && (
          <p
            title={amount}
            className="truncate text-sm font-semibold tabular-nums text-[var(--color-text-strong)]"
          >
            {amount}
          </p>
        )}
        <span
          className={`inline-block rounded-full px-2 py-0.5 text-xs font-medium ${statusBadgeClass(status)}`}
        >
          {formatReceiptStatus(status, t)}
        </span>
      </div>
      <div className="col-span-2 col-start-2 flex min-w-0 items-center justify-end gap-1 sm:col-span-1 sm:col-start-auto">
        <Button
          type="button"
          variant="ghost"
          size="lg"
          className="max-w-full !whitespace-normal text-left !h-auto min-h-11 !px-2 py-1 !text-[var(--color-primary-800)]"
          onClick={() => onOpen(id)}
        >
          {action}
          <ChevronRight aria-hidden="true" className="size-4 shrink-0" />
        </Button>
      </div>
    </li>
  );
}
