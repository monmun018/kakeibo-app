"use client";

import React, { useRef, useState } from "react";
import { useQuery } from "@tanstack/react-query";
import Link from "next/link";
import { useSearchParams } from "next/navigation";
import {
  UploadCloud,
  FileCheck,
  AlertTriangle,
  CheckCircle,
  ArrowLeft,
  ShieldCheck,
  Sliders,
  X,
  FileSpreadsheet,
} from "lucide-react";
import { Surface } from "../../components/ui/surface";
import { Button } from "../../components/ui/button";
import { useIsPhone } from "../../hooks/use-is-phone";
import { usePageHeader } from "../../hooks/use-page-header";
import { useSafeQueryClient } from "../../lib/query-client";
import { getMufgSetup, previewMufgImport, commitMufgImport } from "./api";
import { MufgPreviewGrid } from "./components/MufgPreviewGrid";
import type {
  MufgBankFields,
  MufgCommitItemDto,
  MufgCommitResponse,
  MufgCsvPreviewItem,
  MufgPreviewResponse,
  MufgSetupResponse,
} from "./model";

export function MufgImportScreen() {
  const isPhone = useIsPhone();
  const searchParams = useSearchParams();
  const queryClient = useSafeQueryClient();
  const fileInputRef = useRef<HTMLInputElement>(null);
  const previewEditingEnabled = true;
  const [setup, setSetup] = useState<MufgSetupResponse | null>(null);
  const [selectedAccountId, setSelectedAccountId] = useState<string>("");
  const [dedupeStrategy, setDedupeStrategy] = useState<"SKIP" | "ABORT">("SKIP");
  const [file, setFile] = useState<File | null>(null);

  const [reloadKey, setReloadKey] = useState(0);
  const [previewing, setPreviewing] = useState(false);
  const [committing, setCommitting] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const [preview, setPreview] = useState<MufgPreviewResponse | null>(null);
  const [selectedRowIds, setSelectedRowIds] = useState<Set<string>>(new Set());
  const [itemProposals, setItemProposals] = useState<
    Record<string, { type: string; categoryId?: string; targetAccountId?: string; notes?: string }>
  >({});
  const [rowEdits, setRowEdits] = useState<
    Record<string, { txnDate?: string; amount?: number; counterpartyName?: string }>
  >({});
  const [commitResult, setCommitResult] = useState<MufgCommitResponse | null>(null);

  usePageHeader({
    title: "三菱UFJ銀行 CSVインポート",
    controls: (
      <Link
        href="/banks"
        className="inline-flex min-h-11 items-center gap-1 rounded-lg px-2 text-sm font-semibold focus-visible:ring-4 focus-visible:ring-[var(--focus-ring)] text-[var(--color-text-muted)] hover:text-[var(--color-text-strong)]"
      >
        <ArrowLeft className="h-3.5 w-3.5" />
        <span>銀行連携</span>
      </Link>
    ),
  });

  const searchParamsKey = searchParams?.toString() ?? "";
  const {
    data: setupData = null,
    isLoading: loadingSetup,
    error: setupQueryError,
  } = useQuery(
    {
      queryKey: ["banks-mufg", "import-setup", searchParamsKey, reloadKey],
      queryFn: () => getMufgSetup(),
      staleTime: 0,
    },
    queryClient,
  );

  const [prevSetupSync, setPrevSetupSync] = useState<{
    setupData: MufgSetupResponse | null;
    searchParamsKey: string;
  }>({ setupData: null, searchParamsKey: "" });
  if (prevSetupSync.setupData !== setupData || prevSetupSync.searchParamsKey !== searchParamsKey) {
    setPrevSetupSync({ setupData, searchParamsKey });
    if (setupData) {
      setSetup(setupData);
      const queryAccountId = searchParams?.get("accountId");
      if (queryAccountId && setupData.eligibleAccounts.some((a) => a.id === queryAccountId)) {
        setSelectedAccountId(queryAccountId);
      } else if (setupData.eligibleAccounts.length > 0) {
        setSelectedAccountId(setupData.eligibleAccounts[0].id);
      }
    }
  }

  const [prevSetupError, setPrevSetupError] = useState<unknown>(null);
  if (setupQueryError !== prevSetupError) {
    setPrevSetupError(setupQueryError);
    if (setupQueryError) {
      setError(setupQueryError instanceof Error ? setupQueryError.message : "Failed to load setup");
    }
  }

  const handleFileChange = (e: React.ChangeEvent<HTMLInputElement>) => {
    if (e.target.files && e.target.files[0]) {
      setFile(e.target.files[0]);
      setError(null);
    }
  };

  const handlePreview = async () => {
    if (!file || !selectedAccountId) return;
    setPreviewing(true);
    setError(null);
    try {
      const res = await previewMufgImport(file, selectedAccountId);
      setPreview(res);
      // Auto-select non-duplicate items
      const newSelected = new Set<string>();
      const initialProposals: Record<
        string,
        { type: string; categoryId?: string; targetAccountId?: string; notes?: string }
      > = {};
      const initialEdits: Record<string, { txnDate: string; amount: number; counterpartyName?: string }> = {};

      res.items.forEach((item) => {
        if (item.duplicateStatus === "NEW") {
          newSelected.add(item.rowId);
        }
        initialProposals[item.rowId] = {
          type: item.proposal.type,
          categoryId: item.proposal.categoryId ?? undefined,
          targetAccountId: item.proposal.targetAccountId ?? undefined,
        };
        initialEdits[item.rowId] = {
          txnDate: item.bankFields.txnDate,
          amount: item.bankFields.amount,
          counterpartyName: item.bankFields.counterpartyName ?? "",
        };
      });

      setSelectedRowIds(newSelected);
      setItemProposals(initialProposals);
      setRowEdits(initialEdits);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Preview failed");
    } finally {
      setPreviewing(false);
    }
  };

  const toggleSelectAll = () => {
    if (!preview) return;
    if (selectedRowIds.size === preview.items.length) {
      setSelectedRowIds(new Set());
    } else {
      setSelectedRowIds(new Set(preview.items.map((i) => i.rowId)));
    }
  };

  const toggleRow = (rowId: string) => {
    const next = new Set(selectedRowIds);
    if (next.has(rowId)) {
      next.delete(rowId);
    } else {
      next.add(rowId);
    }
    setSelectedRowIds(next);
  };

  const toggleTransferProposal = (item: MufgCsvPreviewItem) => {
    setItemProposals((previous) => {
      const current = previous[item.rowId] ?? item.proposal;
      const useTransfer = current.type !== "transfer";
      return {
        ...previous,
        [item.rowId]: {
          ...current,
          type: useTransfer ? "transfer" : "expense",
          categoryId: useTransfer ? undefined : current.categoryId,
          targetAccountId: useTransfer ? (item.proposal.targetAccountId ?? undefined) : undefined,
        },
      };
    });
  };

  const handleCommit = async () => {
    if (!preview || selectedRowIds.size === 0) return;

    for (const item of preview.items) {
      if (!selectedRowIds.has(item.rowId)) continue;
      const edit = rowEdits[item.rowId] || {};
      const effectiveDate = edit.txnDate ?? item.bankFields.txnDate;
      const effectiveAmount = edit.amount != null ? edit.amount : item.bankFields.amount;

      if (!effectiveDate || !/^\d{4}-\d{2}-\d{2}$/.test(effectiveDate.trim())) {
        setError(`有効な日付（YYYY-MM-DD）を入力してください。`);
        return;
      }
      if (effectiveAmount == null || isNaN(effectiveAmount) || effectiveAmount <= 0) {
        setError(`金額は1以上の数値を入力してください。`);
        return;
      }
    }

    setCommitting(true);
    setError(null);

    try {
      const itemsToCommit: MufgCommitItemDto[] = preview.items
        .filter((item) => selectedRowIds.has(item.rowId))
        .map((item) => {
          const prop = itemProposals[item.rowId] || {};
          const edit = rowEdits[item.rowId] || {};
          const bankFields: MufgBankFields = {
            ...item.bankFields,
            txnDate: (edit.txnDate ?? item.bankFields.txnDate).trim(),
            amount:
              edit.amount != null && !isNaN(edit.amount) && edit.amount > 0
                ? edit.amount
                : item.bankFields.amount,
            counterpartyName:
              edit.counterpartyName !== undefined
                ? edit.counterpartyName.trim() || null
                : (item.bankFields.counterpartyName ?? null),
          };

          return {
            rowId: item.rowId,
            sourceRowHash: item.sourceRowHash,
            type: prop.type || item.proposal.type,
            categoryId: prop.categoryId ?? item.proposal.categoryId,
            targetAccountId:
              (prop.type || item.proposal.type) === "transfer"
                ? (prop.targetAccountId ?? item.proposal.targetAccountId)
                : null,
            notes: prop.notes,
            bankFields,
          };
        });

      const res = await commitMufgImport({
        previewToken: preview.previewToken,
        accountId: selectedAccountId,
        sourceMode: "STRICT",
        items: itemsToCommit,
        dedupeStrategy,
      });

      setCommitResult(res);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Commit failed");
    } finally {
      setCommitting(false);
    }
  };

  if (loadingSetup) {
    return (
      <div className="mx-auto max-w-5xl py-8 text-center text-sm text-[var(--color-text-muted)]">
        読み込み中...
      </div>
    );
  }

  if (!setup && error) {
    return (
      <Surface className="mx-auto max-w-2xl space-y-4">
        <p role="alert" className="text-sm text-[var(--color-text-strong)]">
          口座情報を読み込めませんでした。接続を確認して、もう一度お試しください。
        </p>
        <Button variant="secondary" size="lg" onClick={() => setReloadKey((key) => key + 1)}>
          再読み込み
        </Button>
      </Surface>
    );
  }

  if (!setup?.ready || setup.eligibleAccounts.length === 0) {
    return (
      <div className="mx-auto max-w-2xl py-12">
        <Surface padding="lg" className="text-center space-y-6">
          <div className="mx-auto inline-flex h-16 w-16 items-center justify-center rounded-2xl bg-amber-100 text-amber-600">
            <AlertTriangle className="h-8 w-8" />
          </div>
          <div className="space-y-2">
            <h2 className="text-2xl font-bold text-[var(--color-text-strong)]">MUFG 口座が未登録です</h2>
            <p className="text-sm text-[var(--color-text-muted)]">
              CSV明細をインポートするには、あらかじめ三菱UFJ銀行（MUFG / JPY）口座の登録が必要です。
            </p>
          </div>
          <div className="flex justify-center gap-3 pt-2">
            <Link
              href="/accounts?create=1&providerCode=101&type=bank&currency=JPY&name=三菱UFJ銀行"
              className="inline-flex min-h-11 items-center justify-center rounded-xl bg-[var(--color-primary-800)] px-5 text-sm font-semibold text-[var(--color-text-inverse)] transition hover:bg-[var(--color-primary-900)]"
            >
              MUFG口座を作成
            </Link>
            <Link
              href="/banks"
              className="inline-flex min-h-11 items-center justify-center rounded-xl border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-5 text-sm font-semibold text-[var(--color-text-strong)] transition hover:bg-[var(--color-surface-muted)]"
            >
              戻る
            </Link>
          </div>
        </Surface>
      </div>
    );
  }

  // Step 3: Success Screen
  if (commitResult) {
    return (
      <div className="mx-auto max-w-2xl py-12">
        <Surface padding="lg" className="text-center space-y-6">
          <div className="mx-auto inline-flex h-16 w-16 items-center justify-center rounded-2xl bg-emerald-100 text-emerald-600">
            <CheckCircle className="h-8 w-8" />
          </div>
          <div className="space-y-2">
            <h2 className="text-2xl font-bold text-[var(--color-text-strong)]">インポートが完了しました</h2>
            <p className="text-sm text-[var(--color-text-muted)]">
              {commitResult.committedCount} 件の明細を家計簿に登録しました。
              {commitResult.skippedDuplicateCount > 0
                ? ` (${commitResult.skippedDuplicateCount} 件の重複明細をスキップ)`
                : ""}
            </p>
            {commitResult.sourceRecoveryPending ? (
              <p className="rounded-xl border border-amber-200 bg-amber-50 p-3 text-left text-sm text-amber-800">
                台帳への登録は完了しましたが、MUFGソースの同期処理が保留中です。再インポートはせず、復旧処理の完了をお待ちください。
              </p>
            ) : null}
          </div>

          <div className="flex flex-wrap items-center justify-center gap-3 pt-4">
            <Link
              href={`/transactions?accountId=${encodeURIComponent(selectedAccountId)}`}
              className="inline-flex min-h-11 items-center justify-center rounded-xl bg-[var(--color-primary-800)] px-5 text-sm font-semibold text-[var(--color-text-inverse)] shadow-[var(--shadow-button-primary)] transition hover:bg-[var(--color-primary-900)]"
            >
              取引一覧を見る
            </Link>
            <Link
              href="/banks"
              className="inline-flex min-h-11 items-center justify-center rounded-xl border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-5 text-sm font-semibold text-[var(--color-text-strong)] transition hover:bg-[var(--color-surface-muted)]"
            >
              銀行連携へ戻る
            </Link>
          </div>
        </Surface>
      </div>
    );
  }

  return (
    <div className="mx-auto max-w-6xl space-y-6 py-4">
      <div className="space-y-2">
        <p className="text-sm leading-relaxed text-[var(--color-text-muted)]">
          MUFG DirectのCSV明細を選択し、内容を確認してから家計簿に登録します。
        </p>
        <ol aria-label="インポートの手順" className="flex flex-wrap gap-x-6 gap-y-2 text-sm">
          <li
            aria-current={!preview ? "step" : undefined}
            className={
              !preview ? "font-semibold text-[var(--color-text-strong)]" : "text-[var(--color-text-muted)]"
            }
          >
            1. ファイルと口座を選択
          </li>
          <li
            aria-current={preview ? "step" : undefined}
            className={
              preview ? "font-semibold text-[var(--color-text-strong)]" : "text-[var(--color-text-muted)]"
            }
          >
            2. 明細を確認・登録
          </li>
        </ol>
      </div>

      {error ? (
        <div
          role="alert"
          className="rounded-xl border border-red-200 bg-red-50 p-4 text-sm text-red-700 flex items-start gap-2"
        >
          <AlertTriangle className="h-5 w-5 shrink-0 mt-0.5" />
          <span>{error}</span>
        </div>
      ) : null}

      {/* Step 1: Upload & Configuration Form */}
      {!preview ? (
        <div className="grid gap-6 lg:grid-cols-3">
          <div className="lg:col-span-2 space-y-4">
            <Surface padding="lg" className="space-y-5">
              <h2 className="text-base font-bold text-[var(--color-text-strong)]">1. CSVファイルの選択</h2>
              <div
                onDragOver={(e) => {
                  e.preventDefault();
                  e.stopPropagation();
                }}
                onDrop={(e) => {
                  e.preventDefault();
                  e.stopPropagation();
                  if (e.dataTransfer.files && e.dataTransfer.files[0]) {
                    setFile(e.dataTransfer.files[0]);
                    setError(null);
                  }
                }}
                className="flex flex-col items-center justify-center gap-3 rounded-2xl border-2 border-dashed border-[var(--color-border-default)] bg-[var(--color-surface-muted)]/30 p-4 sm:p-8 text-center transition hover:border-[var(--color-primary-400)] hover:bg-[var(--color-surface-muted)]/50"
              >
                <div className="inline-flex h-12 w-12 items-center justify-center rounded-2xl bg-[var(--color-primary-100)] text-[var(--color-primary-800)]">
                  <UploadCloud className="h-6 w-6" />
                </div>

                <div className="flex flex-col items-center gap-2">
                  <input
                    id="csv-upload"
                    ref={fileInputRef}
                    type="file"
                    accept=".csv,text/csv"
                    onChange={handleFileChange}
                    aria-label="MUFG CSVファイル"
                    className="hidden"
                  />
                  <button
                    type="button"
                    onClick={() => fileInputRef.current?.click()}
                    className="inline-flex min-h-11 items-center justify-center gap-2 rounded-xl border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-5 text-sm font-semibold text-[var(--color-text-strong)] transition hover:bg-[var(--color-surface-muted)] focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[var(--focus-ring)]"
                  >
                    <FileSpreadsheet className="h-4 w-4" />
                    <span>{file ? "ファイルを変更" : "ファイルを選択"}</span>
                  </button>
                  <span className="text-xs text-[var(--color-text-muted)]">
                    またはファイルをここにドラッグ＆ドロップ
                  </span>
                </div>

                <p className="text-xs text-[var(--color-text-muted)]">
                  対応形式: MUFG Direct CSV明細 (.csv) · Shift_JIS / Windows-31J
                </p>

                {file ? (
                  <div className="flex items-center justify-between gap-3 w-full max-w-sm rounded-xl border border-[var(--color-border-subtle)] bg-[var(--color-surface-default)] p-2.5 shadow-xs">
                    <div className="flex items-center gap-2 min-w-0">
                      <span className="inline-flex h-7 w-7 shrink-0 items-center justify-center rounded-lg bg-emerald-50 text-emerald-700">
                        <FileCheck className="h-4 w-4" />
                      </span>
                      <div className="min-w-0 text-left">
                        <p className="break-all text-sm font-semibold text-[var(--color-text-strong)]">
                          {file.name}
                        </p>
                        <p className="text-[11px] text-[var(--color-text-muted)]">
                          {Math.max(1, Math.ceil(file.size / 1024))} KB · 選択済み
                        </p>
                      </div>
                    </div>
                    <button
                      type="button"
                      onClick={() => {
                        setFile(null);
                        if (fileInputRef.current) fileInputRef.current.value = "";
                      }}
                      className="inline-flex h-11 w-11 shrink-0 items-center justify-center rounded-lg focus-visible:ring-4 focus-visible:ring-[var(--focus-ring)] text-[var(--color-text-muted)] hover:bg-[var(--color-surface-muted)] hover:text-[var(--color-text-strong)]"
                      aria-label="ファイルをクリア"
                    >
                      <X className="h-3.5 w-3.5" />
                    </button>
                  </div>
                ) : null}
              </div>
            </Surface>
          </div>

          <div className="space-y-4">
            <Surface padding="lg" className="space-y-5">
              <h2 className="text-base font-bold text-[var(--color-text-strong)]">取込先と重複の設定</h2>

              {/* Account selection */}
              <div className="space-y-1.5">
                <label
                  htmlFor="mufg-account-select"
                  className="text-xs font-bold text-[var(--color-text-strong)]"
                >
                  取込先 MUFG 口座
                </label>
                <select
                  id="mufg-account-select"
                  value={selectedAccountId}
                  onChange={(e) => setSelectedAccountId(e.target.value)}
                  className="min-h-11 w-full rounded-xl border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-3 py-2 text-base sm:text-sm text-[var(--color-text-strong)]"
                >
                  {setup?.eligibleAccounts.map((acc) => (
                    <option key={acc.id} value={acc.id}>
                      {acc.name} ({acc.currency})
                    </option>
                  ))}
                </select>
              </div>

              <div className="space-y-1.5">
                <label
                  htmlFor="mufg-dedupe-strategy"
                  className="text-xs font-bold text-[var(--color-text-strong)]"
                >
                  重複明細の処理
                </label>
                <select
                  id="mufg-dedupe-strategy"
                  value={dedupeStrategy}
                  onChange={(e) => setDedupeStrategy(e.target.value as "SKIP" | "ABORT")}
                  className="min-h-11 w-full rounded-xl border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-3 py-2 text-base sm:text-sm text-[var(--color-text-strong)]"
                >
                  <option value="SKIP">重複をスキップして続行</option>
                  <option value="ABORT">重複があれば全体を中止</option>
                </select>
              </div>

              <Button
                variant="primary"
                onClick={handlePreview}
                disabled={!file || !selectedAccountId || previewing}
                loading={previewing}
                loadingLabel="解析中..."
                className="min-h-11 w-full"
              >
                CSVを解析してプレビュー
              </Button>
            </Surface>
          </div>
        </div>
      ) : null}

      {/* Step 2: Interactive Preview Grid */}
      {preview ? (
        <MufgPreviewGrid
          preview={preview}
          accountName={setup.eligibleAccounts.find((account) => account.id === selectedAccountId)?.name}
          fileName={file?.name}
          isPhone={isPhone}
          previewEditingEnabled={previewEditingEnabled}
          committing={committing}
          selectedRowIds={selectedRowIds}
          itemProposals={itemProposals}
          rowEdits={rowEdits}
          onResetPreview={() => {
            setPreview(null);
            setSelectedRowIds(new Set());
            setItemProposals({});
            setRowEdits({});
            setError(null);
          }}
          onToggleSelectAll={toggleSelectAll}
          onToggleRow={toggleRow}
          onToggleTransferProposal={toggleTransferProposal}
          onUpdateRowEdit={(rowId, patch) =>
            setRowEdits((prev) => ({
              ...prev,
              [rowId]: { ...prev[rowId], ...patch },
            }))
          }
          onCommit={handleCommit}
        />
      ) : null}
    </div>
  );
}
