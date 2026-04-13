"use client";

import Link from "next/link";
import { useParams } from "next/navigation";
import { useCallback, useEffect, useMemo, useState } from "react";
import { Breadcrumb } from "../../../../components/breadcrumb";
import { useI18n } from "../../../../components/i18n-provider";
import { ProtectedShell } from "../../../../components/protected-shell";
import { useNotification } from "../../../../components/notification-provider";
import { receiptOcrBreadcrumb } from "../../../../lib/route-context";
import {
  Account,
  ApiListResponse,
  Category,
  ConfirmDraftResponse,
  ReceiptDetailResponse,
  ReceiptDraftResponse,
  generateIdempotencyKey,
  getOrCreateIdempotencyKey,
  requestJson,
  toApiUrl,
} from "../api";
import { canRetryReceipt, formatProcessingStage, formatReceiptStatus, statusBadgeClass } from "../status";
import { isUiDemoMode } from "../../../../lib/ui-demo-mode";
import { demoReceiptSessions } from "../../../../lib/ui-demo-data";
import { PageHeader } from "../../../../components/ui/page-header";
import { Surface } from "../../../../components/ui/surface";
import { Button } from "../../../../components/button";
import { EmptyState } from "../../../../components/ui/empty-state";

function parseNumberOrUndefined(value: string, invalidMessage: string): number | undefined {
  const raw = value.trim();
  if (!raw) return undefined;
  const parsed = Number(raw);
  if (!Number.isFinite(parsed)) {
    throw new Error(invalidMessage);
  }
  return parsed;
}

export default function ReceiptOcrDetailPage() {
  const params = useParams<{ receiptId: string }>();
  const { lang, t } = useI18n();
  const notification = useNotification();
  const receiptId = typeof params.receiptId === "string" ? params.receiptId : "";

  if (isUiDemoMode()) {
    const session = demoReceiptSessions.find((s) => s.receiptId === receiptId) ?? demoReceiptSessions[0];
    return (
      <ProtectedShell title={t("receiptOcr.detail.title")} showRouteBreadcrumb={false} hideContentHeader>
        <PageHeader
          eyebrow={t("navGroups.tools")}
          title={t("receiptOcr.detail.title")}
          description="Demo mode: review UI flow without backend."
          actions={
            <Link href="/tools/receipt-ocr" className="inline-flex">
              <Button variant="secondary">{t("receiptOcr.detail.backToInbox")}</Button>
            </Link>
          }
        />
        <Breadcrumb
          items={receiptOcrBreadcrumb(
            "detail",
            {
              tools: t("navGroups.tools"),
              receiptOcr: t("nav.receiptOcr"),
              inbox: t("receiptOcr.breadcrumb.inbox"),
              detail: t("receiptOcr.breadcrumb.detail"),
              receiptPrefix: t("receiptOcr.breadcrumb.receiptPrefix"),
            },
            receiptId,
          )}
        />

        <div className="space-y-4">
          <Surface padding="md">
            <div className="flex flex-wrap items-start justify-between gap-4">
              <div>
                <p className="eyebrow-label">{t("receiptOcr.detail.session.eyebrow")}</p>
                <h1 className="headline-sm mt-2 text-[var(--color-text-strong)]">
                  {session.merchant ?? t("receiptOcr.inbox.merchantPending")}
                </h1>
                <p className="body-sm mt-2 font-mono text-[var(--color-text-muted)]">{session.receiptId}</p>
              </div>
              <span className="app-soft-chip">{session.status}</span>
            </div>
            <div className="mt-4 grid gap-3 md:grid-cols-3">
              <div className="rounded-[14px] border border-[var(--color-border-subtle)] bg-[var(--color-surface-muted)] px-4 py-3">
                <p className="eyebrow-label">{t("receiptOcr.detail.meta.processingStage")}</p>
                <p className="title-sm mt-2 text-[var(--color-text-strong)]">{session.status}</p>
              </div>
              <div className="rounded-[14px] border border-[var(--color-border-subtle)] bg-[var(--color-surface-muted)] px-4 py-3">
                <p className="eyebrow-label">{t("receiptOcr.detail.meta.uploadedAt")}</p>
                <p className="title-sm mt-2 text-[var(--color-text-strong)]">
                  {session.uploadedAt ? new Date(session.uploadedAt).toLocaleString(lang) : "—"}
                </p>
              </div>
              <div className="rounded-[14px] border border-[var(--color-border-subtle)] bg-[var(--color-surface-muted)] px-4 py-3">
                <p className="eyebrow-label">{t("receiptOcr.detail.meta.transaction")}</p>
                <p className="title-sm mt-2 text-[var(--color-text-strong)]">{session.status === "CONFIRMED" ? "txn_demo_001" : "—"}</p>
              </div>
            </div>
          </Surface>

          <Surface padding="md">
            <h2 className="headline-sm text-[var(--color-text-strong)]">{t("receiptOcr.detail.preview.title")}</h2>
            <p className="body-md mt-2 text-[var(--color-text-muted)]">{t("receiptOcr.detail.preview.description")}</p>
            <div className="mt-4">
              <EmptyState title={t("receiptOcr.detail.preview.unavailable")} description="Demo mode does not fetch preview URLs." />
            </div>
          </Surface>

          <Surface padding="md">
            <h2 className="headline-sm text-[var(--color-text-strong)]">{t("receiptOcr.detail.draft.title")}</h2>
            <p className="body-md mt-2 text-[var(--color-text-muted)]">{t("receiptOcr.detail.draft.description")}</p>
            <div className="mt-4 grid gap-3 md:grid-cols-2">
              <label className="block">
                <span className="field-label">{t("receiptOcr.detail.fields.merchant")}</span>
                <input
                  value={session.merchant ?? ""}
                  disabled
                  className="body-md mt-2 w-full rounded-[14px] border border-[var(--color-border-default)] bg-[var(--color-surface-muted)] px-3.5 py-3 opacity-80"
                />
              </label>
              <label className="block">
                <span className="field-label">{t("receiptOcr.detail.fields.total")}</span>
                <input
                  value={session.total ? `${session.total} ${session.currency ?? ""}`.trim() : ""}
                  disabled
                  className="body-md mt-2 w-full rounded-[14px] border border-[var(--color-border-default)] bg-[var(--color-surface-muted)] px-3.5 py-3 opacity-80"
                />
              </label>
            </div>
            <div className="mt-4 flex flex-wrap items-center gap-2">
              <Button variant="secondary" disabled>
                {t("receiptOcr.detail.draft.save")}
              </Button>
              <Button variant="primary" disabled>
                {t("receiptOcr.detail.confirm.submit")}
              </Button>
            </div>
          </Surface>
        </div>
      </ProtectedShell>
    );
  }

  const [receipt, setReceipt] = useState<ReceiptDetailResponse | null>(null);
  const [draft, setDraft] = useState<ReceiptDraftResponse | null>(null);
  const [accounts, setAccounts] = useState<Account[]>([]);
  const [categories, setCategories] = useState<Category[]>([]);
  const [merchantName, setMerchantName] = useState("");
  const [purchasedAt, setPurchasedAt] = useState("");
  const [currency, setCurrency] = useState("JPY");
  const [subtotal, setSubtotal] = useState("");
  const [tax, setTax] = useState("");
  const [total, setTotal] = useState("");
  const [draftCategoryId, setDraftCategoryId] = useState("");
  const [confirmAccountId, setConfirmAccountId] = useState("");
  const [confirmCategoryId, setConfirmCategoryId] = useState("");
  const [confirmNoteTemplate, setConfirmNoteTemplate] = useState("{merchant} / receipt OCR");
  const [confirmTxnDateOverride, setConfirmTxnDateOverride] = useState("");
  const [confirmIdempotencyKey, setConfirmIdempotencyKey] = useState("");
  const [confirmResult, setConfirmResult] = useState<ConfirmDraftResponse | null>(null);
  const [loading, setLoading] = useState(true);
  const [saving, setSaving] = useState(false);
  const [confirming, setConfirming] = useState(false);
  const [retrying, setRetrying] = useState(false);
  const [error, setError] = useState("");
  const localizedDefaultNoteTemplate = t("receiptOcr.detail.confirm.defaultNoteTemplate");

  const loadReferences = useCallback(async () => {
    const [accountsRes, categoriesRes] = await Promise.all([
      requestJson<ApiListResponse<Account> | Account[]>("/accounts"),
      requestJson<ApiListResponse<Category> | Category[]>("/categories"),
    ]);
    const accountItems = Array.isArray(accountsRes) ? accountsRes : accountsRes.items || [];
    const categoryItems = Array.isArray(categoriesRes) ? categoriesRes : categoriesRes.items || [];
    setAccounts(accountItems);
    setCategories(categoryItems);
    if (!confirmAccountId && accountItems.length > 0) {
      setConfirmAccountId(accountItems[0].id);
    }
  }, [confirmAccountId]);

  const loadDraft = useCallback(async () => {
    if (!receiptId) return;
    const loaded = await requestJson<ReceiptDraftResponse>(`/receipts/${receiptId}/draft`);
    setDraft(loaded);
    setMerchantName(loaded.merchantName || "");
    setPurchasedAt(loaded.purchasedAt || "");
    setCurrency((loaded.currency || "JPY").toUpperCase());
    setSubtotal(loaded.subtotal != null ? String(loaded.subtotal) : "");
    setTax(loaded.tax != null ? String(loaded.tax) : "");
    setTotal(loaded.total != null ? String(loaded.total) : "");
    setDraftCategoryId(loaded.categoryId || "");
    setConfirmCategoryId((current) => current || loaded.categoryId || "");
  }, [receiptId]);

  const loadReceipt = useCallback(async () => {
    if (!receiptId) return;
    const nextReceipt = await requestJson<ReceiptDetailResponse>(`/receipts/${receiptId}`);
    setReceipt(nextReceipt);
    if (nextReceipt.receiptStatus === "READY_FOR_REVIEW" || nextReceipt.receiptStatus === "CONFIRMED") {
      await loadDraft();
    }
  }, [loadDraft, receiptId]);

  useEffect(() => {
    if (!receiptId) return;
    let active = true;
    setLoading(true);
    setError("");
    Promise.all([loadReferences(), loadReceipt()])
      .catch((err) => {
        if (!active) return;
        setError((err as Error).message || t("receiptOcr.detail.errors.loadReceipt"));
      })
      .finally(() => {
        if (active) setLoading(false);
      });
    return () => {
      active = false;
    };
  }, [loadReceipt, loadReferences, receiptId, t]);

  useEffect(() => {
    setConfirmNoteTemplate((current) => {
      if (
        !current ||
        current === "{merchant} / receipt OCR" ||
        current === "{merchant} / レシートOCR" ||
        current === "{merchant} / OCR hoa don" ||
        current === "{merchant} / OCR hóa đơn"
      ) {
        return localizedDefaultNoteTemplate;
      }
      return current;
    });
  }, [localizedDefaultNoteTemplate]);

  useEffect(() => {
    setConfirmIdempotencyKey("");
  }, [draft?.draftId, draft?.version, confirmAccountId, confirmCategoryId, confirmNoteTemplate, confirmTxnDateOverride]);

  useEffect(() => {
    if (!receiptId) return;
    const isPolling = receipt?.receiptStatus === "PROCESSING";
    if (!isPolling) return;
    const timer = window.setInterval(() => {
      void loadReceipt().catch((err) => setError((err as Error).message || t("receiptOcr.detail.errors.refreshReceipt")));
    }, 2500);
    return () => window.clearInterval(timer);
  }, [loadReceipt, receipt?.receiptStatus, receiptId, t]);

  const handleSaveDraft = async () => {
    if (!draft) return;
    setSaving(true);
    setError("");
    try {
      const payload: {
        expectedVersion: number;
        merchantName?: string;
        purchasedAt?: string;
        currency?: string;
        subtotal?: number;
        tax?: number;
        total?: number;
        categoryId?: string;
        items?: Array<{ name: string; qty?: number; unitPrice?: number; amount: number }>;
      } = { expectedVersion: draft.version };
      if (merchantName.trim()) payload.merchantName = merchantName.trim();
      if (purchasedAt.trim()) payload.purchasedAt = purchasedAt.trim();
      if (currency.trim()) payload.currency = currency.trim().toUpperCase();
      const subtotalValue = parseNumberOrUndefined(subtotal, t("receiptOcr.detail.errors.invalidNumber"));
      const taxValue = parseNumberOrUndefined(tax, t("receiptOcr.detail.errors.invalidNumber"));
      const totalValue = parseNumberOrUndefined(total, t("receiptOcr.detail.errors.invalidNumber"));
      if (subtotalValue !== undefined) payload.subtotal = subtotalValue;
      if (taxValue !== undefined) payload.tax = taxValue;
      if (totalValue !== undefined) payload.total = totalValue;
      if (draftCategoryId) payload.categoryId = draftCategoryId;
      if (draft.items.length > 0) {
        payload.items = draft.items.map((item) => ({
          name: item.name,
          qty: item.qty ?? undefined,
          unitPrice: item.unitPrice ?? undefined,
          amount: item.amount,
        }));
      }

      const updated = await requestJson<ReceiptDraftResponse>(`/drafts/${draft.draftId}`, {
        method: "PATCH",
        body: JSON.stringify(payload),
      });
      setDraft(updated);
      notification.success(t("receiptOcr.detail.draft.updated"));
      await loadReceipt();
    } catch (err) {
      setError((err as Error).message || t("receiptOcr.detail.errors.updateDraft"));
    } finally {
      setSaving(false);
    }
  };

  const handleConfirm = async () => {
    if (!draft) return;
    if (!confirmAccountId) {
      setError(t("receiptOcr.detail.errors.selectAccount"));
      return;
    }
    setConfirming(true);
    setError("");
    try {
      const idempotencyKey = getOrCreateIdempotencyKey(confirmIdempotencyKey, generateIdempotencyKey);
      setConfirmIdempotencyKey(idempotencyKey);
      const payload: {
        expectedDraftVersion: number;
        accountId: string;
        categoryId?: string;
        noteTemplate?: string;
        txnDateOverride?: string;
      } = {
        expectedDraftVersion: draft.version,
        accountId: confirmAccountId,
      };
      if (confirmCategoryId) payload.categoryId = confirmCategoryId;
      if (confirmNoteTemplate.trim()) payload.noteTemplate = confirmNoteTemplate.trim();
      if (confirmTxnDateOverride.trim()) payload.txnDateOverride = confirmTxnDateOverride.trim();

      const res = await requestJson<ConfirmDraftResponse>(`/drafts/${draft.draftId}/confirm`, {
        method: "POST",
        headers: { "Idempotency-Key": idempotencyKey },
        body: JSON.stringify(payload),
      });
      setConfirmResult(res);
      setConfirmIdempotencyKey("");
      notification.success(`${t("receiptOcr.detail.confirm.confirmed")} ${res.transactionId}`);
      await loadReceipt();
      await loadDraft();
    } catch (err) {
      setError((err as Error).message || t("receiptOcr.detail.errors.confirmDraft"));
    } finally {
      setConfirming(false);
    }
  };

  const handleRetry = async () => {
    if (!receiptId) return;
    setRetrying(true);
    setError("");
    try {
      await requestJson(`/receipts/${receiptId}/retry`, { method: "POST" });
      notification.info(t("receiptOcr.detail.retry.queued"));
      await loadReceipt();
    } catch (err) {
      setError((err as Error).message || t("receiptOcr.detail.errors.retryReceipt"));
    } finally {
      setRetrying(false);
    }
  };

  const previewUrl = useMemo(() => (receipt?.preview?.url ? toApiUrl(receipt.preview.url) : ""), [receipt?.preview?.url]);
  const isImagePreview = receipt?.preview?.contentType?.startsWith("image/");
  const isPdfPreview = receipt?.preview?.contentType === "application/pdf";

  return (
    <ProtectedShell
      title={t("receiptOcr.detail.title")}
      showRouteBreadcrumb={false}
      actions={
        <div className="flex flex-wrap items-center gap-2">
          <Link
            href="/tools/receipt-ocr"
            className="inline-flex items-center justify-center rounded-xl border border-slate-200 px-4 py-2 text-sm font-semibold text-slate-700 shadow-sm transition hover:bg-slate-50"
          >
            {t("receiptOcr.detail.backToInbox")}
          </Link>
          <button
            type="button"
            onClick={() => void loadReceipt()}
            className="rounded-xl border border-slate-200 px-4 py-2 text-sm font-semibold text-slate-700 shadow-sm transition hover:bg-slate-50"
          >
            {t("common.refresh")}
          </button>
        </div>
      }
    >
      <Breadcrumb
        items={receiptOcrBreadcrumb(
          "detail",
          {
            tools: t("navGroups.tools"),
            receiptOcr: t("nav.receiptOcr"),
            inbox: t("receiptOcr.breadcrumb.inbox"),
            detail: t("receiptOcr.breadcrumb.detail"),
            receiptPrefix: t("receiptOcr.breadcrumb.receiptPrefix"),
          },
          receiptId,
        )}
      />

      {error && <div className="mb-4 rounded-lg border border-rose-200 bg-rose-50 px-4 py-3 text-sm text-rose-700">{error}</div>}

      {loading && <div className="rounded-xl border border-slate-200 bg-white p-6 text-sm text-slate-500 shadow-sm">{t("receiptOcr.detail.loading")}</div>}

      {!loading && receipt && (
        <div className="space-y-4">
          <section className="rounded-xl border border-slate-200 bg-white p-6 shadow-sm">
            <div className="flex flex-wrap items-start justify-between gap-4">
              <div>
                <p className="text-xs uppercase tracking-[0.28em] text-slate-400">{t("receiptOcr.detail.session.eyebrow")}</p>
                <h1 className="mt-2 text-2xl font-semibold text-slate-900">{receipt.file.fileName}</h1>
                <p className="mt-2 font-mono text-xs text-slate-500">{receipt.receiptId}</p>
              </div>
              <div className={`rounded-full px-3 py-1 text-sm font-semibold ${statusBadgeClass(receipt.receiptStatus, receipt.retryable)}`}>
                {formatReceiptStatus(receipt.receiptStatus, t)}
              </div>
            </div>

            <dl className="mt-6 grid gap-3 text-sm text-slate-700 md:grid-cols-2 xl:grid-cols-4">
              <div>
                <dt className="text-slate-500">{t("receiptOcr.detail.meta.processingStage")}</dt>
                <dd className="font-semibold">{formatProcessingStage(receipt.processingStage, t)}</dd>
              </div>
              <div>
                <dt className="text-slate-500">{t("receiptOcr.detail.meta.uploadedAt")}</dt>
                <dd className="font-semibold">{receipt.uploadedAt ? new Date(receipt.uploadedAt).toLocaleString(lang) : "—"}</dd>
              </div>
              <div>
                <dt className="text-slate-500">{t("receiptOcr.detail.meta.latestJob")}</dt>
                <dd className="font-semibold">{receipt.latestJob ? `${receipt.latestJob.jobStatus} / #${receipt.latestJob.attemptNo}` : "—"}</dd>
              </div>
              <div>
                <dt className="text-slate-500">{t("receiptOcr.detail.meta.transaction")}</dt>
                <dd className="font-semibold">{receipt.confirmedTransactionId || "—"}</dd>
              </div>
            </dl>

            {receipt.error && (
              <div className="mt-6 rounded-xl border border-rose-200 bg-rose-50 px-4 py-3 text-sm text-rose-700">
                {[receipt.error.code, receipt.error.message].filter(Boolean).join(" — ")}
              </div>
            )}

            {canRetryReceipt(receipt.receiptStatus, receipt.retryable) && (
              <div className="mt-6">
                <button
                  type="button"
                  onClick={() => void handleRetry()}
                  disabled={retrying}
                  className="rounded-xl bg-amber-500 px-4 py-2 text-sm font-semibold text-white shadow-sm transition hover:bg-amber-600 disabled:cursor-not-allowed disabled:opacity-60"
                >
                  {retrying ? t("receiptOcr.detail.retry.retrying") : t("receiptOcr.detail.retry.submit")}
                </button>
              </div>
            )}
          </section>

          <section className="rounded-xl border border-slate-200 bg-white p-6 shadow-sm">
            <h2 className="text-lg font-semibold text-slate-900">{t("receiptOcr.detail.preview.title")}</h2>
            <p className="mt-1 text-sm text-slate-500">{t("receiptOcr.detail.preview.description")}</p>
            <div className="mt-4 rounded-2xl border border-dashed border-slate-200 bg-slate-50 p-4">
              {!previewUrl && <div className="text-sm text-slate-500">{t("receiptOcr.detail.preview.unavailable")}</div>}
              {previewUrl && isImagePreview && (
                <img src={previewUrl} alt={receipt.file.fileName} className="max-h-[32rem] w-full rounded-xl border border-slate-200 bg-white object-contain" />
              )}
              {previewUrl && isPdfPreview && <iframe src={previewUrl} title={receipt.file.fileName} className="h-[42rem] w-full rounded-xl border border-slate-200 bg-white" />}
              {previewUrl && !isImagePreview && !isPdfPreview && (
                <a href={previewUrl} target="_blank" rel="noreferrer" className="inline-flex rounded-xl border border-slate-300 bg-white px-4 py-2 text-sm font-semibold text-slate-700 hover:bg-slate-100">
                  {t("receiptOcr.detail.preview.open")}
                </a>
              )}
            </div>
          </section>

          <section className="rounded-xl border border-slate-200 bg-white p-6 shadow-sm">
            <div className="flex items-center justify-between gap-3">
              <div>
                <h2 className="text-lg font-semibold text-slate-900">{t("receiptOcr.detail.draft.title")}</h2>
                <p className="mt-1 text-sm text-slate-500">{t("receiptOcr.detail.draft.description")}</p>
              </div>
              {draft && (
                <button
                  type="button"
                  onClick={() => void loadDraft()}
                  className="rounded-lg border border-slate-200 px-3 py-1.5 text-sm font-semibold text-slate-700 hover:bg-slate-50"
                >
                  {t("receiptOcr.detail.draft.reload")}
                </button>
              )}
            </div>

            {!draft && <p className="mt-4 text-sm text-slate-500">{t("receiptOcr.detail.draft.notReady")}</p>}

            {draft && (
              <div className="mt-4 space-y-4">
                <div className="grid gap-3 md:grid-cols-2">
                  <label className="space-y-1 text-sm text-slate-700">
                    <span className="font-semibold">{t("receiptOcr.detail.fields.merchant")}</span>
                    <input value={merchantName} onChange={(event) => setMerchantName(event.target.value)} className="w-full rounded-lg border border-slate-300 px-3 py-2" />
                  </label>
                  <label className="space-y-1 text-sm text-slate-700">
                    <span className="font-semibold">{t("receiptOcr.detail.fields.date")}</span>
                    <input type="date" value={purchasedAt} onChange={(event) => setPurchasedAt(event.target.value)} className="w-full rounded-lg border border-slate-300 px-3 py-2" />
                  </label>
                  <label className="space-y-1 text-sm text-slate-700">
                    <span className="font-semibold">{t("receiptOcr.detail.fields.currency")}</span>
                    <input value={currency} onChange={(event) => setCurrency(event.target.value.toUpperCase())} className="w-full rounded-lg border border-slate-300 px-3 py-2" />
                  </label>
                  <label className="space-y-1 text-sm text-slate-700">
                    <span className="font-semibold">{t("receiptOcr.detail.fields.category")}</span>
                    <select value={draftCategoryId} onChange={(event) => setDraftCategoryId(event.target.value)} className="w-full rounded-lg border border-slate-300 px-3 py-2">
                      <option value="">{t("receiptOcr.detail.fields.unassigned")}</option>
                      {categories.map((category) => (
                        <option key={category.id} value={category.id}>
                          {category.name} ({category.type})
                        </option>
                      ))}
                    </select>
                  </label>
                  <label className="space-y-1 text-sm text-slate-700">
                    <span className="font-semibold">{t("receiptOcr.detail.fields.subtotal")}</span>
                    <input value={subtotal} onChange={(event) => setSubtotal(event.target.value)} className="w-full rounded-lg border border-slate-300 px-3 py-2" />
                  </label>
                  <label className="space-y-1 text-sm text-slate-700">
                    <span className="font-semibold">{t("receiptOcr.detail.fields.tax")}</span>
                    <input value={tax} onChange={(event) => setTax(event.target.value)} className="w-full rounded-lg border border-slate-300 px-3 py-2" />
                  </label>
                  <label className="space-y-1 text-sm text-slate-700 md:col-span-2">
                    <span className="font-semibold">{t("receiptOcr.detail.fields.total")}</span>
                    <input value={total} onChange={(event) => setTotal(event.target.value)} className="w-full rounded-lg border border-slate-300 px-3 py-2" />
                  </label>
                </div>

                {draft.warnings.length > 0 && (
                  <div className="rounded-xl border border-amber-200 bg-amber-50 p-4">
                    <p className="text-sm font-semibold text-amber-800">{t("receiptOcr.detail.draft.warnings")}</p>
                    <ul className="mt-2 space-y-1 text-sm text-amber-700">
                      {draft.warnings.map((warning) => (
                        <li key={`${warning.code}-${warning.message}`}>{warning.code}: {warning.message}</li>
                      ))}
                    </ul>
                  </div>
                )}

                <div className="flex flex-wrap items-center gap-3">
                  <button
                    type="button"
                    onClick={() => void handleSaveDraft()}
                    disabled={saving || !draft.editable}
                    className="rounded-xl bg-slate-900 px-4 py-2 text-sm font-semibold text-white shadow-sm transition hover:bg-slate-800 disabled:cursor-not-allowed disabled:opacity-60"
                  >
                    {saving ? t("receiptOcr.detail.draft.saving") : t("receiptOcr.detail.draft.save")}
                  </button>
                  <span className="text-xs text-slate-500">{t("receiptOcr.detail.draft.version")} {draft.version}</span>
                </div>
              </div>
            )}
          </section>

          {draft && receipt.receiptStatus === "READY_FOR_REVIEW" && (
            <section className="rounded-xl border border-slate-200 bg-white p-6 shadow-sm">
              <h2 className="text-lg font-semibold text-slate-900">{t("receiptOcr.detail.confirm.title")}</h2>
              <p className="mt-1 text-sm text-slate-500">{t("receiptOcr.detail.confirm.description")}</p>
              <div className="mt-4 grid gap-3 md:grid-cols-2">
                <label className="space-y-1 text-sm text-slate-700">
                  <span className="font-semibold">{t("receiptOcr.detail.confirm.account")}</span>
                  <select value={confirmAccountId} onChange={(event) => setConfirmAccountId(event.target.value)} className="w-full rounded-lg border border-slate-300 px-3 py-2">
                    <option value="">{t("receiptOcr.detail.confirm.selectAccount")}</option>
                    {accounts.map((account) => (
                      <option key={account.id} value={account.id}>
                        {account.name} ({account.currency})
                      </option>
                    ))}
                  </select>
                </label>
                <label className="space-y-1 text-sm text-slate-700">
                  <span className="font-semibold">{t("receiptOcr.detail.confirm.categoryOverride")}</span>
                  <select value={confirmCategoryId} onChange={(event) => setConfirmCategoryId(event.target.value)} className="w-full rounded-lg border border-slate-300 px-3 py-2">
                    <option value="">{t("receiptOcr.detail.confirm.useDraftCategory")}</option>
                    {categories.map((category) => (
                      <option key={category.id} value={category.id}>
                        {category.name} ({category.type})
                      </option>
                    ))}
                  </select>
                </label>
                <label className="space-y-1 text-sm text-slate-700 md:col-span-2">
                  <span className="font-semibold">{t("receiptOcr.detail.confirm.noteTemplate")}</span>
                  <input value={confirmNoteTemplate} onChange={(event) => setConfirmNoteTemplate(event.target.value)} className="w-full rounded-lg border border-slate-300 px-3 py-2" />
                </label>
                <label className="space-y-1 text-sm text-slate-700 md:col-span-2">
                  <span className="font-semibold">{t("receiptOcr.detail.confirm.transactionDateOverride")}</span>
                  <input type="date" value={confirmTxnDateOverride} onChange={(event) => setConfirmTxnDateOverride(event.target.value)} className="w-full rounded-lg border border-slate-300 px-3 py-2" />
                </label>
              </div>
              <div className="mt-4 flex flex-wrap items-center gap-3">
                <button
                  type="button"
                  onClick={() => void handleConfirm()}
                  disabled={confirming || !confirmAccountId}
                  className="rounded-xl bg-emerald-600 px-4 py-2 text-sm font-semibold text-white shadow-sm transition hover:bg-emerald-700 disabled:cursor-not-allowed disabled:opacity-60"
                >
                  {confirming ? t("receiptOcr.detail.confirm.confirming") : t("receiptOcr.detail.confirm.submit")}
                </button>
                {confirmResult && <span className="text-sm text-emerald-700">{t("receiptOcr.detail.confirm.confirmedTransaction")} {confirmResult.transactionId}</span>}
              </div>
            </section>
          )}

          {receipt.confirmedTransactionId && (
            <section className="rounded-xl border border-emerald-200 bg-emerald-50 p-6 shadow-sm">
              <p className="text-sm font-semibold text-emerald-800">{t("receiptOcr.detail.confirm.receiptConfirmed")}</p>
              <p className="mt-2 text-sm text-emerald-700">{t("receiptOcr.detail.confirm.transactionId")} {receipt.confirmedTransactionId}</p>
              <div className="mt-4">
                <Link href="/transactions" className="inline-flex rounded-xl bg-white px-4 py-2 text-sm font-semibold text-emerald-700 shadow-sm hover:bg-emerald-100">
                  {t("receiptOcr.detail.confirm.openTransactions")}
                </Link>
              </div>
            </section>
          )}
        </div>
      )}
    </ProtectedShell>
  );
}
