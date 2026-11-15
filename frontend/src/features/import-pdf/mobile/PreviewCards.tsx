"use client";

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
  return (
    <div data-layout="import-mobile-cards" className="divide-y divide-[var(--color-border-subtle)]">
      {items.map((item, index) => (
        <label key={item.id} className="flex cursor-pointer items-start gap-3 p-4">
          <input
            aria-label={`Select ${formatPdfImportItemLabel(item)}`}
            type="checkbox"
            checked={selectedIds.has(item.id)}
            onChange={() => onToggleRow(item.id)}
            className="mt-1"
          />
          <span className="min-w-0 flex-1">
            <span className="title-sm block text-[var(--color-text-strong)]">
              {formatPdfImportItemLabel(item)}
            </span>
            <span className="body-sm mt-1 flex flex-wrap justify-between gap-2 text-[var(--color-text-muted)]">
              <span>{item.txnDate || `Row ${index + 1}`}</span>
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
