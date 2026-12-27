"use client";

import { Surface } from "../../components/ui/surface";
import { useState, useTransition, useCallback, useSyncExternalStore } from "react";
import Link from "next/link";
import { Button, buttonClassName } from "../../components/ui/button";
import { SelectField } from "../../components/ui/field";
import { useOptionalI18n } from "../../components/i18n-provider";
import { useNotification } from "../../components/notification-provider";
import { listAccounts, type Account } from "../accounts";
import { listCategories, type Category } from "../categories";
import {
  extractCsvApiError,
  listCsvPresets,
  uploadCsvFile,
  updateSessionConfig,
  commitImport,
  listImportHistory,
  downloadErrorReport,
} from "./api";
import type {
  CsvPresetDescriptor,
  CsvUploadResponse,
  PayPayAccountMode,
  UnmatchedFieldStrategy,
  CsvCommitResponse,
  CsvImportSession,
  PayPayMethodObservation,
  KakeiboExportAccountRef,
  KakeiboExportCategoryRef,
} from "./model";

type Step = "upload" | "configure" | "completed";

type UploadErrorFeedback = {
  code: string;
  message: string;
  missingColumns: string[];
  duplicateColumns: string[];
  candidates: Array<{ presetId: string; label: string }>;
};

type ConfigErrorFeedback = {
  code: string;
  message: string;
  highlightedNames: string[];
};

function stringArray(value: unknown): string[] {
  return Array.isArray(value) ? value.map((item) => String(item)) : [];
}

function getKakeiboCategoryKey(catRef: KakeiboExportCategoryRef): string {
  if (catRef.mappingKey) return catRef.mappingKey;
  if (catRef.transactionType) return `${catRef.transactionType}:${catRef.name}`;
  if (catRef.transactionTypes.length === 1) return `${catRef.transactionTypes[0]}:${catRef.name}`;
  return catRef.name;
}

function getKakeiboCategoryType(catRef: KakeiboExportCategoryRef): string | null {
  if (catRef.transactionType) return catRef.transactionType.toLowerCase();
  if (catRef.transactionTypes.length === 1) return catRef.transactionTypes[0].toLowerCase();
  return null;
}

type TranslateFn = (key: string, params?: Record<string, string | number>) => string;

function extractUploadFeedback(err: unknown, t: TranslateFn): UploadErrorFeedback {
  const apiErr = extractCsvApiError(err);
  if (!apiErr.isApiError) {
    return {
      code: "UNKNOWN",
      message: apiErr.serverMessage || t("csvImport.upload.uploadFailed"),
      missingColumns: [],
      duplicateColumns: [],
      candidates: [],
    };
  }

  const details = apiErr.details;
  const diagnostics = Array.isArray(details.diagnostics)
    ? (details.diagnostics as Array<Record<string, unknown>>)
    : [];
  const firstDiag = diagnostics[0] ?? details;

  const missingColumns = stringArray(firstDiag.missingColumns);
  const duplicateColumns = stringArray(firstDiag.duplicateColumns);
  const candidates = Array.isArray(details.candidates)
    ? (details.candidates as Array<Record<string, unknown>>).map((c) => ({
        presetId: String(c.presetId ?? ""),
        label: String(c.label ?? c.presetId ?? ""),
      }))
    : [];

  let message = apiErr.serverMessage || t("csvImport.upload.unsupportedFormatFallback");
  if (apiErr.code === "CSV_PRESET_UNSUPPORTED" && !apiErr.serverMessage) {
    message = t("csvImport.upload.unsupportedFormatFallback");
  } else if (apiErr.code === "CSV_PRESET_AMBIGUOUS") {
    message = t("csvImport.upload.ambiguousFormat");
  } else if (apiErr.code === "CSV_PRESET_MISMATCH" && !apiErr.serverMessage) {
    message = t("csvImport.upload.mismatchFormatFallback");
  }

  return {
    code: apiErr.code,
    message,
    missingColumns,
    duplicateColumns,
    candidates,
  };
}

function extractConfigFeedback(err: unknown, t: TranslateFn): ConfigErrorFeedback {
  const apiErr = extractCsvApiError(err);
  if (!apiErr.isApiError) {
    return {
      code: "UNKNOWN",
      message: apiErr.serverMessage || t("csvImport.configure.commitFailedFallback"),
      highlightedNames: [],
    };
  }

  const details = apiErr.details;
  const names = [
    ...stringArray(details.missingMethods),
    ...stringArray(details.nonAutoCreatableMethods),
    ...stringArray(details.invalidAccounts),
    ...stringArray(details.currencyMismatchAccounts),
    ...stringArray(details.missingAccounts),
    ...stringArray(details.ambiguousAccounts),
    ...stringArray(details.sameTransferAccounts),
    ...stringArray(details.missingCategories),
    ...stringArray(details.ambiguousCategories),
    ...stringArray(details.categoryTypeMismatches),
  ];

  const message =
    apiErr.code === "CSV_SESSION_REUPLOAD_REQUIRED"
      ? t("csvImport.configure.reuploadRequiredError")
      : apiErr.serverMessage || t("csvImport.configure.invalidConfigFallback");

  return {
    code: apiErr.code,
    message,
    highlightedNames: names,
  };
}

export function CsvImportFlow() {
  const { t } = useOptionalI18n();
  const notification = useNotification();
  const [isPending, startTransition] = useTransition();

  const [step, setStep] = useState<Step>("upload");
  const [dragOver, setDragOver] = useState(false);

  // Step 1: Presets and upload state
  const [presets, setPresets] = useState<CsvPresetDescriptor[]>([]);
  const [selectedPresetId, setSelectedPresetId] = useState<string>("AUTO");
  const [uploadResult, setUploadResult] = useState<CsvUploadResponse | null>(null);
  const [uploadError, setUploadError] = useState<UploadErrorFeedback | null>(null);

  // Step 2: PayPay & Kakeibo Export configuration
  const [accountMode, setAccountMode] = useState<PayPayAccountMode>("SINGLE_ACCOUNT");
  const [targetAccountId, setTargetAccountId] = useState<string>("");
  const [includePointTransactions, setIncludePointTransactions] = useState<boolean>(false);
  const [unmatchedStrategy, setUnmatchedStrategy] = useState<UnmatchedFieldStrategy>("STRICT");
  const [methodAccountIds, setMethodAccountIds] = useState<Record<string, string>>({});
  const [accountMappings, setAccountMappings] = useState<Record<string, string>>({});
  const [categoryMappings, setCategoryMappings] = useState<Record<string, string>>({});
  const [configError, setConfigError] = useState<ConfigErrorFeedback | null>(null);

  // Reference data
  const [accounts, setAccounts] = useState<Account[]>([]);
  const [categories, setCategories] = useState<Category[]>([]);

  // Step 3: Commit result & history
  const [commitResult, setCommitResult] = useState<CsvCommitResponse | null>(null);
  const [history, setHistory] = useState<CsvImportSession[]>([]);

  const activeAccounts = accounts.filter((a) => !a.archivedAt);
  const activeJpyAccounts = activeAccounts.filter((a) => a.currency === "JPY");

  const loadDependencies = useCallback(async () => {
    try {
      const [presetRes, accs, cats, hist] = await Promise.all([
        listCsvPresets().catch(() => ({ presets: [] })),
        listAccounts(),
        listCategories(),
        listImportHistory(10),
      ]);
      setPresets(presetRes.presets || []);
      setAccounts(accs);
      setCategories(cats);
      setHistory(hist.items || []);
    } catch {
      // Non-critical initial metadata load failure
    }
  }, []);

  const subscribeDependencies = useCallback(
    (onStoreChange: () => void) => {
      void onStoreChange;
      void loadDependencies();
      return () => {};
    },
    [loadDependencies],
  );
  useSyncExternalStore(
    subscribeDependencies,
    () => null,
    () => null,
  );

  const initializePresetConfigState = (res: CsvUploadResponse) => {
    setConfigError(null);
    setAccountMode("SINGLE_ACCOUNT");
    setIncludePointTransactions(false);
    setUnmatchedStrategy("STRICT");

    const jpyList = activeJpyAccounts;
    setTargetAccountId(jpyList.length === 1 ? jpyList[0].id : "");

    if (res.presetId === "PAYPAY") {
      const methods = res.presetMetadata?.paypay?.methods ?? [];
      const initialMethodMap: Record<string, string> = {};
      for (const m of methods) {
        if (m.suggestedAccountId) {
          initialMethodMap[m.methodKey] = m.suggestedAccountId;
        }
      }
      setMethodAccountIds(initialMethodMap);
      setAccountMappings({});
      setCategoryMappings({});
    } else if (res.presetId === "KAKEIBO_EXPORT") {
      const expAccounts = res.presetMetadata?.kakeiboExport?.accounts ?? [];
      const expCategories = res.presetMetadata?.kakeiboExport?.categories ?? [];
      const initialAccMap: Record<string, string> = {};
      for (const a of expAccounts) {
        if (a.suggestedAccountId) {
          initialAccMap[a.name] = a.suggestedAccountId;
        }
      }
      const initialCatMap: Record<string, string> = {};
      for (const c of expCategories) {
        if (c.suggestedCategoryId) {
          initialCatMap[getKakeiboCategoryKey(c)] = c.suggestedCategoryId;
        }
      }
      setAccountMappings(initialAccMap);
      setCategoryMappings(initialCatMap);
      setMethodAccountIds({});
    }
  };

  const handleFileUpload = async (file: File) => {
    if (!file.name.toLowerCase().endsWith(".csv") && !file.name.toLowerCase().endsWith(".txt")) {
      setUploadError({
        code: "INVALID_FILE_EXTENSION",
        message: t("csvImport.upload.invalidExtension"),
        missingColumns: [],
        duplicateColumns: [],
        candidates: [],
      });
      return;
    }

    setUploadError(null);
    startTransition(async () => {
      try {
        const res = await uploadCsvFile(file, selectedPresetId);
        setUploadResult(res);
        initializePresetConfigState(res);
        setStep("configure");
        notification.success(
          t("csvImport.upload.detectedToast", {
            label: res.presetLabel,
            count: res.estimatedTotalRows,
          }),
        );
      } catch (err: unknown) {
        setUploadError(extractUploadFeedback(err, t));
      }
    });
  };

  const visiblePayPayMethods: PayPayMethodObservation[] = (
    uploadResult?.presetMetadata?.paypay?.methods ?? []
  ).filter((m) => (includePointTransactions ? m.withPointsRowCount > 0 : m.defaultRowCount > 0));

  const kakeiboAccounts: KakeiboExportAccountRef[] =
    uploadResult?.presetMetadata?.kakeiboExport?.accounts ?? [];
  const kakeiboCategories: KakeiboExportCategoryRef[] =
    uploadResult?.presetMetadata?.kakeiboExport?.categories ?? [];

  const handleCommit = async () => {
    if (!uploadResult) return;

    setConfigError(null);

    if (uploadResult.presetId === "PAYPAY" && accountMode === "SINGLE_ACCOUNT" && !targetAccountId) {
      setConfigError({
        code: "MISSING_TARGET_ACCOUNT",
        message: t("csvImport.configure.missingTargetAccountError"),
        highlightedNames: [],
      });
      return;
    }

    startTransition(async () => {
      try {
        const presetOptions: Record<string, unknown> =
          uploadResult.presetId === "PAYPAY"
            ? {
                accountMode,
                includePointTransactions,
                methodAccountIds: accountMode === "BY_METHOD" ? methodAccountIds : {},
              }
            : {
                accountMappings,
                categoryMappings,
              };

        await updateSessionConfig(uploadResult.sessionId, {
          presetOptions,
          unmatchedStrategy:
            uploadResult.presetId === "PAYPAY" && accountMode === "BY_METHOD" ? unmatchedStrategy : "STRICT",
          targetAccountId:
            uploadResult.presetId === "PAYPAY" && accountMode === "SINGLE_ACCOUNT"
              ? targetAccountId || null
              : null,
        });

        const res = await commitImport(uploadResult.sessionId);
        setCommitResult(res);
        setStep("completed");

        notification.success(t("csvImport.completed.importedToast", { count: res.importedCount }));

        const hist = await listImportHistory(10);
        setHistory(hist.items || []);
      } catch (err: unknown) {
        setConfigError(extractConfigFeedback(err, t));
      }
    });
  };

  const handleDownloadError = async (sessionId: string) => {
    try {
      const blob = await downloadErrorReport(sessionId);
      const url = window.URL.createObjectURL(blob);
      const a = document.createElement("a");
      a.href = url;
      a.download = `import_errors_${sessionId.slice(0, 8)}.csv`;
      document.body.appendChild(a);
      a.click();
      window.URL.revokeObjectURL(url);
      document.body.removeChild(a);
      notification.info(t("csvImport.completed.downloadingErrorReportToast"));
    } catch (err: unknown) {
      notification.error(
        err instanceof Error ? err.message : t("csvImport.completed.downloadErrorReportFailed"),
      );
    }
  };

  const handleReset = () => {
    setUploadResult(null);
    setUploadError(null);
    setConfigError(null);
    setCommitResult(null);
    setStep("upload");
  };

  const formatPresetBadge = (presetId?: string | null) => {
    if (presetId === "PAYPAY") return "PayPay";
    if (presetId === "KAKEIBO_EXPORT") return "Kakeibo Export";
    return t("csvImport.history.legacyPresetBadge");
  };

  const getLocalizedPresetName = (preset: CsvPresetDescriptor) => {
    if (preset.presetId === "PAYPAY") return t("csvImport.upload.paypayName");
    if (preset.presetId === "KAKEIBO_EXPORT") return t("csvImport.upload.kakeiboName");
    return preset.label;
  };

  const getLocalizedPresetDescription = (preset: CsvPresetDescriptor) => {
    if (preset.presetId === "PAYPAY") return t("csvImport.upload.paypayDescription");
    if (preset.presetId === "KAKEIBO_EXPORT") return t("csvImport.upload.kakeiboDescription");
    return preset.description;
  };

  return (
    <div className="space-y-6">
      {/* Header */}
      <div>
        <h1 className="text-xl font-bold tracking-tight text-[var(--color-text-base)]">
          {t("csvImport.title")}
        </h1>
        <p className="mt-1 text-sm text-[var(--color-text-muted)]">{t("csvImport.subtitle")}</p>
      </div>

      {/* Stepper indicator */}
      <div className="flex items-center gap-2 text-sm font-medium">
        <span
          className={`flex h-7 w-7 items-center justify-center rounded-full ${
            step === "upload"
              ? "bg-[var(--color-primary)] text-white"
              : "bg-[var(--color-surface-muted)] text-[var(--color-text-muted)]"
          }`}
        >
          1
        </span>
        <span
          className={step === "upload" ? "text-[var(--color-text-base)]" : "text-[var(--color-text-muted)]"}
        >
          {t("csvImport.steps.upload")}
        </span>
        <span className="text-[var(--color-border-strong)]">──</span>
        <span
          className={`flex h-7 w-7 items-center justify-center rounded-full ${
            step === "configure"
              ? "bg-[var(--color-primary)] text-white"
              : "bg-[var(--color-surface-muted)] text-[var(--color-text-muted)]"
          }`}
        >
          2
        </span>
        <span
          className={
            step === "configure" ? "text-[var(--color-text-base)]" : "text-[var(--color-text-muted)]"
          }
        >
          {t("csvImport.steps.configure")}
        </span>
        <span className="text-[var(--color-border-strong)]">──</span>
        <span
          className={`flex h-7 w-7 items-center justify-center rounded-full ${
            step === "completed"
              ? "bg-[var(--color-primary)] text-white"
              : "bg-[var(--color-surface-muted)] text-[var(--color-text-muted)]"
          }`}
        >
          3
        </span>
        <span
          className={
            step === "completed" ? "text-[var(--color-text-base)]" : "text-[var(--color-text-muted)]"
          }
        >
          {t("csvImport.steps.completed")}
        </span>
      </div>

      {/* STEP 1: UPLOAD */}
      {step === "upload" && (
        <Surface padding="none" className="space-y-5 p-6">
          {/* Supported formats & preset selector */}
          <div className="grid grid-cols-1 gap-4 md:grid-cols-2">
            <div>
              <SelectField
                id="csv-preset-select"
                label={t("csvImport.upload.presetLabel")}
                value={selectedPresetId}
                onChange={(e) => {
                  setSelectedPresetId(e.target.value);
                  setUploadError(null);
                }}
              >
                <option value="AUTO">{t("csvImport.upload.autoDetectOption")}</option>
                {presets.map((p) => (
                  <option key={p.presetId} value={p.presetId}>
                    {getLocalizedPresetName(p)}
                  </option>
                ))}
              </SelectField>
            </div>

            <div className="rounded-lg border border-[var(--color-border-subtle)] bg-[var(--color-surface-muted)] p-3 text-xs text-[var(--color-text-muted)]">
              <p className="font-semibold text-[var(--color-text-base)]">
                {t("csvImport.upload.supportedFormatsTitle")}
              </p>
              <ul className="mt-1 space-y-1">
                {presets.length > 0 ? (
                  presets.map((p) => (
                    <li key={p.presetId}>
                      <span className="font-medium text-[var(--color-text-base)]">
                        {getLocalizedPresetName(p)}:
                      </span>{" "}
                      {getLocalizedPresetDescription(p)}
                    </li>
                  ))
                ) : (
                  <>
                    <li>
                      <span className="font-medium text-[var(--color-text-base)]">
                        {t("csvImport.upload.paypayName")}:
                      </span>{" "}
                      {t("csvImport.upload.paypayDescription")}
                    </li>
                    <li>
                      <span className="font-medium text-[var(--color-text-base)]">
                        {t("csvImport.upload.kakeiboName")}:
                      </span>{" "}
                      {t("csvImport.upload.kakeiboDescription")}
                    </li>
                  </>
                )}
              </ul>
            </div>
          </div>

          {uploadError && (
            <div
              role="alert"
              className="rounded-lg border border-red-300 bg-red-50 p-4 text-sm text-red-900 dark:border-red-900/60 dark:bg-red-950/40 dark:text-red-200"
            >
              <p className="font-semibold">{uploadError.message}</p>
              {uploadError.missingColumns.length > 0 && (
                <p className="mt-1 text-xs">
                  {t("csvImport.upload.missingColumns")}{" "}
                  <span className="font-mono">{uploadError.missingColumns.join(", ")}</span>
                </p>
              )}
              {uploadError.duplicateColumns.length > 0 && (
                <p className="mt-1 text-xs">
                  {t("csvImport.upload.duplicateColumns")}{" "}
                  <span className="font-mono">{uploadError.duplicateColumns.join(", ")}</span>
                </p>
              )}
              {uploadError.candidates.length > 0 && (
                <div className="mt-2 flex flex-wrap gap-2">
                  {uploadError.candidates.map((c) => (
                    <Button
                      key={c.presetId}
                      type="button"
                      variant="secondary"
                      size="sm"
                      onClick={() => {
                        setSelectedPresetId(c.presetId);
                        setUploadError(null);
                      }}
                    >
                      {t("csvImport.upload.choosePresetCandidate", { label: c.label })}
                    </Button>
                  ))}
                </div>
              )}
            </div>
          )}

          <div
            onDragOver={(e) => {
              e.preventDefault();
              setDragOver(true);
            }}
            onDragLeave={() => setDragOver(false)}
            onDrop={(e) => {
              e.preventDefault();
              setDragOver(false);
              const file = e.dataTransfer.files?.[0];
              if (file) handleFileUpload(file);
            }}
            className={`flex flex-col items-center justify-center rounded-xl border-2 border-dashed p-10 text-center transition ${
              dragOver
                ? "border-[var(--color-primary)] bg-[var(--color-surface-muted)]"
                : "border-[var(--color-border-subtle)] hover:border-[var(--color-border-strong)]"
            }`}
          >
            <div className="flex h-12 w-12 items-center justify-center rounded-full bg-[var(--color-surface-muted)] text-xl">
              📄
            </div>
            <h3 className="mt-3 text-sm font-semibold text-[var(--color-text-base)]">
              {t("csvImport.upload.dropzoneTitle")}
            </h3>
            <p className="mt-1 text-xs text-[var(--color-text-muted)]">
              {t("csvImport.upload.dropzoneSubtitle")}
            </p>
            <label className={buttonClassName({ variant: "secondary", className: "mt-4 cursor-pointer" })}>
              <span>{t("csvImport.upload.chooseFileButton")}</span>
              <input
                type="file"
                accept=".csv,.txt"
                className="hidden"
                disabled={isPending}
                onChange={(e) => {
                  const file = e.target.files?.[0];
                  if (file) handleFileUpload(file);
                }}
              />
            </label>
          </div>
        </Surface>
      )}

      {/* STEP 2: CONFIGURE & PREVIEW */}
      {step === "configure" && uploadResult && (
        <div className="space-y-6">
          {/* Detected preset summary */}
          <Surface padding="none" className="flex flex-wrap items-center justify-between gap-4 p-4">
            <div className="flex flex-wrap items-center gap-3 text-sm">
              <span className="inline-flex items-center rounded-full bg-emerald-100 px-2.5 py-0.5 text-xs font-semibold text-emerald-800 dark:bg-emerald-950/60 dark:text-emerald-200">
                {t("csvImport.configure.presetBadge", {
                  label: uploadResult.presetLabel,
                  version: uploadResult.schemaVersion,
                })}
              </span>
              <span>
                <span className="font-semibold text-[var(--color-text-base)]">
                  {t("csvImport.configure.encodingLabel")}
                </span>{" "}
                <span className="rounded bg-[var(--color-surface-muted)] px-2 py-0.5 font-mono text-xs">
                  {uploadResult.detectedEncoding}
                </span>
              </span>
              <span>
                <span className="font-semibold text-[var(--color-text-base)]">
                  {t("csvImport.configure.rowCountLabel")}
                </span>{" "}
                {uploadResult.estimatedTotalRows}
              </span>
            </div>
            <button
              type="button"
              onClick={handleReset}
              className="text-xs font-medium text-[var(--color-text-muted)] hover:underline"
            >
              {t("csvImport.configure.chooseOtherFile")}
            </button>
          </Surface>

          {/* Read columns summary */}
          <Surface padding="none" className="p-4">
            <p className="text-xs font-semibold text-[var(--color-text-base)]">
              {t("csvImport.configure.readColumnsTitle")}
            </p>
            <div className="mt-2 flex flex-wrap gap-1.5">
              {uploadResult.headers.map((header) => (
                <span
                  key={header}
                  className="rounded border border-[var(--color-border-subtle)] bg-[var(--color-surface-muted)] px-2 py-0.5 font-mono text-xs text-[var(--color-text-base)]"
                >
                  {header}
                </span>
              ))}
            </div>
          </Surface>

          {configError && (
            <div
              role="alert"
              className="rounded-lg border border-red-300 bg-red-50 p-4 text-sm text-red-900 dark:border-red-900/60 dark:bg-red-950/40 dark:text-red-200"
            >
              <p className="font-semibold">{configError.message}</p>
              {configError.highlightedNames.length > 0 && (
                <p className="mt-1 text-xs">
                  {t("csvImport.configure.checkItemsLabel")}{" "}
                  <span className="font-mono font-semibold">{configError.highlightedNames.join(", ")}</span>
                </p>
              )}
            </div>
          )}

          {/* PAYPAY PRESET CONFIGURATION */}
          {uploadResult.presetId === "PAYPAY" && (
            <Surface padding="none" className="space-y-5 p-6">
              <div>
                <h2 className="text-base font-semibold text-[var(--color-text-base)]">
                  {t("csvImport.configure.paypayTitle")}
                </h2>
                <p className="mt-1 text-xs text-[var(--color-text-muted)]">
                  {t("csvImport.configure.paypayTopUpNotice")}
                </p>
              </div>

              {/* Point movements toggle */}
              <label className="flex items-start gap-2.5 rounded-lg border border-[var(--color-border-subtle)] p-3 text-sm">
                <input
                  type="checkbox"
                  checked={includePointTransactions}
                  onChange={(e) => setIncludePointTransactions(e.target.checked)}
                  className="mt-0.5 h-4 w-4"
                />
                <span>
                  <span className="font-medium text-[var(--color-text-base)]">
                    {t("csvImport.configure.paypayPointsLabel")}
                  </span>
                  <span className="block text-xs text-[var(--color-text-muted)]">
                    {t("csvImport.configure.paypayPointsHelp")}
                  </span>
                </span>
              </label>

              {/* Account mode selector */}
              <div className="space-y-3">
                <label className="label-sm block">{t("csvImport.configure.accountModeLabel")}</label>
                <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
                  <button
                    type="button"
                    onClick={() => setAccountMode("SINGLE_ACCOUNT")}
                    className={`rounded-lg border p-3 text-left text-sm transition ${
                      accountMode === "SINGLE_ACCOUNT"
                        ? "border-[var(--color-primary)] bg-[var(--color-surface-muted)] font-semibold"
                        : "border-[var(--color-border-subtle)]"
                    }`}
                  >
                    {t("csvImport.configure.singleAccountTitle")}
                    <span className="mt-0.5 block text-xs font-normal text-[var(--color-text-muted)]">
                      {t("csvImport.configure.singleAccountDesc")}
                    </span>
                  </button>
                  <button
                    type="button"
                    onClick={() => setAccountMode("BY_METHOD")}
                    className={`rounded-lg border p-3 text-left text-sm transition ${
                      accountMode === "BY_METHOD"
                        ? "border-[var(--color-primary)] bg-[var(--color-surface-muted)] font-semibold"
                        : "border-[var(--color-border-subtle)]"
                    }`}
                  >
                    {t("csvImport.configure.byMethodTitle")}
                    <span className="mt-0.5 block text-xs font-normal text-[var(--color-text-muted)]">
                      {t("csvImport.configure.byMethodDesc")}
                    </span>
                  </button>
                </div>
              </div>

              {accountMode === "SINGLE_ACCOUNT" ? (
                <div>
                  <SelectField
                    id="paypay-single-account"
                    label={
                      <>
                        {t("csvImport.configure.targetJpyAccountLabel")}{" "}
                        <span className="text-red-500">*</span>
                      </>
                    }
                    value={targetAccountId}
                    onChange={(e) => setTargetAccountId(e.target.value)}
                  >
                    <option value="">{t("csvImport.configure.targetJpyAccountPlaceholder")}</option>
                    {activeJpyAccounts.map((a) => (
                      <option key={a.id} value={a.id}>
                        {a.name} ({a.type})
                      </option>
                    ))}
                  </SelectField>
                  {activeJpyAccounts.length === 0 && (
                    <p className="mt-2 text-xs text-amber-700 dark:text-amber-300">
                      {t("csvImport.configure.noJpyAccountWarning")}
                    </p>
                  )}
                </div>
              ) : (
                <div className="space-y-4">
                  <div>
                    <SelectField
                      id="paypay-unmatched-strategy"
                      label={t("csvImport.configure.unmatchedStrategyLabel")}
                      value={unmatchedStrategy}
                      onChange={(e) => setUnmatchedStrategy(e.target.value as UnmatchedFieldStrategy)}
                    >
                      <option value="STRICT">{t("csvImport.configure.strategyStrictOption")}</option>
                      <option value="AUTO_CREATE">{t("csvImport.configure.strategyAutoCreateOption")}</option>
                    </SelectField>
                  </div>

                  <div className="space-y-2.5">
                    <p className="text-xs font-semibold text-[var(--color-text-base)]">
                      {t("csvImport.configure.observedMethodsTitle", {
                        count: visiblePayPayMethods.length,
                      })}
                    </p>
                    {visiblePayPayMethods.map((method) => {
                      const rowCount = includePointTransactions
                        ? method.withPointsRowCount
                        : method.defaultRowCount;
                      const mappedId = methodAccountIds[method.methodKey] || "";
                      return (
                        <div
                          key={method.methodKey}
                          className="flex flex-col gap-2 rounded-lg border border-[var(--color-border-subtle)] p-3 sm:flex-row sm:items-center sm:justify-between"
                        >
                          <div className="text-sm">
                            <p className="font-medium text-[var(--color-text-base)]">
                              {method.displayLabel}{" "}
                              <span className="text-xs font-normal text-[var(--color-text-muted)]">
                                ({t("csvImport.configure.rowCountShort", { count: rowCount })})
                              </span>
                            </p>
                            {method.combinedSource && (
                              <p className="text-xs text-[var(--color-text-muted)]">
                                {t("csvImport.configure.combinedSourceHint")}
                              </p>
                            )}
                            {!method.autoCreatable && !mappedId && (
                              <p className="text-xs text-amber-700 dark:text-amber-300">
                                {t("csvImport.configure.manualMappingRequiredHint")}
                              </p>
                            )}
                            {method.autoCreatable && unmatchedStrategy === "AUTO_CREATE" && !mappedId && (
                              <p className="text-xs text-emerald-700 dark:text-emerald-300">
                                {t("csvImport.configure.willAutoCreateHint", {
                                  accountType: method.suggestedAccountType || "ewallet",
                                })}
                              </p>
                            )}
                          </div>
                          <SelectField
                            aria-label={t("csvImport.configure.methodAccountAriaLabel", {
                              label: method.displayLabel,
                            })}
                            value={mappedId}
                            onChange={(e) =>
                              setMethodAccountIds({
                                ...methodAccountIds,
                                [method.methodKey]: e.target.value,
                              })
                            }
                            wrapperClassName="w-full sm:w-64"
                            controlClassName="py-2 text-sm"
                          >
                            <option value="">
                              {method.autoCreatable && unmatchedStrategy === "AUTO_CREATE"
                                ? t("csvImport.configure.autoCreateOptionPlaceholder")
                                : t("csvImport.configure.targetJpyAccountPlaceholder")}
                            </option>
                            {activeJpyAccounts.map((a) => (
                              <option key={a.id} value={a.id}>
                                {a.name} ({a.type})
                              </option>
                            ))}
                          </SelectField>
                        </div>
                      );
                    })}
                  </div>
                </div>
              )}

              <div className="flex justify-end gap-3 pt-2">
                <Button type="button" variant="secondary" onClick={handleReset}>
                  {t("csvImport.configure.cancelButton")}
                </Button>
                <Button
                  type="button"
                  variant="primary"
                  onClick={handleCommit}
                  loading={isPending}
                  loadingLabel={t("csvImport.configure.processingButton")}
                >
                  {t("csvImport.configure.confirmImportButton")}
                </Button>
              </div>
            </Surface>
          )}

          {/* KAKEIBO EXPORT PRESET CONFIGURATION */}
          {uploadResult.presetId === "KAKEIBO_EXPORT" && (
            <Surface padding="none" className="space-y-5 p-6">
              <div>
                <h2 className="text-base font-semibold text-[var(--color-text-base)]">
                  {t("csvImport.configure.kakeiboTitle")}
                </h2>
                <p className="mt-1 text-xs text-[var(--color-text-muted)]">
                  {t("csvImport.configure.kakeiboNoDedupeWarning")}
                </p>
              </div>

              <div className="space-y-3">
                <p className="text-xs font-semibold text-[var(--color-text-base)]">
                  {t("csvImport.configure.kakeiboAccountsTitle", { count: kakeiboAccounts.length })}
                </p>
                {kakeiboAccounts.map((accRef) => (
                  <div
                    key={accRef.name}
                    className="flex flex-col gap-2 rounded-lg border border-[var(--color-border-subtle)] p-3 sm:flex-row sm:items-center sm:justify-between"
                  >
                    <div className="text-sm">
                      <p className="font-medium text-[var(--color-text-base)]">
                        {accRef.name}{" "}
                        <span className="text-xs font-normal text-[var(--color-text-muted)]">
                          ({accRef.currencies.join(", ")})
                        </span>
                      </p>
                      {accRef.ambiguous && (
                        <p className="text-xs text-amber-700 dark:text-amber-300">
                          {t("csvImport.configure.ambiguousAccountHint")}
                        </p>
                      )}
                    </div>
                    <SelectField
                      aria-label={t("csvImport.configure.accountMappingAriaLabel", {
                        name: accRef.name,
                      })}
                      value={accountMappings[accRef.name] || ""}
                      onChange={(e) =>
                        setAccountMappings({
                          ...accountMappings,
                          [accRef.name]: e.target.value,
                        })
                      }
                      wrapperClassName="w-full sm:w-64"
                      controlClassName="py-2 text-sm"
                    >
                      <option value="">{t("csvImport.configure.selectAccountPlaceholder")}</option>
                      {activeAccounts.map((a) => (
                        <option key={a.id} value={a.id}>
                          {a.name} ({a.currency})
                        </option>
                      ))}
                    </SelectField>
                  </div>
                ))}
              </div>

              {kakeiboCategories.length > 0 && (
                <div className="space-y-3">
                  <p className="text-xs font-semibold text-[var(--color-text-base)]">
                    {t("csvImport.configure.kakeiboCategoriesTitle", {
                      count: kakeiboCategories.length,
                    })}
                  </p>
                  {kakeiboCategories.map((catRef) => {
                    const catKey = getKakeiboCategoryKey(catRef);
                    const catType = getKakeiboCategoryType(catRef);
                    const catTypeLabel = catType ?? catRef.transactionTypes.join(", ");
                    const matchingCategories = catType
                      ? categories.filter((c) => c.type.toLowerCase() === catType)
                      : categories;

                    return (
                      <div
                        key={catKey}
                        className="flex flex-col gap-2 rounded-lg border border-[var(--color-border-subtle)] p-3 sm:flex-row sm:items-center sm:justify-between"
                      >
                        <div className="text-sm">
                          <p className="font-medium text-[var(--color-text-base)]">
                            {catRef.name}{" "}
                            <span className="text-xs font-normal text-[var(--color-text-muted)]">
                              ({catTypeLabel})
                            </span>
                          </p>
                          {catRef.ambiguous && (
                            <p className="text-xs text-amber-700 dark:text-amber-300">
                              {t("csvImport.configure.ambiguousCategoryHint")}
                            </p>
                          )}
                        </div>
                        <SelectField
                          aria-label={t("csvImport.configure.categoryMappingAriaLabel", {
                            name: catRef.name,
                            type: catTypeLabel,
                          })}
                          value={categoryMappings[catKey] || ""}
                          onChange={(e) =>
                            setCategoryMappings({
                              ...categoryMappings,
                              [catKey]: e.target.value,
                            })
                          }
                          wrapperClassName="w-full sm:w-64"
                          controlClassName="py-2 text-sm"
                        >
                          <option value="">{t("csvImport.configure.selectCategoryPlaceholder")}</option>
                          {matchingCategories.map((c) => (
                            <option key={c.id} value={c.id}>
                              {c.name} ({c.type})
                            </option>
                          ))}
                        </SelectField>
                      </div>
                    );
                  })}
                </div>
              )}

              <div className="flex justify-end gap-3 pt-2">
                <Button type="button" variant="secondary" onClick={handleReset}>
                  {t("csvImport.configure.cancelButton")}
                </Button>
                <Button
                  type="button"
                  variant="primary"
                  onClick={handleCommit}
                  loading={isPending}
                  loadingLabel={t("csvImport.configure.processingButton")}
                >
                  {t("csvImport.configure.confirmImportButton")}
                </Button>
              </div>
            </Surface>
          )}

          {/* Preview rows table */}
          <Surface padding="none" className="overflow-hidden">
            <div className="border-b border-[var(--color-border-subtle)] px-6 py-4">
              <h3 className="text-sm font-semibold text-[var(--color-text-base)]">
                {t("csvImport.configure.previewRowsTitle")}
              </h3>
            </div>
            <div className="overflow-x-auto">
              <table className="w-full text-left text-xs">
                <thead className="bg-[var(--color-surface-muted)] text-[var(--color-text-muted)]">
                  <tr>
                    {uploadResult.headers.map((h, i) => (
                      <th key={i} className="whitespace-nowrap px-4 py-2 font-medium">
                        {h}
                      </th>
                    ))}
                  </tr>
                </thead>
                <tbody className="divide-y divide-[var(--color-border-subtle)]">
                  {uploadResult.previewRows.map((row, rIdx) => (
                    <tr key={rIdx}>
                      {row.map((cell, cIdx) => (
                        <td
                          key={cIdx}
                          className="max-w-[200px] truncate whitespace-nowrap px-4 py-2 text-[var(--color-text-base)]"
                        >
                          {cell}
                        </td>
                      ))}
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </Surface>
        </div>
      )}

      {/* STEP 3: COMPLETED */}
      {step === "completed" && commitResult && (
        <Surface padding="none" className="space-y-6 p-6 text-center">
          <div className="mx-auto flex h-16 w-16 items-center justify-center rounded-full bg-emerald-100 text-3xl dark:bg-emerald-950/60">
            ✅
          </div>
          <div>
            <h2 className="text-lg font-bold text-[var(--color-text-base)]">
              {t("csvImport.completed.title")}
            </h2>
            <p className="mt-1 text-sm text-[var(--color-text-muted)]">{t("csvImport.completed.subtitle")}</p>
          </div>

          <div className="mx-auto grid max-w-2xl grid-cols-2 gap-4 sm:grid-cols-4">
            <div className="rounded-lg bg-[var(--color-surface-muted)] p-4">
              <div className="text-2xl font-bold text-emerald-600">{commitResult.importedCount}</div>
              <div className="text-xs text-[var(--color-text-muted)]">
                {t("csvImport.completed.importedMetric")}
              </div>
            </div>
            <div className="rounded-lg bg-[var(--color-surface-muted)] p-4">
              <div className="text-2xl font-bold text-slate-600 dark:text-slate-300">
                {commitResult.filteredCount}
              </div>
              <div className="text-xs text-[var(--color-text-muted)]">
                {t("csvImport.completed.filteredMetric")}
              </div>
            </div>
            <div className="rounded-lg bg-[var(--color-surface-muted)] p-4">
              <div className="text-2xl font-bold text-blue-600">{commitResult.duplicateCount}</div>
              <div className="text-xs text-[var(--color-text-muted)]">
                {t("csvImport.completed.duplicateMetric")}
              </div>
            </div>
            <div className="rounded-lg bg-[var(--color-surface-muted)] p-4">
              <div className="text-2xl font-bold text-amber-600">{commitResult.errorCount}</div>
              <div className="text-xs text-[var(--color-text-muted)]">
                {t("csvImport.completed.errorMetric")}
              </div>
            </div>
          </div>

          {commitResult.errorReportAvailable && (
            <div className="mx-auto max-w-md rounded-lg border border-amber-200 bg-amber-50 p-4 dark:border-amber-900/50 dark:bg-amber-950/30">
              <p className="text-xs font-medium text-amber-800 dark:text-amber-300">
                {t("csvImport.completed.errorReportNotice")}
              </p>
              <Button
                type="button"
                variant="secondary"
                size="sm"
                onClick={() => handleDownloadError(commitResult.sessionId)}
                className="mt-3"
              >
                {t("csvImport.completed.downloadErrorReportButton")}
              </Button>
            </div>
          )}

          <div className="flex justify-center gap-3 pt-2">
            <Button type="button" variant="secondary" onClick={handleReset}>
              {t("csvImport.completed.importAnotherButton")}
            </Button>
            <Link href="/transactions" className={buttonClassName({ variant: "primary" })}>
              {t("csvImport.completed.viewTransactionsButton")}
            </Link>
          </div>
        </Surface>
      )}

      {/* HISTORY SECTION */}
      {history.length > 0 && (
        <Surface padding="none" className="overflow-hidden">
          <div className="border-b border-[var(--color-border-subtle)] px-6 py-4">
            <h3 className="text-sm font-semibold text-[var(--color-text-base)]">
              {t("csvImport.history.title")}
            </h3>
          </div>
          <div className="overflow-x-auto">
            <table className="w-full text-left text-xs">
              <thead className="bg-[var(--color-surface-muted)] text-[var(--color-text-muted)]">
                <tr>
                  <th className="px-6 py-3 font-medium">{t("csvImport.history.colFile")}</th>
                  <th className="px-6 py-3 font-medium">{t("csvImport.history.colPreset")}</th>
                  <th className="px-6 py-3 font-medium">{t("csvImport.history.colStatus")}</th>
                  <th className="px-6 py-3 font-medium">{t("csvImport.history.colImported")}</th>
                  <th className="px-6 py-3 font-medium">{t("csvImport.history.colFiltered")}</th>
                  <th className="px-6 py-3 font-medium">{t("csvImport.history.colDuplicates")}</th>
                  <th className="px-6 py-3 font-medium">{t("csvImport.history.colErrors")}</th>
                  <th className="px-6 py-3 font-medium">{t("csvImport.history.colCreatedAt")}</th>
                  <th className="px-6 py-3 text-right font-medium">{t("csvImport.history.colActions")}</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-[var(--color-border-subtle)]">
                {history.map((item) => (
                  <tr key={item.sessionId} className="hover:bg-[var(--color-surface-muted)]">
                    <td className="px-6 py-3 font-medium text-[var(--color-text-base)]">
                      {item.originalFilename}
                    </td>
                    <td className="px-6 py-3 text-[var(--color-text-muted)]">
                      {formatPresetBadge(item.presetId)}
                    </td>
                    <td className="px-6 py-3">
                      <span className="inline-flex rounded-full bg-[var(--color-surface-muted)] px-2 py-0.5 text-[10px] font-semibold text-[var(--color-text-base)]">
                        {item.status}
                      </span>
                    </td>
                    <td className="px-6 py-3 text-emerald-600">{item.committedCount ?? 0}</td>
                    <td className="px-6 py-3 text-slate-600 dark:text-slate-300">
                      {item.filteredCount ?? 0}
                    </td>
                    <td className="px-6 py-3 text-blue-600">{item.duplicateCount ?? 0}</td>
                    <td className="px-6 py-3 text-amber-600">{item.errorRows ?? 0}</td>
                    <td className="px-6 py-3 text-[var(--color-text-muted)]">
                      {new Date(item.createdAt).toLocaleString()}
                    </td>
                    <td className="px-6 py-3 text-right">
                      {item.hasErrorReport && (
                        <button
                          type="button"
                          onClick={() => handleDownloadError(item.sessionId)}
                          className="text-xs font-medium text-[var(--color-primary)] hover:underline"
                        >
                          {t("csvImport.history.downloadErrorsAction")}
                        </button>
                      )}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </Surface>
      )}
    </div>
  );
}
