"use client";

import { FileText } from "lucide-react";
import { useState } from "react";
import { useI18n } from "../../../components/i18n-provider";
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
      className={`flex min-w-0 items-stretch rounded-xl ${selected ? "bg-[var(--color-primary-50)]" : "hover:bg-[var(--color-surface-muted)]"}`}
    >
      <label className="flex w-14 shrink-0 items-center justify-center">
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
        className="grid min-w-0 flex-1 grid-cols-[auto_minmax(0,1fr)_minmax(0,auto)] items-center gap-x-3 gap-y-1 rounded-xl py-3 pr-3 text-left focus-visible:outline-none focus-visible:ring-4 focus-visible:ring-inset focus-visible:ring-[var(--focus-ring)] sm:py-4 sm:pr-4 lg:grid-cols-[auto_minmax(0,1fr)_minmax(8rem,0.65fr)_minmax(6rem,0.5fr)_minmax(8rem,auto)] lg:gap-x-5"
      >
        <span className="row-span-2 flex size-12 shrink-0 items-center justify-center overflow-hidden rounded-lg bg-[var(--color-surface-muted)] sm:size-14 lg:row-span-1">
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
        <span
          className="min-w-0 truncate text-[15px] font-semibold text-[var(--color-text-strong)]"
          title={title}
        >
          {title}
        </span>
        {dateLabel ? (
          <time
            dateTime={transactionDate ?? undefined}
            className="col-start-2 row-start-2 truncate text-xs text-[var(--color-text-muted)] lg:col-auto lg:row-auto lg:text-sm"
          >
            {dateLabel}
          </time>
        ) : (
          <span aria-hidden="true" className="hidden text-sm text-[var(--color-text-muted)] lg:block">
            —
          </span>
        )}
        <span
          title={amount ?? undefined}
          className="col-start-3 row-start-1 min-w-0 truncate text-right text-sm font-semibold tabular-nums text-[var(--color-text-strong)] lg:col-auto lg:row-auto"
        >
          {amount ?? "—"}
        </span>
        <span className="col-start-3 row-start-2 min-w-0 justify-self-end lg:col-auto lg:row-auto">
          <span
            className={`inline-block max-w-full truncate rounded-full px-2 py-0.5 text-xs font-medium ${statusBadgeClass(status)}`}
          >
            {formatReceiptStatus(status, t)}
          </span>
        </span>
      </button>
    </li>
  );
}
