"use client";

import { MoneyText } from "../../../components/ui/money-text";
import { formatPdfImportItemLabel } from "../format";
import type { ImportItem } from "../model";

/**
 * PC-only PDF import preview table rendering one row per extracted transaction candidate.
 */
export function PdfImportDesktopTable({
  items,
  selectedIds,
  onToggleRow,
}: {
  items: ImportItem[];
  selectedIds: Set<string>;
  onToggleRow: (id: string) => void;
}) {
  return (
    <div data-layout="import-desktop-table">
      <table className="w-full text-sm">
        <thead className="bg-[var(--color-surface-muted)] text-left text-[var(--color-text-muted)]">
          <tr>
            <th className="px-4 py-3">Select</th>
            <th className="px-4 py-3">Date</th>
            <th className="px-4 py-3">Description</th>
            <th className="px-4 py-3 text-right">Amount</th>
            <th className="px-4 py-3">Type</th>
          </tr>
        </thead>
        <tbody className="divide-y divide-[var(--color-border-subtle)]">
          {items.map((item) => (
            <tr key={item.id}>
              <td className="px-4 py-3">
                <input
                  aria-label={`Select ${formatPdfImportItemLabel(item)}`}
                  type="checkbox"
                  checked={selectedIds.has(item.id)}
                  onChange={() => onToggleRow(item.id)}
                />
              </td>
              <td className="px-4 py-3">{item.txnDate || "—"}</td>
              <td className="px-4 py-3 font-medium text-[var(--color-text-strong)]">
                {formatPdfImportItemLabel(item)}
              </td>
              <td className="px-4 py-3 text-right tabular-nums">
                <MoneyText value={item.amountSigned || 0} currency={item.currency || "VND"} />
              </td>
              <td className="px-4 py-3">{item.type || "—"}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  );
}
