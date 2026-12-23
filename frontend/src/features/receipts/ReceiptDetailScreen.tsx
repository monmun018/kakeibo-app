"use client";

import { Dialog } from "@headlessui/react";
import { ArrowLeft, Image as ImageIcon, X } from "lucide-react";
import Link from "next/link";
import { useParams, useRouter } from "next/navigation";
import { useCallback, useMemo, useRef, useState, useSyncExternalStore } from "react";
import { Breadcrumb } from "../../components/breadcrumb";
import { useI18n } from "../../components/i18n-provider";
import { useNotification } from "../../components/notification-provider";
import { Button, buttonClassName } from "../../components/ui/button";
import { ErrorState, LoadingState } from "../../components/ui/empty-state";
import { Surface } from "../../components/ui/surface";
import { ProtectedShell } from "../../components/protected-shell";
import { usePageHeader } from "../../hooks/use-page-header";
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
  ReceiptEvidenceItem,
  ReceiptSnapshot,
} from "./model";
import { canRetryReceipt, formatProcessingStage, formatReceiptStatus, statusBadgeClass } from "./status";
import { hasValidEvidenceBox, matchesDateEvidence, matchesMerchantEvidence } from "./evidence";
import { ReceiptImageViewer } from "./components/ReceiptImageViewer";
import { ReceiptReviewForm, type ReceiptReviewFormHandle } from "./components/ReceiptReviewForm";
import { useReceiptRealtime } from "../../providers/ReceiptRealtimeProvider";

export function ReceiptDetailScreen() {
  const router = useRouter();
  const params = useParams<{ receiptId: string }>();
  const { t } = useI18n();
  const notification = useNotification();
  const title = t("receiptOcr.detail.title");
  const receiptId = typeof params?.receiptId === "string" ? params.receiptId : "";

  const [receipt, setReceipt] = useState<ReceiptDetailResponse | null>(null);
  const [draft, setDraft] = useState<ReceiptDraftResponse | null>(null);
  const [accounts, setAccounts] = useState<Account[]>([]);
  const [categories, setCategories] = useState<Category[]>([]);
  const [activeField, setActiveField] = useState<string | null>(null);
  const [activeMerchant, setActiveMerchant] = useState<string | null>(null);
  const [activeDate, setActiveDate] = useState<string | null>(null);
  const [previewEvidence, setPreviewEvidence] = useState<ReceiptEvidenceItem | null>(null);
  const [loading, setLoading] = useState(true);
  const [previewOpen, setPreviewOpen] = useState(false);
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

  const handleBackToInbox = () => {
    void handleSafeNavigation("/tools/receipt-ocr");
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
  useSyncExternalStore(
    subscribeNavigationGuard,
    () => null,
    () => null,
  );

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
    } else {
      setDraft(null);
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
  useSyncExternalStore(
    subscribeLoadDetail,
    () => null,
    () => null,
  );

  const streamSource = useReceiptRealtime();

  const subscribeStreamDetailEvents = useCallback(
    (onStoreChange: () => void) => {
      void onStoreChange;
      if (!receiptId || !streamSource) return () => {};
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
            void loadReceipt().catch(() => setError(t("receiptOcr.detail.errors.refreshReceipt")));
          }
        }
      });
      return unsubscribe;
    },
    [streamSource, receiptId, loadReceipt, t],
  );
  useSyncExternalStore(
    subscribeStreamDetailEvents,
    () => null,
    () => null,
  );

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
              currency: "currency" in patch ? (patch.currency ?? null) : (updated.currency ?? prev.currency),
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
                "categoryId" in patch ? (patch.categoryId ?? null) : (updated.categoryId ?? prev.categoryId),
              accountId:
                "accountId" in patch ? (patch.accountId ?? null) : (updated.accountId ?? prev.accountId),
              note: "note" in patch ? (patch.note ?? null) : (updated.note ?? prev.note),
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

      await confirmReceipt(receiptId, version, snapshot, key);
      pendingConfirmRef.current = null;
      notification.success(t("receiptOcr.list.postedNotice"));

      try {
        const nextBatch = await fetchReceipts("REVIEW_READY", null, 10);
        const nextReceipt = nextBatch.find((r) => r.id !== receiptId);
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
  const canRetry = canRetryReceipt(receipt?.receiptStatus, receipt?.retryable);
  const isPdfPreview = receipt?.preview?.contentType === "application/pdf";
  const allValidEvidence = useMemo(
    () => (reviewDraft?.evidence || []).filter(hasValidEvidenceBox),
    [reviewDraft?.evidence],
  );
  const viewerEvidence = useMemo(() => {
    const currentMerchant =
      activeField === "merchantName" && activeMerchant !== null ? activeMerchant : reviewDraft?.merchantName;
    const currentDate =
      activeField === "transactionDate" && activeDate !== null ? activeDate : reviewDraft?.transactionDate;
    return allValidEvidence.filter((item) => {
      if (item.fieldPath === "merchantName") {
        return matchesMerchantEvidence(item.extractedText, currentMerchant);
      }
      if (item.fieldPath === "transactionDate") {
        return matchesDateEvidence(item.extractedText, currentDate);
      }
      return true;
    });
  }, [
    allValidEvidence,
    reviewDraft?.merchantName,
    reviewDraft?.transactionDate,
    activeField,
    activeMerchant,
    activeDate,
  ]);
  const viewerContext = viewerEvidence.find((item) => item.fieldPath === activeField) || viewerEvidence[0];

  const showEvidence = (fieldPath: string) => {
    setActiveField(fieldPath);
    if (window.matchMedia("(max-width: 1023px)").matches) setPreviewOpen(true);
  };
  const viewerProps = {
    imageUrl: previewUrl,
    evidence: viewerEvidence,
    activeField,
    previewEvidence,
    currentAssetId: viewerContext?.assetId ?? undefined,
    currentPageId: viewerContext?.pageId ?? undefined,
    currentPageNumber: viewerContext?.pageNumber ?? 1,
  };
  const refresh = async () => {
    if (formRef.current && !(await formRef.current.safeLeave())) return;
    setError("");
    try {
      await Promise.all([loadReceipt(), loadReferences()]);
    } catch {
      setError(t("receiptOcr.detail.errors.refreshReceipt"));
    }
  };

  const imageLabel = t("receiptOcr.viewer.image");
  usePageHeader(
    {
      title,
      actions:
        previewUrl && isImagePreview ? (
          <Button
            type="button"
            variant="secondary"
            className="w-10 !px-0 lg:hidden"
            aria-label={imageLabel}
            title={imageLabel}
            onClick={() => setPreviewOpen(true)}
          >
            <ImageIcon aria-hidden="true" className="size-5" />
          </Button>
        ) : null,
    },
    [title, imageLabel, previewUrl, isImagePreview],
  );

  const processing = receipt?.receiptStatus === "PROCESSING";
  const subscribeProcessing = useCallback(() => {
    if (!processing) return () => {};
    let inFlight = false;
    const timer = setInterval(async () => {
      if (inFlight) return;
      inFlight = true;
      try {
        await loadReceipt();
      } catch {
        // SSE and subsequent reconciliation attempts can still recover the current receipt.
      } finally {
        inFlight = false;
      }
    }, 10000);
    return () => clearInterval(timer);
  }, [loadReceipt, processing]);
  useSyncExternalStore(
    subscribeProcessing,
    () => null,
    () => null,
  );

  return (
    <ProtectedShell title={title} hideContentHeader>
      <div className="mx-auto w-full max-w-6xl min-w-0 space-y-4">
        <div>
          <div className="hidden lg:block">
            <Breadcrumb
              items={receiptOcrBreadcrumb("detail", {
                tools: t("navGroups.tools"),
                receiptOcr: t("nav.receiptOcr"),
                detail: t("receiptOcr.detail.title"),
              })}
              onNavigate={handleSafeNavigation}
            />
          </div>
          <Button
            type="button"
            variant="ghost"
            size="lg"
            className="lg:hidden"
            leftIcon={<ArrowLeft aria-hidden="true" className="size-4" />}
            onClick={handleBackToInbox}
          >
            {t("receiptOcr.detail.backToInbox")}
          </Button>
        </div>

        {streamSource?.isExhausted && (
          <div
            role="status"
            className="flex flex-wrap items-center justify-between gap-2 rounded-xl bg-[var(--color-surface-muted)] px-3 text-sm"
          >
            <span>{t("receiptOcr.list.disconnected")}</span>
            <Button type="button" variant="ghost" size="lg" onClick={streamSource.reconnect}>
              {t("receiptOcr.list.reconnect")}
            </Button>
          </div>
        )}
        {error && (
          <ErrorState
            title={error}
            action={
              <Button type="button" variant="secondary" onClick={refresh}>
                {t("common.retry")}
              </Button>
            }
          />
        )}
        {loading && <LoadingState label={t("receiptOcr.detail.loading")} />}

        {!loading && receipt && (
          <>
            <div className="grid min-w-0 gap-4 lg:grid-cols-2 lg:items-start lg:gap-6">
              <Surface className="min-w-0 space-y-3 p-3 sm:p-5">
                {receipt.receiptStatus !== "REVIEW_READY" && (
                  <span
                    role="status"
                    className={`inline-block rounded-full px-2.5 py-1 text-xs font-semibold ${statusBadgeClass(receipt.receiptStatus, receipt.retryable)}`}
                  >
                    {formatReceiptStatus(receipt.receiptStatus, t)}
                  </span>
                )}
                {receipt.error && (
                  <p role="status" className="text-sm text-[var(--color-error-700)]">
                    {t("receiptOcr.list.failedNotice")}
                  </p>
                )}

                {((previewUrl && !isImagePreview) || canRetry) && (
                  <div className="flex flex-wrap items-center gap-2">
                    {previewUrl && !isImagePreview && (
                      <a
                        href={previewUrl}
                        target="_blank"
                        rel="noreferrer"
                        className={buttonClassName({ variant: "secondary", size: "lg" })}
                      >
                        {t(isPdfPreview ? "receiptOcr.viewer.openPdf" : "receiptOcr.detail.preview.open")}
                      </a>
                    )}
                    {canRetry && (
                      <Button
                        type="button"
                        variant="secondary"
                        size="lg"
                        loading={retrying}
                        onClick={handleRetry}
                      >
                        {t("receiptOcr.detail.retry.submit")}
                      </Button>
                    )}
                  </div>
                )}

                {receipt.confirmedTransactionId ? (
                  <div className="space-y-3">
                    <p className="font-semibold">{t("receiptOcr.detail.confirm.receiptConfirmed")}</p>
                    <Link
                      href={`/transactions?highlight=${encodeURIComponent(receipt.confirmedTransactionId)}`}
                      className={buttonClassName({ variant: "secondary", size: "lg" })}
                    >
                      {t("receiptOcr.list.transactionAction")}
                    </Link>
                  </div>
                ) : reviewDraft && receipt.receiptStatus !== "CANCELLED" ? (
                  <ReceiptReviewForm
                    ref={formRef}
                    draft={{ ...reviewDraft, evidence: allValidEvidence }}
                    accounts={accounts}
                    categories={categories}
                    onSaveDraft={handleSaveDraft}
                    onConfirm={handleConfirm}
                    onDefer={handleDefer}
                    onFocusField={(field, value) => {
                      setActiveField(field);
                      if (field === "merchantName") setActiveMerchant(value ?? null);
                      if (field === "transactionDate") setActiveDate(value ?? null);
                    }}
                    onShowEvidence={previewUrl && isImagePreview ? showEvidence : undefined}
                    onPreviewEvidence={setPreviewEvidence}
                    activeField={activeField}
                  />
                ) : (
                  <p className="text-sm text-[var(--color-text-muted)]">
                    {t(
                      receipt.receiptStatus === "CANCELLED"
                        ? "receiptOcr.list.cancelled"
                        : "receiptOcr.detail.draft.notReady",
                    )}
                  </p>
                )}
              </Surface>
              <div className="hidden min-w-0 lg:sticky lg:top-4 lg:block">
                {previewUrl && isImagePreview ? (
                  <ReceiptImageViewer {...viewerProps} onExpand={() => setPreviewOpen(true)} />
                ) : previewUrl && isPdfPreview ? (
                  <iframe
                    src={previewUrl}
                    title={receipt.file.fileName}
                    loading="lazy"
                    className="h-[min(70dvh,44rem)] w-full rounded-xl border border-[var(--color-border-subtle)]"
                  />
                ) : (
                  <Surface className="p-4 text-sm text-[var(--color-text-muted)]">
                    {t("receiptOcr.detail.preview.unavailable")}
                  </Surface>
                )}
              </div>
            </div>

            {(receipt.error || receipt.receiptStatus === "PROCESSING") && (
              <details className="text-xs text-[var(--color-text-muted)]">
                <summary className="w-fit cursor-pointer py-2">{t("receiptOcr.viewer.technical")}</summary>
                <dl className="grid gap-3 sm:grid-cols-3">
                  <div className="min-w-0">
                    <dt>{t("receiptOcr.viewer.id")}</dt>
                    <dd className="break-all font-mono">{receipt.receiptId}</dd>
                  </div>
                  <div>
                    <dt>{t("receiptOcr.detail.meta.processingStage")}</dt>
                    <dd>{formatProcessingStage(receipt.processingStage, t)}</dd>
                  </div>
                  <div>
                    <dt>{t("receiptOcr.detail.meta.latestJob")}</dt>
                    <dd>
                      {receipt.latestJob
                        ? `${formatProcessingStage(receipt.latestJob.jobStatus, t)} / #${receipt.latestJob.attemptNo}`
                        : "—"}
                    </dd>
                  </div>
                  {receipt.error?.code && (
                    <div>
                      <dt>{t("receiptOcr.viewer.errorCode")}</dt>
                      <dd className="break-all font-mono">{receipt.error.code}</dd>
                    </div>
                  )}
                </dl>
              </details>
            )}

            {previewOpen && previewUrl && isImagePreview && (
              <Dialog open onClose={() => setPreviewOpen(false)} className="fixed inset-0 z-50">
                <div aria-hidden="true" className="fixed inset-0 bg-black/45" />
                <div className="fixed inset-0 flex items-end justify-center overflow-y-auto sm:items-center sm:p-4">
                  <Dialog.Panel className="max-h-[100dvh] w-full max-w-3xl overflow-y-auto rounded-t-2xl bg-[var(--color-surface-default)] p-3 pb-[max(0.75rem,env(safe-area-inset-bottom))] sm:rounded-2xl">
                    <div className="mb-2 flex items-center justify-between gap-2">
                      <Dialog.Title className="font-semibold">{t("receiptOcr.viewer.image")}</Dialog.Title>
                      <Button
                        type="button"
                        variant="ghost"
                        size="lg"
                        className="w-11 !px-0"
                        aria-label={t("receiptOcr.viewer.close")}
                        onClick={() => setPreviewOpen(false)}
                      >
                        <X aria-hidden="true" className="size-5" />
                      </Button>
                    </div>
                    <ReceiptImageViewer {...viewerProps} />
                  </Dialog.Panel>
                </div>
              </Dialog>
            )}
          </>
        )}
      </div>
    </ProtectedShell>
  );
}
