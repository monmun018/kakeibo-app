"use client";

import React from "react";
import { AlertTriangle } from "lucide-react";
import { Surface } from "../../../components/ui/surface";
import { Button } from "../../../components/ui/button";
import { formatMoney } from "../../../lib/money-format";
import type { MufgCsvPreviewItem, MufgPreviewResponse } from "../model";

export type MufgProposalOverride = {
  type: string;
  categoryId?: string;
  targetAccountId?: string;
  notes?: string;
};

export type MufgRowEdit = {
  txnDate?: string;
  amount?: number;
  counterpartyName?: string;
};

export type MufgPreviewGridProps = {
  preview: MufgPreviewResponse;
  accountName?: string;
  fileName?: string;
  isPhone: boolean;
  previewEditingEnabled: boolean;
  committing: boolean;
  selectedRowIds: Set<string>;
  itemProposals: Record<string, MufgProposalOverride>;
  rowEdits: Record<string, MufgRowEdit>;
  onResetPreview: () => void;
  onToggleSelectAll: () => void;
  onToggleRow: (rowId: string) => void;
  onToggleTransferProposal: (item: MufgCsvPreviewItem) => void;
  onUpdateRowEdit: (rowId: string, patch: Partial<MufgRowEdit>) => void;
  onCommit: () => void;
};

export function MufgPreviewGrid({
  preview,
  accountName,
  fileName,
  isPhone,
  previewEditingEnabled,
  committing,
  selectedRowIds,
  itemProposals,
  rowEdits,
  onResetPreview,
  onToggleSelectAll,
  onToggleRow,
  onToggleTransferProposal,
  onUpdateRowEdit,
  onCommit,
}: MufgPreviewGridProps) {
  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <p className="min-w-0 break-all text-sm text-[var(--color-text-muted)]">
          {accountName} · {fileName}
        </p>
        <Button variant="secondary" size="lg" disabled={committing} onClick={onResetPreview}>
          ファイル・口座を変更
        </Button>
      </div>
      {preview.fileWarnings && preview.fileWarnings.length > 0 ? (
        <div className="rounded-xl border border-amber-200 bg-amber-50 p-4 text-xs text-amber-800 space-y-1">
          <div className="font-bold flex items-center gap-1.5">
            <AlertTriangle className="h-4 w-4" /> 明細警告通知:
          </div>
          <ul className="list-disc list-inside space-y-0.5">
            {preview.fileWarnings.map((w, idx) => (
              <li key={idx}>{w}</li>
            ))}
          </ul>
        </div>
      ) : null}

      {/* Stats Bar */}
      <Surface padding="md" className="flex flex-wrap items-center justify-between gap-3 text-xs sm:text-sm">
        <div className="flex flex-wrap items-center gap-x-4 gap-y-2">
          <span>
            全 <strong className="font-bold">{preview.totalRows}</strong> 件
          </span>
          <span className="text-[var(--color-success-700)] font-semibold">
            新規: {preview.newRowsCount} 件
          </span>
          {preview.duplicateRowsCount > 0 ? (
            <span className="text-amber-700 font-semibold">重複検出: {preview.duplicateRowsCount} 件</span>
          ) : null}
        </div>

        <div className="flex flex-wrap items-center gap-2">
          <button
            type="button"
            onClick={onToggleSelectAll}
            className="min-h-11 rounded-lg border border-[var(--color-border-default)] px-3 py-2 text-sm font-semibold hover:bg-[var(--color-surface-muted)]"
          >
            {selectedRowIds.size === preview.items.length ? "すべて解除" : "全選択"}
          </button>
          <Button
            variant="primary"
            onClick={onCommit}
            disabled={selectedRowIds.size === 0 || committing}
            loading={committing}
            loadingLabel="取込実行中..."
          >
            {selectedRowIds.size} 件を取り込む
          </Button>
        </div>
      </Surface>

      {/* Preview Table */}
      <Surface padding="none" className="overflow-hidden">
        {!isPhone ? (
          <div className="overflow-x-auto">
            <table className="w-full text-left text-xs border-collapse">
              <thead>
                <tr className="border-b border-[var(--color-border-subtle)] bg-[var(--color-surface-muted)]/50 font-bold text-[var(--color-text-muted)]">
                  <th className="p-3 w-10 text-center">選択</th>
                  <th className="p-3 w-24">日付</th>
                  <th className="p-3">摘要 / 摘要内容</th>
                  <th className="p-3 text-right">金額</th>
                  <th className="p-3 text-right">差引残高</th>
                  <th className="p-3">分類 / 振替提案</th>
                  <th className="p-3">適用ルール</th>
                  <th className="p-3 w-20 text-center">状態</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-[var(--color-border-subtle)]">
                {preview.items.map((item) => {
                  const isSelected = selectedRowIds.has(item.rowId);
                  const isDup = item.duplicateStatus === "COMMITTED" || item.duplicateStatus === "RESERVED";
                  const effectiveProposal = itemProposals[item.rowId] ?? item.proposal;
                  const edit = rowEdits[item.rowId] || {
                    txnDate: item.bankFields.txnDate,
                    amount: item.bankFields.amount,
                    counterpartyName: item.bankFields.counterpartyName ?? "",
                  };
                  return (
                    <tr
                      key={item.rowId}
                      className={`transition hover:bg-[var(--color-surface-muted)]/30 ${
                        isDup ? "opacity-60 bg-amber-50/20" : ""
                      }`}
                    >
                      <td className="p-3 text-center">
                        <input
                          type="checkbox"
                          checked={isSelected}
                          onChange={() => onToggleRow(item.rowId)}
                          className="rounded border-[var(--color-border-default)] text-[var(--color-primary-800)] focus:ring-[var(--focus-ring)]"
                        />
                      </td>
                      <td className="p-3 font-medium whitespace-nowrap">
                        {previewEditingEnabled ? (
                          <input
                            type="date"
                            aria-label={`取引日 ${item.rowId}`}
                            value={edit.txnDate ?? item.bankFields.txnDate}
                            onChange={(e) => onUpdateRowEdit(item.rowId, { txnDate: e.target.value })}
                            className="w-32 rounded-lg border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-2 py-1 text-xs font-mono text-[var(--color-text-strong)]"
                          />
                        ) : (
                          item.bankFields.txnDate
                        )}
                      </td>
                      <td className="p-3">
                        <div className="font-semibold text-[var(--color-text-strong)]">
                          {item.bankFields.summary}
                        </div>
                        {previewEditingEnabled ? (
                          <input
                            type="text"
                            placeholder="取引相手先 (任意)"
                            aria-label={`取引先 ${item.rowId}`}
                            value={edit.counterpartyName ?? ""}
                            onChange={(e) =>
                              onUpdateRowEdit(item.rowId, { counterpartyName: e.target.value })
                            }
                            className="mt-1 w-full rounded-lg border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-2 py-0.5 text-xs text-[var(--color-text-strong)]"
                          />
                        ) : null}
                        {item.bankFields.details ? (
                          <div className="text-[11px] text-[var(--color-text-muted)]">
                            {item.bankFields.details}
                          </div>
                        ) : null}
                      </td>
                      <td className="p-3 text-right font-bold whitespace-nowrap">
                        {previewEditingEnabled ? (
                          <div className="flex items-center justify-end gap-1">
                            <span
                              className={
                                item.bankFields.direction.includes("入金")
                                  ? "text-emerald-600 font-bold"
                                  : "text-rose-600 font-bold"
                              }
                            >
                              {item.bankFields.direction.includes("入金") ? "+" : "-"}
                            </span>
                            <input
                              type="number"
                              min="1"
                              step="1"
                              aria-label={`金額 ${item.rowId}`}
                              value={edit.amount ?? item.bankFields.amount}
                              onChange={(e) =>
                                onUpdateRowEdit(item.rowId, {
                                  amount: e.target.value === "" ? 0 : Number(e.target.value),
                                })
                              }
                              className="w-24 rounded-lg border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-2 py-1 text-right text-xs font-bold text-[var(--color-text-strong)]"
                            />
                          </div>
                        ) : (
                          <span
                            className={
                              item.bankFields.direction.includes("入金")
                                ? "text-emerald-600"
                                : "text-rose-600"
                            }
                          >
                            {item.bankFields.direction.includes("入金") ? "+" : "-"}
                            {formatMoney(item.bankFields.amount, "JPY", { locale: "ja-JP" })}
                          </span>
                        )}
                      </td>
                      <td className="p-3 text-right text-[var(--color-text-muted)] whitespace-nowrap">
                        {item.bankFields.runningBalance != null
                          ? formatMoney(item.bankFields.runningBalance, "JPY", { locale: "ja-JP" })
                          : "—"}
                      </td>
                      <td className="p-3">
                        <div className="flex flex-col items-start gap-1.5">
                          <span
                            className={`inline-flex items-center px-2 py-0.5 rounded text-[10px] font-bold ${
                              effectiveProposal.type === "transfer"
                                ? "bg-blue-50 text-blue-700 border border-blue-200"
                                : effectiveProposal.type === "income"
                                  ? "bg-emerald-50 text-emerald-700 border border-emerald-200"
                                  : "bg-rose-50 text-rose-700 border border-rose-200"
                            }`}
                          >
                            {effectiveProposal.type === "transfer"
                              ? "口座振替"
                              : effectiveProposal.type === "income"
                                ? "収入"
                                : "支出"}
                          </span>
                          {item.proposal.type === "transfer" ? (
                            <button
                              type="button"
                              aria-label={`振替提案を切り替え ${item.rowId}`}
                              onClick={() => onToggleTransferProposal(item)}
                              className="text-[10px] font-semibold text-blue-700 underline underline-offset-2"
                            >
                              {effectiveProposal.type === "transfer" ? "支出として取り込む" : "振替に戻す"}
                            </button>
                          ) : null}
                        </div>
                      </td>
                      <td className="p-3">
                        {item.matchedRules && item.matchedRules.length > 0 ? (
                          <div className="flex flex-wrap gap-1">
                            {item.matchedRules.map((r, i) => (
                              <span
                                key={i}
                                className="inline-flex items-center rounded-md bg-amber-50 px-1.5 py-0.5 text-[10px] font-semibold text-amber-800 border border-amber-200"
                              >
                                {r}
                              </span>
                            ))}
                          </div>
                        ) : (
                          <span className="text-[11px] text-[var(--color-text-muted)]">—</span>
                        )}
                      </td>
                      <td className="p-3 text-center">
                        {isDup ? (
                          <span className="inline-flex items-center rounded-full bg-amber-100 px-2 py-0.5 text-[10px] font-bold text-amber-800">
                            重複
                          </span>
                        ) : (
                          <span className="inline-flex items-center rounded-full bg-emerald-100 px-2 py-0.5 text-[10px] font-bold text-emerald-800">
                            新規
                          </span>
                        )}
                      </td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>
        ) : (
          <div data-testid="mufg-import-mobile-cards" className="grid gap-3 p-3">
            {preview.items.map((item) => {
              const isSelected = selectedRowIds.has(item.rowId);
              const isDup = item.duplicateStatus === "COMMITTED" || item.duplicateStatus === "RESERVED";
              const effectiveProposal = itemProposals[item.rowId] ?? item.proposal;
              const edit = rowEdits[item.rowId] || {
                txnDate: item.bankFields.txnDate,
                amount: item.bankFields.amount,
                counterpartyName: item.bankFields.counterpartyName ?? "",
              };
              return (
                <article
                  key={item.rowId}
                  className={`rounded-xl border border-[var(--color-border-subtle)] p-4 space-y-3 ${
                    isDup ? "bg-amber-50/20" : ""
                  }`}
                >
                  <div className="flex items-start justify-between gap-3">
                    <label className="flex min-w-0 items-start gap-3">
                      <input
                        type="checkbox"
                        aria-label={`選択 ${item.rowId}`}
                        checked={isSelected}
                        onChange={() => onToggleRow(item.rowId)}
                        className="mt-1 rounded border-[var(--color-border-default)] text-[var(--color-primary-800)] focus:ring-[var(--focus-ring)]"
                      />
                      <span className="min-w-0">
                        <span className="block break-words font-semibold text-[var(--color-text-strong)]">
                          {item.bankFields.summary}
                        </span>
                        <span className="mt-0.5 block text-[11px] text-[var(--color-text-muted)]">
                          {item.bankFields.details || "—"}
                        </span>
                      </span>
                    </label>
                    {isDup ? (
                      <span className="shrink-0 rounded-full bg-amber-100 px-2 py-0.5 text-[10px] font-bold text-amber-800">
                        重複
                      </span>
                    ) : (
                      <span className="shrink-0 rounded-full bg-emerald-100 px-2 py-0.5 text-[10px] font-bold text-emerald-800">
                        新規
                      </span>
                    )}
                  </div>

                  <div className="grid grid-cols-2 gap-3 text-xs">
                    <div>
                      <div className="mb-1 font-semibold text-[var(--color-text-muted)]">日付</div>
                      {previewEditingEnabled ? (
                        <input
                          type="date"
                          aria-label={`取引日 ${item.rowId}`}
                          value={edit.txnDate ?? item.bankFields.txnDate}
                          onChange={(e) => onUpdateRowEdit(item.rowId, { txnDate: e.target.value })}
                          className="min-h-11 w-full rounded-lg text-base border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-2 py-1.5 font-mono text-[var(--color-text-strong)]"
                        />
                      ) : (
                        <span className="font-medium text-[var(--color-text-strong)]">
                          {item.bankFields.txnDate}
                        </span>
                      )}
                    </div>
                    <div className="text-right">
                      <div className="mb-1 font-semibold text-[var(--color-text-muted)]">金額</div>
                      {previewEditingEnabled ? (
                        <input
                          type="number"
                          min="1"
                          step="1"
                          aria-label={`金額 ${item.rowId}`}
                          value={edit.amount ?? item.bankFields.amount}
                          onChange={(e) =>
                            onUpdateRowEdit(item.rowId, {
                              amount: e.target.value === "" ? 0 : Number(e.target.value),
                            })
                          }
                          className="min-h-11 w-full rounded-lg text-base border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-2 py-1.5 text-right font-bold text-[var(--color-text-strong)]"
                        />
                      ) : (
                        <span
                          className={
                            item.bankFields.direction.includes("入金")
                              ? "font-bold text-emerald-600"
                              : "font-bold text-rose-600"
                          }
                        >
                          {item.bankFields.direction.includes("入金") ? "+" : "-"}
                          {formatMoney(item.bankFields.amount, "JPY", { locale: "ja-JP" })}
                        </span>
                      )}
                    </div>
                  </div>

                  {previewEditingEnabled ? (
                    <label className="block text-xs">
                      <span className="mb-1 block font-semibold text-[var(--color-text-muted)]">取引先</span>
                      <input
                        type="text"
                        aria-label={`取引先 ${item.rowId}`}
                        value={edit.counterpartyName ?? ""}
                        onChange={(e) => onUpdateRowEdit(item.rowId, { counterpartyName: e.target.value })}
                        className="min-h-11 w-full rounded-lg text-base border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-2 py-1.5 text-[var(--color-text-strong)]"
                      />
                    </label>
                  ) : null}

                  <div className="flex items-center justify-between gap-3 border-t border-[var(--color-border-subtle)] pt-3 text-xs">
                    <span className="text-[var(--color-text-muted)]">分類 / 振替提案</span>
                    <span className="flex flex-col items-end gap-1.5">
                      <span
                        className={`rounded px-2 py-0.5 text-[10px] font-bold ${
                          effectiveProposal.type === "transfer"
                            ? "border border-blue-200 bg-blue-50 text-blue-700"
                            : effectiveProposal.type === "income"
                              ? "border border-emerald-200 bg-emerald-50 text-emerald-700"
                              : "border border-rose-200 bg-rose-50 text-rose-700"
                        }`}
                      >
                        {effectiveProposal.type === "transfer"
                          ? "口座振替"
                          : effectiveProposal.type === "income"
                            ? "収入"
                            : "支出"}
                      </span>
                      {item.proposal.type === "transfer" ? (
                        <button
                          type="button"
                          aria-label={`振替提案を切り替え ${item.rowId}`}
                          onClick={() => onToggleTransferProposal(item)}
                          className="text-[10px] font-semibold text-blue-700 underline underline-offset-2"
                        >
                          {effectiveProposal.type === "transfer" ? "支出として取り込む" : "振替に戻す"}
                        </button>
                      ) : null}
                    </span>
                  </div>
                  <div className="flex items-start justify-between gap-3 text-xs">
                    <span className="shrink-0 text-[var(--color-text-muted)]">適用ルール</span>
                    {item.matchedRules && item.matchedRules.length > 0 ? (
                      <div className="flex flex-wrap justify-end gap-1">
                        {item.matchedRules.map((rule, index) => (
                          <span
                            key={index}
                            className="rounded-md border border-amber-200 bg-amber-50 px-1.5 py-0.5 text-[10px] font-semibold text-amber-800"
                          >
                            {rule}
                          </span>
                        ))}
                      </div>
                    ) : (
                      <span className="text-[var(--color-text-muted)]">—</span>
                    )}
                  </div>
                  <div className="flex justify-between text-[11px] text-[var(--color-text-muted)]">
                    <span>差引残高</span>
                    <span>
                      {item.bankFields.runningBalance != null
                        ? formatMoney(item.bankFields.runningBalance, "JPY", { locale: "ja-JP" })
                        : "—"}
                    </span>
                  </div>
                </article>
              );
            })}
          </div>
        )}
      </Surface>
    </div>
  );
}
