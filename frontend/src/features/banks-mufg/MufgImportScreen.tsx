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
import { formatMoney } from "../../lib/money-format";
import { getMufgSetup, previewMufgImport, commitMufgImport } from "./api";
import type {
  AccountResponse,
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
        <div className="space-y-4">
          <div className="flex flex-wrap items-center justify-between gap-3">
            <p className="min-w-0 break-all text-sm text-[var(--color-text-muted)]">
              {setup.eligibleAccounts.find((account) => account.id === selectedAccountId)?.name} ·{" "}
              {file?.name}
            </p>
            <Button
              variant="secondary"
              size="lg"
              disabled={committing}
              onClick={() => {
                setPreview(null);
                setSelectedRowIds(new Set());
                setItemProposals({});
                setRowEdits({});
                setError(null);
              }}
            >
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
          <Surface
            padding="md"
            className="flex flex-wrap items-center justify-between gap-3 text-xs sm:text-sm"
          >
            <div className="flex flex-wrap items-center gap-x-4 gap-y-2">
              <span>
                全 <strong className="font-bold">{preview.totalRows}</strong> 件
              </span>
              <span className="text-[var(--color-success-700)] font-semibold">
                新規: {preview.newRowsCount} 件
              </span>
              {preview.duplicateRowsCount > 0 ? (
                <span className="text-amber-700 font-semibold">
                  重複検出: {preview.duplicateRowsCount} 件
                </span>
              ) : null}
            </div>

            <div className="flex flex-wrap items-center gap-2">
              <button
                type="button"
                onClick={toggleSelectAll}
                className="min-h-11 rounded-lg border border-[var(--color-border-default)] px-3 py-2 text-sm font-semibold hover:bg-[var(--color-surface-muted)]"
              >
                {selectedRowIds.size === preview.items.length ? "すべて解除" : "全選択"}
              </button>
              <Button
                variant="primary"
                onClick={handleCommit}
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
                      const isDup =
                        item.duplicateStatus === "COMMITTED" || item.duplicateStatus === "RESERVED";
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
                              onChange={() => toggleRow(item.rowId)}
                              className="rounded border-[var(--color-border-default)] text-[var(--color-primary-800)] focus:ring-[var(--focus-ring)]"
                            />
                          </td>
                          <td className="p-3 font-medium whitespace-nowrap">
                            {previewEditingEnabled ? (
                              <input
                                type="date"
                                aria-label={`取引日 ${item.rowId}`}
                                value={edit.txnDate ?? item.bankFields.txnDate}
                                onChange={(e) =>
                                  setRowEdits((prev) => ({
                                    ...prev,
                                    [item.rowId]: { ...prev[item.rowId], txnDate: e.target.value },
                                  }))
                                }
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
                                  setRowEdits((prev) => ({
                                    ...prev,
                                    [item.rowId]: { ...prev[item.rowId], counterpartyName: e.target.value },
                                  }))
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
                                    setRowEdits((prev) => ({
                                      ...prev,
                                      [item.rowId]: {
                                        ...prev[item.rowId],
                                        amount: e.target.value === "" ? 0 : Number(e.target.value),
                                      },
                                    }))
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
                                  onClick={() => toggleTransferProposal(item)}
                                  className="text-[10px] font-semibold text-blue-700 underline underline-offset-2"
                                >
                                  {effectiveProposal.type === "transfer"
                                    ? "支出として取り込む"
                                    : "振替に戻す"}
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
                            onChange={() => toggleRow(item.rowId)}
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
                              onChange={(e) =>
                                setRowEdits((prev) => ({
                                  ...prev,
                                  [item.rowId]: { ...prev[item.rowId], txnDate: e.target.value },
                                }))
                              }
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
                                setRowEdits((prev) => ({
                                  ...prev,
                                  [item.rowId]: {
                                    ...prev[item.rowId],
                                    amount: e.target.value === "" ? 0 : Number(e.target.value),
                                  },
                                }))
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
                          <span className="mb-1 block font-semibold text-[var(--color-text-muted)]">
                            取引先
                          </span>
                          <input
                            type="text"
                            aria-label={`取引先 ${item.rowId}`}
                            value={edit.counterpartyName ?? ""}
                            onChange={(e) =>
                              setRowEdits((prev) => ({
                                ...prev,
                                [item.rowId]: {
                                  ...prev[item.rowId],
                                  counterpartyName: e.target.value,
                                },
                              }))
                            }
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
                              onClick={() => toggleTransferProposal(item)}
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
      ) : null}
    </div>
  );
}
