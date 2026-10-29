"use client";

import { useQuery } from "@tanstack/react-query";
import { AlertTriangle, Check, FileUp } from "lucide-react";
import Link from "next/link";
import { useMemo, useState } from "react";
import { Breadcrumb } from "../../components/breadcrumb";
import { Button } from "../../components/button";
import { useI18n } from "../../components/i18n-provider";
import { useNotification } from "../../components/notification-provider";
import { ProtectedShell } from "../../components/protected-shell";
import { TransactionsSecondaryNav } from "../../components/transactions-secondary-nav";
import { EmptyState, ErrorState, LoadingState } from "../../components/ui/empty-state";
import { Surface } from "../../components/ui/surface";
import { extractErrorMessage } from "../../lib/api-error";
import { MoneyText } from "../../components/ui/money-text";
import { formatNumberAmount } from "../../lib/money-format";
import { useSafeQueryClient } from "../../lib/query-client";
import { importPdfBreadcrumb } from "../../lib/route-context";
import { type Account, listAccounts } from "../accounts";
import { type Category, listCategories } from "../categories";
import { commitImport, createImportPreview } from "./api";
import type { ImportItem, ImportPreview, ImportResult } from "./model";

type Step = "upload" | "review" | "issues" | "confirm";

const steps: Array<{ id: Step; label: string }> = [
  { id: "upload", label: "Upload" },
  { id: "review", label: "Review" },
  { id: "issues", label: "Resolve issues" },
  { id: "confirm", label: "Confirm" },
];

function rowIndex(item: ImportItem, fallback: number) {
  const parsed = Number(item.id.replace("row-", ""));
  return Number.isFinite(parsed) ? parsed : fallback;
}

function itemLabel(item: ImportItem) {
  return item.description || item.rawLine || "Untitled transaction";
}

const EMPTY_ACCOUNTS: Account[] = [];
const EMPTY_CATEGORIES: Category[] = [];

export function PdfImportFlow() {
  const { t } = useI18n();
  const notification = useNotification();
  const queryClient = useSafeQueryClient();
  const [step, setStep] = useState<Step>("upload");
  const [file, setFile] = useState<File | null>(null);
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

  const [prevRefsError, setPrevRefsError] = useState<unknown>(null);
  if (referencesError !== prevRefsError) {
    setPrevRefsError(referencesError);
    if (referencesError) {
      setError(extractErrorMessage(referencesError, t) || "Could not load import options.");
    }
  }

  const invalidatePreview = () => {
    setPreview(null);
    setSelectedIds(new Set());
    setResult(null);
    setStep("upload");
  };

  const handleCreatePreview = async () => {
    if (!file) return setError("Choose a PDF statement first.");
    if (!accountId) return setError("Choose a destination account.");
    setPreviewing(true);
    setError("");
    try {
      const currency = accounts.find((account) => account.id === accountId)?.currency;
      const nextPreview = await createImportPreview(file, profileHint, currency);
      setPreview(nextPreview);
      setSelectedIds(new Set(nextPreview.items.map((item) => item.id)));
      setStep("review");
      notification.success("Statement ready to review.");
    } catch (reason) {
      setError(extractErrorMessage(reason, t) || "Could not create the preview.");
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
      notification.success(`Imported ${nextResult.created} transactions.`);
    } catch (reason) {
      setError(extractErrorMessage(reason, t) || "Could not import the selected transactions.");
    } finally {
      setCommitting(false);
    }
  };

  if (loadingReferences) return <LoadingState label="Loading import options…" />;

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
      <TransactionsSecondaryNav />

      {result ? (
        <Surface padding="lg" className="text-center">
          <div className="mx-auto inline-flex h-12 w-12 items-center justify-center rounded-full bg-[var(--color-success-100)] text-[var(--color-success-800)]">
            <Check aria-hidden="true" />
          </div>
          <h2 className="headline-md mt-4 text-[var(--color-text-strong)]">Import complete</h2>
          <div className="body-md mt-3 flex flex-wrap justify-center gap-4 text-[var(--color-text-muted)]">
            <span>{result.created} created</span>
            <span>{result.skipped} skipped</span>
            <span>{result.warnings} warnings</span>
          </div>
          <div className="mt-6 flex flex-wrap justify-center gap-2">
            <Link
              href="/transactions"
              className="label-lg rounded-[14px] bg-[var(--color-primary-700)] px-4 py-2.5 text-white"
            >
              View transactions
            </Link>
            <Link
              href="/tools/import-pdf/history"
              className="label-lg rounded-[14px] border border-[var(--color-border-default)] px-4 py-2.5 text-[var(--color-text-strong)]"
            >
              Import history
            </Link>
          </div>
        </Surface>
      ) : (
        <div className="space-y-4">
          <ol aria-label="Import progress" className="grid grid-cols-2 gap-2 sm:grid-cols-4">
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
                  {item.label}
                </li>
              );
            })}
          </ol>

          {error ? <ErrorState variant="compact" title={error} /> : null}

          {step === "upload" ? (
            <Surface padding="lg">
              <h2 className="headline-md text-[var(--color-text-strong)]">Upload statement</h2>
              <p className="body-md mt-1 text-[var(--color-text-muted)]">
                Choose a PDF and the account that should receive its transactions.
              </p>
              <div className="mt-5 grid gap-4 md:grid-cols-2">
                <label className="md:col-span-2 rounded-[16px] border border-dashed border-[var(--color-border-strong)] bg-[var(--color-surface-muted)] p-5">
                  <span className="title-sm flex items-center gap-2 text-[var(--color-text-strong)]">
                    <FileUp className="h-4 w-4" /> Choose PDF statement
                  </span>
                  <input
                    aria-label="Choose PDF statement"
                    className="body-sm mt-3 block w-full text-[var(--color-text-base)]"
                    type="file"
                    accept="application/pdf"
                    onChange={(event) => {
                      setFile(event.target.files?.[0] || null);
                      invalidatePreview();
                    }}
                  />
                </label>
                <label className="body-sm text-[var(--color-text-muted)]">
                  Destination account
                  <select
                    value={accountId}
                    onChange={(event) => {
                      setAccountId(event.target.value);
                      invalidatePreview();
                    }}
                    className="mt-2 h-11 w-full rounded-[12px] border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-3 text-[var(--color-text-strong)]"
                  >
                    {accounts.map((account) => (
                      <option key={account.id} value={account.id}>
                        {account.name} ({account.currency})
                      </option>
                    ))}
                  </select>
                </label>
                <label className="body-sm text-[var(--color-text-muted)]">
                  Default category
                  <select
                    value={categoryId}
                    onChange={(event) => setCategoryId(event.target.value)}
                    className="mt-2 h-11 w-full rounded-[12px] border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-3 text-[var(--color-text-strong)]"
                  >
                    <option value="">None</option>
                    {categories.map((category) => (
                      <option key={category.id} value={category.id}>
                        {category.name}
                      </option>
                    ))}
                  </select>
                </label>
                <label className="body-sm text-[var(--color-text-muted)]">
                  Parser profile
                  <select
                    value={profileHint}
                    onChange={(event) => {
                      setProfileHint(event.target.value);
                      invalidatePreview();
                    }}
                    className="mt-2 h-11 w-full rounded-[12px] border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-3 text-[var(--color-text-strong)]"
                  >
                    <option value="AUTO">Automatic</option>
                    <option value="SUICA">Suica</option>
                  </select>
                </label>
                <label className="body-sm text-[var(--color-text-muted)]">
                  Duplicate handling
                  <select
                    value={dedupeStrategy}
                    onChange={(event) => setDedupeStrategy(event.target.value)}
                    className="mt-2 h-11 w-full rounded-[12px] border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-3 text-[var(--color-text-strong)]"
                  >
                    <option value="SKIP">Skip duplicates</option>
                    <option value="ABORT">Stop on duplicate</option>
                    <option value="ALLOW">Allow all</option>
                  </select>
                </label>
                <label className="body-sm md:col-span-2 text-[var(--color-text-muted)]">
                  Note template
                  <input
                    value={noteTemplate}
                    onChange={(event) => setNoteTemplate(event.target.value)}
                    className="mt-2 h-11 w-full rounded-[12px] border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-3 text-[var(--color-text-strong)]"
                  />
                </label>
              </div>
              <Button
                className="mt-5"
                onClick={() => void handleCreatePreview()}
                loading={previewing}
                disabled={!file || !accountId}
              >
                Create preview
              </Button>
            </Surface>
          ) : null}

          {step === "review" && preview ? (
            <Surface padding="none" className="overflow-hidden">
              <div className="flex items-center justify-between gap-3 border-b border-[var(--color-border-subtle)] p-5">
                <div>
                  <h2 className="headline-sm text-[var(--color-text-strong)]">Review transactions</h2>
                  <p className="body-sm mt-1 text-[var(--color-text-muted)]">
                    {selectedIds.size} of {preview.items.length} selected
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
                  {selectedIds.size === preview.items.length ? "Clear all" : "Select all"}
                </Button>
              </div>
              <div
                data-layout="import-mobile-cards"
                className="divide-y divide-[var(--color-border-subtle)] md:hidden"
              >
                {preview.items.map((item, index) => (
                  <ImportCard
                    key={item.id}
                    item={item}
                    index={index}
                    checked={selectedIds.has(item.id)}
                    onToggle={() => toggleRow(item.id)}
                  />
                ))}
              </div>
              <div data-layout="import-desktop-table" className="hidden md:block">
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
                    {preview.items.map((item) => (
                      <tr key={item.id}>
                        <td className="px-4 py-3">
                          <input
                            aria-label={`Select ${itemLabel(item)}`}
                            type="checkbox"
                            checked={selectedIds.has(item.id)}
                            onChange={() => toggleRow(item.id)}
                          />
                        </td>
                        <td className="px-4 py-3">{item.txnDate || "—"}</td>
                        <td className="px-4 py-3 font-medium text-[var(--color-text-strong)]">
                          {itemLabel(item)}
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
              <div className="flex justify-between gap-2 border-t border-[var(--color-border-subtle)] p-4">
                <Button variant="secondary" onClick={() => setStep("upload")}>
                  Back
                </Button>
                <Button onClick={() => setStep("issues")} disabled={selectedIds.size === 0}>
                  Continue to issues
                </Button>
              </div>
            </Surface>
          ) : null}

          {step === "issues" && preview ? (
            <Surface padding="lg">
              <h2 className="headline-md text-[var(--color-text-strong)]">Resolve issues</h2>
              <p className="body-md mt-1 text-[var(--color-text-muted)]">
                Review parser warnings. You can exclude affected rows before importing.
              </p>
              {preview.warnings.length === 0 ? (
                <EmptyState variant="compact" title="No issues found" />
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
                              {warning.code || "Parser warning"}
                            </p>
                            <p className="body-sm mt-1 text-[var(--color-text-base)]">
                              {warning.message || warning.rawLine || "Review this row before importing."}
                            </p>
                            {affected && selectedIds.has(affected.id) ? (
                              <Button
                                variant="secondary"
                                size="sm"
                                className="mt-3"
                                onClick={() => toggleRow(affected.id)}
                              >
                                Exclude {itemLabel(affected)}
                              </Button>
                            ) : affected ? (
                              <p className="label-md mt-3 text-[var(--color-text-muted)]">
                                Excluded: {itemLabel(affected)}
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
                  Back to review
                </Button>
                <Button onClick={() => setStep("confirm")} disabled={selectedIds.size === 0}>
                  Continue to confirm
                </Button>
              </div>
            </Surface>
          ) : null}

          {step === "confirm" && preview ? (
            <Surface padding="lg">
              <h2 className="headline-md text-[var(--color-text-strong)]">Confirm import</h2>
              <p className="title-sm mt-4 text-[var(--color-text-strong)]">
                {selectedItems.length} {selectedItems.length === 1 ? "transaction" : "transactions"} selected
              </p>
              <dl className="body-md mt-4 grid gap-3 rounded-[14px] bg-[var(--color-surface-muted)] p-4 sm:grid-cols-2">
                <div>
                  <dt className="text-[var(--color-text-muted)]">Account</dt>
                  <dd className="font-semibold text-[var(--color-text-strong)]">
                    {accounts.find((account) => account.id === accountId)?.name}
                  </dd>
                </div>
                <div>
                  <dt className="text-[var(--color-text-muted)]">Duplicate handling</dt>
                  <dd className="font-semibold text-[var(--color-text-strong)]">{dedupeStrategy}</dd>
                </div>
              </dl>
              <div className="mt-5 flex justify-between gap-2">
                <Button variant="secondary" onClick={() => setStep("issues")}>
                  Back to issues
                </Button>
                <Button
                  loading={committing}
                  disabled={selectedItems.length === 0}
                  onClick={() => void handleCommit()}
                >
                  Import {selectedItems.length} {selectedItems.length === 1 ? "transaction" : "transactions"}
                </Button>
              </div>
            </Surface>
          ) : null}
        </div>
      )}
    </ProtectedShell>
  );
}

function ImportCard({
  item,
  index,
  checked,
  onToggle,
}: {
  item: ImportItem;
  index: number;
  checked: boolean;
  onToggle: () => void;
}) {
  return (
    <label className="flex cursor-pointer items-start gap-3 p-4">
      <input
        aria-label={`Select ${itemLabel(item)}`}
        type="checkbox"
        checked={checked}
        onChange={onToggle}
        className="mt-1"
      />
      <span className="min-w-0 flex-1">
        <span className="title-sm block text-[var(--color-text-strong)]">{itemLabel(item)}</span>
        <span className="body-sm mt-1 flex flex-wrap justify-between gap-2 text-[var(--color-text-muted)]">
          <span>{item.txnDate || `Row ${index + 1}`}</span>
          <span className="font-semibold tabular-nums text-[var(--color-text-base)]">
            <MoneyText value={item.amountSigned || 0} currency={item.currency || "VND"} />
          </span>
        </span>
      </span>
    </label>
  );
}
