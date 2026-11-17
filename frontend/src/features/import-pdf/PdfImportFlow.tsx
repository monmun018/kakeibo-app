"use client";

import { useQuery } from "@tanstack/react-query";
import { AlertTriangle, Check, FileUp } from "lucide-react";
import Link from "next/link";
import { useMemo, useRef, useState } from "react";
import { Breadcrumb } from "../../components/breadcrumb";
import { Button } from "../../components/button";
import { useDevice } from "../../components/device-provider";
import { useI18n } from "../../components/i18n-provider";
import { useNotification } from "../../components/notification-provider";
import { ProtectedShell } from "../../components/protected-shell";
import { EmptyState, ErrorState, LoadingState } from "../../components/ui/empty-state";
import { Surface } from "../../components/ui/surface";
import { usePageHeader } from "../../hooks/use-page-header";
import { extractErrorMessage } from "../../lib/api-error";
import { useSafeQueryClient } from "../../lib/query-client";
import { importPdfBreadcrumb } from "../../lib/route-context";
import { type Account, listAccounts } from "../accounts";
import { type Category, listCategories } from "../categories";
import { commitImport, createImportPreview } from "./api";
import { PdfImportDesktopTable } from "./desktop/PreviewTable";
import { formatPdfImportItemLabel } from "./format";
import { PdfImportMobileCards } from "./mobile/PreviewCards";
import type { ImportItem, ImportPreview, ImportResult } from "./model";

type Step = "upload" | "review" | "issues" | "confirm";

const steps: Array<{ id: Step; labelKey: string }> = [
  { id: "upload", labelKey: "pdfImport.stepUpload" },
  { id: "review", labelKey: "pdfImport.stepReview" },
  { id: "issues", labelKey: "pdfImport.stepIssues" },
  { id: "confirm", labelKey: "pdfImport.stepConfirm" },
];

function rowIndex(item: ImportItem, fallback: number) {
  const parsed = Number(item.id.replace("row-", ""));
  return Number.isFinite(parsed) ? parsed : fallback;
}

const EMPTY_ACCOUNTS: Account[] = [];
const EMPTY_CATEGORIES: Category[] = [];

export function PdfImportFlow() {
  const { t } = useI18n();
  usePageHeader({ title: t("toolsPage.startImport") }, [t]);
  const isMobile = useDevice() === "mobile";
  const notification = useNotification();
  const queryClient = useSafeQueryClient();
  const [step, setStep] = useState<Step>("upload");
  const [file, setFile] = useState<File | null>(null);
  const fileInputRef = useRef<HTMLInputElement>(null);
  const [accountId, setAccountId] = useState("");
  const [categoryId, setCategoryId] = useState("");
  const [profileHint, setProfileHint] = useState("AUTO");
  const [dedupeStrategy, setDedupeStrategy] = useState("SKIP");
  const [noteTemplate, setNoteTemplate] = useState("{description}");
  const [preview, setPreview] = useState<ImportPreview | null>(null);
  const [selectedIds, setSelectedIds] = useState<Set<string>>(new Set());
  const [result, setResult] = useState<ImportResult | null>(null);
  const [previewing, setPreviewing] = useState(false);
  const [committing, setCommitting] = useState(false);
  const [error, setError] = useState("");

  const {
    data: references,
    isLoading: loadingReferences,
    error: referencesError,
    refetch: reloadReferences,
  } = useQuery(
    {
      queryKey: ["import-pdf", "references"],
      queryFn: async () => {
        const [nextAccounts, nextCategories] = await Promise.all([listAccounts(), listCategories()]);
        return { accounts: nextAccounts, categories: nextCategories };
      },
      staleTime: 0,
    },
    queryClient,
  );

  const accounts = references?.accounts ?? EMPTY_ACCOUNTS;
  const categories = references?.categories ?? EMPTY_CATEGORIES;

  if (!accountId && accounts.length > 0) {
    setAccountId(accounts[0].id);
  }

  const invalidatePreview = () => {
    setPreview(null);
    setSelectedIds(new Set());
    setResult(null);
    setStep("upload");
  };

  const handleCreatePreview = async () => {
    if (!file) return setError(t("pdfImport.chooseFileError"));
    if (!accountId) return setError(t("pdfImport.chooseAccountError"));
    setPreviewing(true);
    setError("");
    try {
      const currency = accounts.find((account) => account.id === accountId)?.currency;
      const nextPreview = await createImportPreview(file, profileHint, currency);
      setPreview(nextPreview);
      setSelectedIds(new Set(nextPreview.items.map((item) => item.id)));
      setStep("review");
      notification.success(t("pdfImport.previewSuccess"));
    } catch (reason) {
      setError(extractErrorMessage(reason, t) || t("pdfImport.previewError"));
    } finally {
      setPreviewing(false);
    }
  };

  const toggleRow = (id: string) =>
    setSelectedIds((current) => {
      const next = new Set(current);
      if (next.has(id)) next.delete(id);
      else next.add(id);
      return next;
    });

  const selectedItems = useMemo(
    () => preview?.items.filter((item) => selectedIds.has(item.id)) || [],
    [preview, selectedIds],
  );

  const handleCommit = async () => {
    if (!preview || selectedIds.size === 0) return;
    setCommitting(true);
    setError("");
    try {
      const nextResult = await commitImport({
        previewId: preview.previewId,
        accountId,
        categoryId: categoryId || null,
        noteTemplate,
        dedupeStrategy,
        selectedRowIds: preview.items.filter((item) => selectedIds.has(item.id)).map((item) => item.id),
      });
      setResult(nextResult);
      notification.success(t("pdfImport.commitSuccess", { count: nextResult.created }));
    } catch (reason) {
      setError(extractErrorMessage(reason, t) || t("pdfImport.commitError"));
    } finally {
      setCommitting(false);
    }
  };

  if (loadingReferences) return <LoadingState label={t("pdfImport.loadingOptions")} />;

  return (
    <ProtectedShell
      title="Import statement"
      description="Upload, review, resolve issues, and confirm before adding transactions."
      showRouteBreadcrumb={false}
    >
      <Breadcrumb
        items={importPdfBreadcrumb("start", {
          tools: t("navGroups.tools"),
          tool: t("nav.importStatement"),
          overview: t("navGroups.overview"),
          start: t("toolsPage.startImport"),
          history: t("toolsPage.importHistory"),
          detail: t("shell.detail"),
        })}
      />

      {result ? (
        <Surface padding="lg" className="text-center">
          <div className="mx-auto inline-flex h-12 w-12 items-center justify-center rounded-full bg-[var(--color-success-100)] text-[var(--color-success-800)]">
            <Check aria-hidden="true" />
          </div>
          <h2 className="headline-md mt-4 text-[var(--color-text-strong)]">{t("pdfImport.complete")}</h2>
          <div className="body-md mt-3 flex flex-wrap justify-center gap-4 text-[var(--color-text-muted)]">
            <span>{t("pdfImport.created", { count: result.created })}</span>
            <span>{t("pdfImport.skipped", { count: result.skipped })}</span>
            <span>{t("pdfImport.warnings", { count: result.warnings })}</span>
          </div>
          <div className="mt-6 flex flex-wrap justify-center gap-2">
            <Link
              href="/transactions"
              className="label-lg rounded-[14px] bg-[var(--color-primary-700)] px-4 py-2.5 text-white"
            >
              {t("pdfImport.viewTransactions")}
            </Link>
            <Link
              href="/tools/import-pdf/history"
              className="label-lg rounded-[14px] border border-[var(--color-border-default)] px-4 py-2.5 text-[var(--color-text-strong)]"
            >
              {t("pdfImport.history")}
            </Link>
          </div>
        </Surface>
      ) : (
        <div className="space-y-4">
          <ol aria-label={t("pdfImport.progress")} className="grid grid-cols-2 gap-2 sm:grid-cols-4">
            {steps.map((item, index) => {
              const currentIndex = steps.findIndex((candidate) => candidate.id === step);
              const active = item.id === step;
              const complete = index < currentIndex;
              return (
                <li
                  key={item.id}
                  aria-current={active ? "step" : undefined}
                  className={`label-md rounded-[12px] border px-3 py-2 ${
                    active
                      ? "border-[var(--color-primary-400)] bg-[var(--color-primary-50)] text-[var(--color-primary-900)]"
                      : "border-[var(--color-border-subtle)] text-[var(--color-text-muted)]"
                  }`}
                >
                  {complete ? "✓ " : ""}
                  {t(item.labelKey)}
                </li>
              );
            })}
          </ol>

          {referencesError ? (
            <ErrorState
              variant="compact"
              title={t("pdfImport.optionsError")}
              action={
                <Button variant="secondary" onClick={() => void reloadReferences()}>
                  {t("pdfImport.retry")}
                </Button>
              }
            />
          ) : null}
          {error ? <ErrorState variant="compact" title={error} /> : null}

          {step === "upload" ? (
            <Surface padding="lg">
              <h2 className="headline-md text-[var(--color-text-strong)]">
                {t("pdfImport.chooseStatement")}
              </h2>
              <p className="body-md mt-1 text-[var(--color-text-muted)]">
                {t("pdfImport.uploadDescription")}
              </p>
              <fieldset disabled={previewing} className="min-w-0 border-0 p-0">
                <div className="mt-5 grid gap-4 md:grid-cols-2">
                  <label
                    className="md:col-span-2 block cursor-pointer rounded-[16px] border border-dashed border-[var(--color-border-strong)] bg-[var(--color-surface-muted)] p-6 text-center focus-within:ring-4 focus-within:ring-[var(--focus-ring)]"
                    onDragOver={(event) => event.preventDefault()}
                    onDrop={(event) => {
                      event.preventDefault();
                      if (previewing) return;
                      const dropped = event.dataTransfer.files[0];
                      if (fileInputRef.current) fileInputRef.current.value = "";
                      if (
                        dropped &&
                        (dropped.type === "application/pdf" || dropped.name.toLowerCase().endsWith(".pdf"))
                      ) {
                        setFile(dropped);
                        setError("");
                        invalidatePreview();
                      } else {
                        setFile(null);
                        invalidatePreview();
                        setError(t("pdfImport.chooseFileError"));
                      }
                    }}
                  >
                    <FileUp className="mx-auto h-6 w-6 text-[var(--brand-strong)]" aria-hidden="true" />
                    <span className="title-sm mt-2 block text-[var(--color-text-strong)]">
                      {t("pdfImport.dropHint")}
                    </span>
                    <span className="label-lg mt-3 inline-flex rounded-[12px] border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-4 py-2 text-[var(--color-text-strong)]">
                      {t("pdfImport.chooseFile")}
                    </span>
                    {file ? (
                      <span className="body-sm mt-2 block break-all text-[var(--color-text-muted)]">
                        {file.name}
                      </span>
                    ) : null}
                    <input
                      ref={fileInputRef}
                      aria-label={t("pdfImport.chooseFile")}
                      className="sr-only"
                      type="file"
                      accept="application/pdf"
                      onChange={(event) => {
                        setFile(event.target.files?.[0] || null);
                        setError("");
                        invalidatePreview();
                      }}
                    />
                  </label>
                  <label className="body-sm text-[var(--color-text-muted)]">
                    {t("pdfImport.accountLabel")}
                    <select
                      value={accountId}
                      disabled={accounts.length === 0}
                      onChange={(event) => {
                        setAccountId(event.target.value);
                        invalidatePreview();
                      }}
                      className="mt-2 h-11 w-full rounded-[12px] border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-3 text-[var(--color-text-strong)]"
                    >
                      {accounts.length === 0 ? <option value="">—</option> : null}
                      {accounts.map((account) => (
                        <option key={account.id} value={account.id}>
                          {account.name} ({account.currency})
                        </option>
                      ))}
                    </select>
                  </label>
                  {accounts.length === 0 && !referencesError ? (
                    <p className="body-sm md:col-span-2 text-[var(--color-text-muted)]">
                      {t("pdfImport.noAccounts")}{" "}
                      <Link href="/accounts" className="font-semibold text-[var(--brand-strong)] underline">
                        {t("pdfImport.createAccount")}
                      </Link>
                    </p>
                  ) : null}
                </div>
                <details className="mt-5 rounded-[14px] border border-[var(--color-border-subtle)] p-4">
                  <summary className="cursor-pointer font-semibold text-[var(--color-text-strong)]">
                    {t("pdfImport.advancedOptions")}
                  </summary>
                  <div className="mt-4 grid gap-4 md:grid-cols-2">
                    <label className="body-sm text-[var(--color-text-muted)]">
                      {t("pdfImport.categoryLabel")}
                      <select
                        value={categoryId}
                        onChange={(event) => setCategoryId(event.target.value)}
                        className="mt-2 h-11 w-full rounded-[12px] border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-3 text-[var(--color-text-strong)]"
                      >
                        <option value="">{t("pdfImport.none")}</option>
                        {categories.map((category) => (
                          <option key={category.id} value={category.id}>
                            {category.name}
                          </option>
                        ))}
                      </select>
                    </label>
                    <label className="body-sm text-[var(--color-text-muted)]">
                      {t("pdfImport.profileLabel")}
                      <select
                        value={profileHint}
                        onChange={(event) => {
                          setProfileHint(event.target.value);
                          invalidatePreview();
                        }}
                        className="mt-2 h-11 w-full rounded-[12px] border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-3 text-[var(--color-text-strong)]"
                      >
                        <option value="AUTO">{t("pdfImport.automatic")}</option>
                        <option value="SUICA">Suica</option>
                      </select>
                    </label>
                    <label className="body-sm text-[var(--color-text-muted)]">
                      {t("pdfImport.dedupeLabel")}
                      <select
                        value={dedupeStrategy}
                        onChange={(event) => setDedupeStrategy(event.target.value)}
                        className="mt-2 h-11 w-full rounded-[12px] border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-3 text-[var(--color-text-strong)]"
                      >
                        <option value="SKIP">{t("pdfImport.skipDuplicates")}</option>
                        <option value="ABORT">{t("pdfImport.stopDuplicates")}</option>
                        <option value="ALLOW">{t("pdfImport.allowAll")}</option>
                      </select>
                    </label>
                    <label className="body-sm md:col-span-2 text-[var(--color-text-muted)]">
                      {t("pdfImport.noteTemplate")}
                      <input
                        value={noteTemplate}
                        onChange={(event) => setNoteTemplate(event.target.value)}
                        className="mt-2 h-11 w-full rounded-[12px] border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-3 text-[var(--color-text-strong)]"
                      />
                    </label>
                  </div>
                </details>
              </fieldset>
              <Button
                className="mt-5"
                onClick={() => void handleCreatePreview()}
                loading={previewing}
                disabled={!file || !accountId}
              >
                {t("pdfImport.createPreview")}
              </Button>
            </Surface>
          ) : null}

          {step === "review" && preview ? (
            <Surface padding="none" className="overflow-hidden">
              <div className="flex items-center justify-between gap-3 border-b border-[var(--color-border-subtle)] p-5">
                <div>
                  <h2 className="headline-sm text-[var(--color-text-strong)]">
                    {t("pdfImport.reviewTitle")}
                  </h2>
                  <p className="body-sm mt-1 text-[var(--color-text-muted)]">
                    {t("pdfImport.selectedCount", {
                      selected: selectedIds.size,
                      total: preview.items.length,
                    })}
                  </p>
                </div>
                <Button
                  variant="ghost"
                  size="sm"
                  onClick={() =>
                    setSelectedIds(
                      selectedIds.size === preview.items.length
                        ? new Set()
                        : new Set(preview.items.map((item) => item.id)),
                    )
                  }
                >
                  {t(
                    selectedIds.size === preview.items.length ? "pdfImport.clearAll" : "pdfImport.selectAll",
                  )}
                </Button>
              </div>
              {isMobile ? (
                <PdfImportMobileCards
                  items={preview.items}
                  selectedIds={selectedIds}
                  onToggleRow={toggleRow}
                />
              ) : (
                <PdfImportDesktopTable
                  items={preview.items}
                  selectedIds={selectedIds}
                  onToggleRow={toggleRow}
                />
              )}
              <div className="flex justify-between gap-2 border-t border-[var(--color-border-subtle)] p-4">
                <Button variant="secondary" onClick={() => setStep("upload")}>
                  {t("pdfImport.back")}
                </Button>
                <Button onClick={() => setStep("issues")} disabled={selectedIds.size === 0}>
                  {t("pdfImport.continueIssues")}
                </Button>
              </div>
            </Surface>
          ) : null}

          {step === "issues" && preview ? (
            <Surface padding="lg">
              <h2 className="headline-md text-[var(--color-text-strong)]">{t("pdfImport.issuesTitle")}</h2>
              <p className="body-md mt-1 text-[var(--color-text-muted)]">
                {t("pdfImport.issuesDescription")}
              </p>
              {preview.warnings.length === 0 ? (
                <EmptyState variant="compact" title={t("pdfImport.noIssues")} />
              ) : (
                <div className="mt-4 space-y-3">
                  {preview.warnings.map((warning, index) => {
                    const affected =
                      warning.rowIndex === undefined
                        ? undefined
                        : preview.items.find(
                            (item, itemIndex) => rowIndex(item, itemIndex) === warning.rowIndex,
                          );
                    return (
                      <article
                        key={`${warning.code}-${index}`}
                        className="rounded-[14px] border border-[var(--color-warning-300)] bg-[var(--color-warning-50)] p-4"
                      >
                        <div className="flex items-start gap-3">
                          <AlertTriangle className="mt-0.5 h-5 w-5 text-[var(--color-warning-800)]" />
                          <div className="min-w-0 flex-1">
                            <p className="title-sm text-[var(--color-text-strong)]">
                              {warning.code || t("pdfImport.parserWarning")}
                            </p>
                            <p className="body-sm mt-1 text-[var(--color-text-base)]">
                              {warning.message || warning.rawLine || t("pdfImport.warningFallback")}
                            </p>
                            {affected && selectedIds.has(affected.id) ? (
                              <Button
                                variant="secondary"
                                size="sm"
                                className="mt-3"
                                onClick={() => toggleRow(affected.id)}
                              >
                                {t("pdfImport.exclude", {
                                  item: formatPdfImportItemLabel(
                                    affected,
                                    t("pdfImport.untitledTransaction"),
                                  ),
                                })}
                              </Button>
                            ) : affected ? (
                              <p className="label-md mt-3 text-[var(--color-text-muted)]">
                                {t("pdfImport.excluded", {
                                  item: formatPdfImportItemLabel(
                                    affected,
                                    t("pdfImport.untitledTransaction"),
                                  ),
                                })}
                              </p>
                            ) : null}
                          </div>
                        </div>
                      </article>
                    );
                  })}
                </div>
              )}
              <div className="mt-5 flex justify-between gap-2">
                <Button variant="secondary" onClick={() => setStep("review")}>
                  {t("pdfImport.backReview")}
                </Button>
                <Button onClick={() => setStep("confirm")} disabled={selectedIds.size === 0}>
                  {t("pdfImport.continueConfirm")}
                </Button>
              </div>
            </Surface>
          ) : null}

          {step === "confirm" && preview ? (
            <Surface padding="lg">
              <h2 className="headline-md text-[var(--color-text-strong)]">{t("pdfImport.confirmTitle")}</h2>
              <p className="title-sm mt-4 text-[var(--color-text-strong)]">
                {t(
                  selectedItems.length === 1
                    ? "pdfImport.transactionSelected"
                    : "pdfImport.transactionsSelected",
                  { count: selectedItems.length },
                )}
              </p>
              <dl className="body-md mt-4 grid gap-3 rounded-[14px] bg-[var(--color-surface-muted)] p-4 sm:grid-cols-2">
                <div>
                  <dt className="text-[var(--color-text-muted)]">{t("pdfImport.account")}</dt>
                  <dd className="font-semibold text-[var(--color-text-strong)]">
                    {accounts.find((account) => account.id === accountId)?.name}
                  </dd>
                </div>
                <div>
                  <dt className="text-[var(--color-text-muted)]">{t("pdfImport.dedupeLabel")}</dt>
                  <dd className="font-semibold text-[var(--color-text-strong)]">
                    {t(
                      dedupeStrategy === "SKIP"
                        ? "pdfImport.skipDuplicates"
                        : dedupeStrategy === "ABORT"
                          ? "pdfImport.stopDuplicates"
                          : "pdfImport.allowAll",
                    )}
                  </dd>
                </div>
              </dl>
              <div className="mt-5 flex justify-between gap-2">
                <Button variant="secondary" onClick={() => setStep("issues")}>
                  {t("pdfImport.backIssues")}
                </Button>
                <Button
                  loading={committing}
                  disabled={selectedItems.length === 0}
                  onClick={() => void handleCommit()}
                >
                  {t(selectedItems.length === 1 ? "pdfImport.importOne" : "pdfImport.importCount", {
                    count: selectedItems.length,
                  })}
                </Button>
              </div>
            </Surface>
          ) : null}
        </div>
      )}
    </ProtectedShell>
  );
}
