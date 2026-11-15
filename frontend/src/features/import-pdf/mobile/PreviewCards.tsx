"use client";

import { useI18n } from "../../../components/i18n-provider";
import { MoneyText } from "../../../components/ui/money-text";
import { formatPdfImportItemLabel } from "../format";
import type { ImportItem } from "../model";

/**
 * Mobile-only PDF import preview card list displaying stacked tappable candidates.
 */
export function PdfImportMobileCards({
  items,
  selectedIds,
  onToggleRow,
}: {
  items: ImportItem[];
  selectedIds: Set<string>;
  onToggleRow: (id: string) => void;
}) {
  const { t } = useI18n();
  return (
    <div data-layout="import-mobile-cards" className="divide-y divide-[var(--color-border-subtle)]">
      {items.map((item, index) => (
        <label key={item.id} className="flex cursor-pointer items-start gap-3 p-4">
          <input
            aria-label={`${t("pdfImport.select")} ${formatPdfImportItemLabel(item, t("pdfImport.untitledTransaction"))}`}
            type="checkbox"
            checked={selectedIds.has(item.id)}
            onChange={() => onToggleRow(item.id)}
            className="mt-1"
          />
          <span className="min-w-0 flex-1">
            <span className="title-sm block text-[var(--color-text-strong)]">
              {formatPdfImportItemLabel(item, t("pdfImport.untitledTransaction"))}
            </span>
            <span className="body-sm mt-1 flex flex-wrap justify-between gap-2 text-[var(--color-text-muted)]">
              <span>{item.txnDate || t("pdfImport.row", { count: index + 1 })}</span>
              <span className="font-semibold tabular-nums text-[var(--color-text-base)]">
                <MoneyText value={item.amountSigned || 0} currency={item.currency || "VND"} />
              </span>
            </span>
          </span>
        </label>
      ))}
    </div>
  );
}
