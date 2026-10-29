"use client";

import Link from "next/link";
import { useParams, useRouter } from "next/navigation";
import { useCallback, useMemo, useRef, useState, useSyncExternalStore } from "react";
import { Breadcrumb } from "../../components/breadcrumb";
import { useI18n } from "../../components/i18n-provider";
import { useNotification } from "../../components/notification-provider";
import { ProtectedShell } from "../../components/protected-shell";
import { extractErrorMessage } from "../../lib/api-error";
import { receiptOcrBreadcrumb } from "../../lib/route-context";
import { type Account, listAccounts } from "../accounts";
import { type Category, listCategories } from "../categories";
import {
  confirmReceipt,
  fetchReceipts,
  generateIdempotencyKey,
  getReceipt,
  getReceiptDraft,
  patchReceiptDraft,
  retryReceipt,
  toReceiptBffUrl,
} from "./api";
import type {
  ReceiptDetailResponse,
  ReceiptDraft,
  ReceiptDraftResponse,
  ReceiptSnapshot,
} from "./model";
import { canRetryReceipt, formatProcessingStage, formatReceiptStatus, statusBadgeClass } from "./status";
import { ReceiptImageViewer } from "./components/ReceiptImageViewer";
import { ReceiptReviewForm, type ReceiptReviewFormHandle } from "./components/ReceiptReviewForm";
import { useReceiptEventStream } from "./hooks/useReceiptEventStream";
import { useReceiptRealtime } from "../../providers/ReceiptRealtimeProvider";

export function ReceiptDetailScreen() {
  const router = useRouter();
  const params = useParams<{ receiptId: string }>();
  const { lang, t } = useI18n();
  const notification = useNotification();
  const receiptId = typeof params?.receiptId === "string" ? params.receiptId : "";

  const [receipt, setReceipt] = useState<ReceiptDetailResponse | null>(null);
  const [draft, setDraft] = useState<ReceiptDraftResponse | null>(null);
  const [accounts, setAccounts] = useState<Account[]>([]);
  const [categories, setCategories] = useState<Category[]>([]);
  const [activeField, setActiveField] = useState<string | null>(null);
  const [loading, setLoading] = useState(true);
  const [retrying, setRetrying] = useState(false);
  const [error, setError] = useState("");

  const formRef = useRef<ReceiptReviewFormHandle>(null);

  const handleSafeNavigation = useCallback(
    async (href: string) => {
      if (formRef.current) {
        const canLeave = await formRef.current.safeLeave();
        if (!canLeave) return;
      }
      router.push(href);
    },
    [router],
  );

  const handleBackToInbox = async () => {
    handleSafeNavigation("/tools/receipt-ocr");
  };

  // Intercept browser back/forward (popstate) and any link clicks while form is dirty
  const subscribeNavigationGuard = useCallback(
    (onStoreChange: () => void) => {
      void onStoreChange;
      const handlePopState = async () => {
        if (formRef.current?.isDirty()) {
          window.history.pushState(null, "", window.location.href);
          const canLeave = await formRef.current.safeLeave();
          if (canLeave) {
            router.push("/tools/receipt-ocr");
          }
        }
      };

      const handleDocumentClick = async (e: MouseEvent) => {
        if (!formRef.current?.isDirty()) return;

        const target = e.target as HTMLElement | null;
        const anchor = target?.closest("a");
        if (!anchor) return;

        const href = anchor.getAttribute("href");
        if (!href || href.startsWith("#") || anchor.target === "_blank" || anchor.hasAttribute("download")) {
          return;
        }

        e.preventDefault();
        e.stopPropagation();

        const canLeave = await formRef.current.safeLeave();
        if (canLeave) {
          router.push(href);
        }
      };

      window.addEventListener("popstate", handlePopState);
      document.addEventListener("click", handleDocumentClick, true);

      return () => {
        window.removeEventListener("popstate", handlePopState);
        document.removeEventListener("click", handleDocumentClick, true);
      };
    },
    [router],
  );
  useSyncExternalStore(subscribeNavigationGuard, () => null, () => null);

  const loadReferences = useCallback(async () => {
    const [accountItems, categoryItems] = await Promise.all([listAccounts(), listCategories()]);
    setAccounts(accountItems);
    setCategories(categoryItems);
  }, []);

  const loadDraft = useCallback(async () => {
    if (!receiptId) return;
    const loaded = await getReceiptDraft(receiptId);
    setDraft(loaded);
  }, [receiptId]);

  const loadReceipt = useCallback(async () => {
    if (!receiptId) return;
    const nextReceipt = await getReceipt(receiptId);
    setReceipt(nextReceipt);
    if (
      nextReceipt.receiptStatus === "READY_FOR_REVIEW" ||
      nextReceipt.receiptStatus === "REVIEW_READY" ||
      nextReceipt.receiptStatus === "CONFIRMED" ||
      nextReceipt.receiptStatus === "POSTED"
    ) {
      await loadDraft();
    }
  }, [loadDraft, receiptId]);

  const subscribeLoadDetail = useCallback(
    (onStoreChange: () => void) => {
      void onStoreChange;
      if (!receiptId) return () => {};
      let active = true;
      setLoading(true);
      setError("");
      Promise.all([loadReferences(), loadReceipt()])
        .catch((err) => {
          if (!active) return;
          setError(extractErrorMessage(err, t) || t("receiptOcr.detail.errors.loadReceipt"));
        })
        .finally(() => {
          if (active) setLoading(false);
        });
      return () => {
        active = false;
      };
    },
    [loadReceipt, loadReferences, receiptId, t],
  );
  useSyncExternalStore(subscribeLoadDetail, () => null, () => null);

  const realtime = useReceiptRealtime();
  const fallbackStream = useReceiptEventStream({ enabled: !realtime });
  const streamSource = realtime || fallbackStream;

  const subscribeStreamDetailEvents = useCallback(
    (onStoreChange: () => void) => {
      void onStoreChange;
      if (!receiptId) return () => {};
      const unsubscribe = streamSource.subscribe((event) => {
        if (event.type === "stream.reset" || event.receiptId === receiptId) {
          if (
            event.type === "receipt.review-ready" ||
            event.type === "receipt.posted" ||
            event.type === "receipt.failed" ||
            event.type === "receipt.cancelled" ||
            event.type === "draft.updated" ||
            event.type === "stream.reset"
          ) {
            void loadReceipt();
          }
        }
      });
      return unsubscribe;
    },
    [streamSource, receiptId, loadReceipt],
  );
  useSyncExternalStore(subscribeStreamDetailEvents, () => null, () => null);

  const reviewDraft: ReceiptDraft | null = useMemo(() => {
    if (!draft) return null;
    return {
      id: draft.draftId,
      receiptId: draft.receiptId,
      version: draft.version,
      merchantName: draft.merchantName || null,
      transactionDate: draft.purchasedAt || null,
      currency: draft.currency || null,
      totalAmount:
        draft.totalAmount != null
          ? String(draft.totalAmount)
          : draft.total != null
            ? String(draft.total)
            : null,
      accountId: draft.accountId || null,
      categoryId: draft.categoryId || null,
      note: draft.note || null,
      items: (draft.items || []).map((item, idx) => ({
        ordinal: idx + 1,
        label: item.name,
        quantity: item.qty != null ? String(item.qty) : null,
        unitPrice: item.unitPrice != null ? String(item.unitPrice) : null,
        amount: item.amount != null ? String(item.amount) : null,
      })),
      evidence: draft.evidence || [],
      validationWarnings: (draft.warnings || []).map((w) =>
        w.code && w.code !== "MODEL_WARNING" ? w.code : w.message || w.code,
      ),
    };
  }, [draft]);

  const handleSaveDraft = useCallback(
    async (patch: Partial<ReceiptSnapshot>, version: number) => {
      const key = generateIdempotencyKey();
      const updated = await patchReceiptDraft(receiptId, version, patch, key);
      const nextVersion = (updated as any).version ?? version + 1;
      setDraft((prev) =>
        prev
          ? {
              ...prev,
              version: nextVersion,
              merchantName:
                "merchantName" in patch
                  ? (patch.merchantName ?? null)
                  : (updated.merchantName ?? prev.merchantName),
              purchasedAt:
                "transactionDate" in patch
                  ? (patch.transactionDate ?? null)
                  : (updated.transactionDate ?? prev.purchasedAt),
              currency:
                "currency" in patch
                  ? (patch.currency ?? null)
                  : (updated.currency ?? prev.currency),
              totalAmount:
                "totalAmount" in patch
                  ? (patch.totalAmount ?? null)
                  : (updated.totalAmount ?? prev.totalAmount),
              total:
                "totalAmount" in patch
                  ? patch.totalAmount != null
                    ? Number(patch.totalAmount)
                    : null
                  : updated.totalAmount != null
                    ? Number(updated.totalAmount)
                    : prev.total,
              categoryId:
                "categoryId" in patch
                  ? (patch.categoryId ?? null)
                  : (updated.categoryId ?? prev.categoryId),
              accountId:
                "accountId" in patch
                  ? (patch.accountId ?? null)
                  : (updated.accountId ?? prev.accountId),
              note:
                "note" in patch
                  ? (patch.note ?? null)
                  : (updated.note ?? prev.note),
            }
          : null,
      );
      return { version: nextVersion };
    },
    [receiptId],
  );

  const pendingConfirmRef = useRef<{
    key: string;
    version: number;
    snapshot: ReceiptSnapshot;
  } | null>(null);

  const handleConfirm = useCallback(
    async (snapshot: ReceiptSnapshot, version: number) => {
      let key: string;
      const prevPending = pendingConfirmRef.current;
      // Retain and reuse idempotency key when retrying the same version & snapshot payload
      if (
        prevPending &&
        prevPending.version === version &&
        JSON.stringify(prevPending.snapshot) === JSON.stringify(snapshot)
      ) {
        key = prevPending.key;
      } else {
        key = generateIdempotencyKey();
        pendingConfirmRef.current = { key, version, snapshot };
      }

      const res = await confirmReceipt(receiptId, version, snapshot, key);
      pendingConfirmRef.current = null;
      notification.success(`${t("receiptOcr.detail.confirm.confirmed")} ${res.transactionId}`);

      try {
        const nextBatch = await fetchReceipts("REVIEW_READY", null, 10);
        const nextReceipt = nextBatch.find((r: any) => r.id !== receiptId);
        if (nextReceipt) {
          router.push(`/tools/receipt-ocr/${nextReceipt.id}`);
          return;
        }
      } catch {
        // Fallback to inbox if query fails
      }
      router.push("/tools/receipt-ocr");
    },
    [notification, receiptId, router, t],
  );

  const handleDefer = useCallback(() => {
    router.push("/tools/receipt-ocr");
  }, [router]);

  const handleRetry = async () => {
    if (!receiptId) return;
    setRetrying(true);
    setError("");
    try {
      await retryReceipt(receiptId);
      notification.info(t("receiptOcr.detail.retry.queued"));
      await loadReceipt();
    } catch (err) {
      setError(extractErrorMessage(err, t) || t("receiptOcr.detail.errors.retryReceipt"));
    } finally {
      setRetrying(false);
    }
  };

  const previewUrl = useMemo(
    () => (receipt?.preview?.url ? toReceiptBffUrl(receipt.preview.url) : ""),
    [receipt?.preview?.url],
  );
  const isImagePreview = receipt?.preview?.contentType?.startsWith("image/");
  const isPdfPreview = receipt?.preview?.contentType === "application/pdf";
  const viewerEvidence = useMemo(
    () =>
      (reviewDraft?.evidence || []).filter((item) => {
        const box = item.boundingBox;
        return (
          box != null &&
          box.ymin >= 0 &&
          box.xmin >= 0 &&
          box.ymax <= 1000 &&
          box.xmax <= 1000 &&
          box.ymax > box.ymin &&
          box.xmax > box.xmin
        );
      }),
    [reviewDraft?.evidence],
  );
  const viewerContext =
    viewerEvidence.find((item) => item.fieldPath === activeField) || viewerEvidence[0];

  return (
    <ProtectedShell
      title={t("receiptOcr.detail.title")}
      showRouteBreadcrumb={false}
      actions={
        <div className="flex flex-wrap items-center gap-2">
          <button
            type="button"
            onClick={handleBackToInbox}
            className="inline-flex items-center justify-center rounded-xl border border-slate-200 px-4 py-2 text-sm font-semibold text-slate-700 shadow-sm transition hover:bg-slate-50"
          >
            {t("receiptOcr.detail.backToInbox")}
          </button>
          <button
            type="button"
            onClick={async () => {
              if (formRef.current) {
                const canLeave = await formRef.current.safeLeave();
                if (!canLeave) return;
              }
              void loadReceipt();
            }}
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
        onNavigate={handleSafeNavigation}
      />

      {error && (
        <div className="mb-4 rounded-lg border border-rose-200 bg-rose-50 px-4 py-3 text-sm text-rose-700">
          {error}
        </div>
      )}

      {loading && (
        <div className="rounded-xl border border-slate-200 bg-white p-6 text-sm text-slate-500 shadow-sm">
          {t("receiptOcr.detail.loading")}
        </div>
      )}

      {!loading && receipt && (
        <div className="space-y-4">
          <section className="rounded-xl border border-slate-200 bg-white p-6 shadow-sm">
            <div className="flex flex-wrap items-start justify-between gap-4">
              <div>
                <p className="text-xs uppercase tracking-[0.28em] text-slate-400">
                  {t("receiptOcr.detail.session.eyebrow")}
                </p>
                <h1 className="mt-2 text-2xl font-semibold text-slate-900">{receipt.file.fileName}</h1>
                <p className="mt-1 text-xs text-slate-500">
                  {t("receiptOcr.detail.meta.uploadedAt")}:{" "}
                  {receipt.uploadedAt ? new Date(receipt.uploadedAt).toLocaleString(lang) : "—"}
                </p>
              </div>
              <div className="flex flex-col items-end gap-2">
                <div
                  className={`rounded-full px-3 py-1 text-sm font-semibold ${statusBadgeClass(receipt.receiptStatus, receipt.retryable)}`}
                >
                  {formatReceiptStatus(receipt.receiptStatus, t)}
                </div>
                {receipt.confirmedTransactionId && (
                  <span className="text-xs font-semibold text-emerald-700 bg-emerald-50 px-2.5 py-0.5 rounded-full border border-emerald-200">
                    {t("receiptOcr.detail.meta.transaction")}: {receipt.confirmedTransactionId}
                  </span>
                )}
              </div>
            </div>

            <details className="group mt-4 pt-3 border-t border-slate-100 text-xs">
              <summary className="cursor-pointer font-medium text-slate-500 hover:text-slate-700 list-none flex items-center gap-1.5 select-none">
                <span>Chi tiết kỹ thuật</span>
                <span className="transition-transform duration-200 group-open:rotate-180">▾</span>
              </summary>
              <dl className="mt-3 grid gap-3 text-xs text-slate-700 sm:grid-cols-2 lg:grid-cols-3 bg-slate-50 p-3 rounded-lg border border-slate-100">
                <div>
                  <dt className="text-slate-400">ID hóa đơn</dt>
                  <dd className="font-mono break-all text-slate-600 font-semibold">{receipt.receiptId}</dd>
                </div>
                <div>
                  <dt className="text-slate-400">{t("receiptOcr.detail.meta.processingStage")}</dt>
                  <dd className="font-semibold text-slate-700">{formatProcessingStage(receipt.processingStage, t)}</dd>
                </div>
                <div>
                  <dt className="text-slate-400">{t("receiptOcr.detail.meta.latestJob")}</dt>
                  <dd className="font-semibold text-slate-700">
                    {receipt.latestJob
                      ? `${receipt.latestJob.jobStatus} / #${receipt.latestJob.attemptNo}`
                      : "—"}
                  </dd>
                </div>
              </dl>
            </details>

            {receipt.error && (
              <div className="mt-4 rounded-xl border border-rose-200 bg-rose-50 px-4 py-3 text-sm text-rose-700">
                {[receipt.error.code, receipt.error.message].filter(Boolean).join(" — ")}
              </div>
            )}

            {canRetryReceipt(receipt.receiptStatus, receipt.retryable) && (
              <div className="mt-4">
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

          {/* Dual-Pane Layout: Left 7 cols for Image, Right 5 cols for Form. On mobile, Form displays first */}
          <div className="grid grid-cols-1 lg:grid-cols-12 gap-6 items-start">
            <div className="order-2 lg:order-1 lg:col-span-7 lg:sticky lg:top-6">
              {previewUrl && isImagePreview ? (
                <ReceiptImageViewer
                  imageUrl={previewUrl}
                  evidence={viewerEvidence}
                  activeField={activeField}
                  currentAssetId={viewerContext?.assetId || undefined}
                  currentPageId={viewerContext?.pageId || undefined}
                  currentPageNumber={viewerContext?.pageNumber || 1}
                  className="min-h-[520px]"
                />
              ) : (
                <section className="rounded-xl border border-[var(--color-border-subtle)] bg-[var(--color-surface)] p-6 shadow-sm">
                  <h2 className="text-lg font-semibold text-[var(--color-text-primary)]">
                    {t("receiptOcr.detail.preview.title")}
                  </h2>
                  <p className="mt-1 text-sm text-[var(--color-text-muted)]">
                    {t("receiptOcr.detail.preview.description")}
                  </p>
                  <div className="mt-4 rounded-2xl border border-dashed border-[var(--color-border-subtle)] bg-[var(--color-surface-subtle)] p-4">
                    {!previewUrl && (
                      <div className="text-sm text-[var(--color-text-muted)]">
                        {t("receiptOcr.detail.preview.unavailable")}
                      </div>
                    )}
                    {previewUrl && isPdfPreview && (
                      <div className="space-y-3">
                        <div className="flex items-center justify-between">
                          <span className="text-xs text-[var(--color-text-secondary)]">{receipt.file.fileName}</span>
                          <a
                            href={previewUrl}
                            target="_blank"
                            rel="noreferrer"
                            className="text-xs font-semibold text-[var(--color-primary)] hover:underline inline-flex items-center gap-1"
                          >
                            Tải / Mở tệp PDF ↗
                          </a>
                        </div>
                        <iframe
                          src={previewUrl}
                          title={receipt.file.fileName}
                          className="h-[42rem] w-full rounded-xl border border-[var(--color-border-subtle)] bg-white"
                        />
                      </div>
                    )}
                    {previewUrl && !isImagePreview && !isPdfPreview && (
                      <a
                        href={previewUrl}
                        target="_blank"
                        rel="noreferrer"
                        className="inline-flex rounded-xl border border-[var(--color-border-subtle)] bg-white px-4 py-2 text-sm font-semibold text-[var(--color-text-primary)] hover:bg-slate-100"
                      >
                        {t("receiptOcr.detail.preview.open")}
                      </a>
                    )}
                  </div>
                </section>
              )}
            </div>

            <div className="order-1 lg:order-2 lg:col-span-5 space-y-6">
              {!draft && !receipt.confirmedTransactionId && (
                <section className="rounded-xl border border-[var(--color-border-subtle)] bg-[var(--color-surface)] p-6 shadow-sm">
                  <h2 className="text-lg font-semibold text-[var(--color-text-primary)]">
                    {t("receiptOcr.detail.draft.title")}
                  </h2>
                  <p className="mt-4 text-sm text-[var(--color-text-muted)]">
                    {t("receiptOcr.detail.draft.notReady")}
                  </p>
                </section>
              )}

              {reviewDraft && !receipt.confirmedTransactionId && (
                <section className="rounded-xl border border-[var(--color-border-subtle)] bg-[var(--color-surface)] p-6 shadow-sm">
                  <ReceiptReviewForm
                    ref={formRef}
                    draft={reviewDraft}
                    accounts={accounts}
                    categories={categories}
                    onSaveDraft={handleSaveDraft}
                    onConfirm={handleConfirm}
                    onDefer={handleDefer}
                    onFocusField={setActiveField}
                    activeField={activeField}
                  />
                </section>
              )}

              {receipt.confirmedTransactionId && (
                <section className="rounded-xl border border-emerald-200 bg-emerald-50 p-6 shadow-sm">
                  <p className="text-sm font-semibold text-emerald-800">
                    {t("receiptOcr.detail.confirm.receiptConfirmed")}
                  </p>
                  <p className="mt-2 text-sm text-emerald-700">
                    {t("receiptOcr.detail.confirm.transactionId")} {receipt.confirmedTransactionId}
                  </p>
                  <div className="mt-4">
                    <Link
                      href="/transactions"
                      className="inline-flex rounded-xl bg-white px-4 py-2 text-sm font-semibold text-emerald-700 shadow-sm hover:bg-emerald-100"
                    >
                      {t("receiptOcr.detail.confirm.openTransactions")}
                    </Link>
                  </div>
                </section>
              )}
            </div>
          </div>
        </div>
  )}
</ProtectedShell>
  );
}
