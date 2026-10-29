"use client";

import React, { useCallback, useMemo, useRef, useState, useSyncExternalStore } from "react";
import { useRouter } from "next/navigation";
import { Breadcrumb } from "../../components/breadcrumb";
import { useI18n } from "../../components/i18n-provider";
import { useNotification } from "../../components/notification-provider";
import { ProtectedShell } from "../../components/protected-shell";
import { EmptyState, ErrorState, LoadingState } from "../../components/ui/empty-state";
import { Surface } from "../../components/ui/surface";
import { receiptOcrBreadcrumb } from "../../lib/route-context";
import {
  createUploadManifest,
  uploadAssetBinary,
  completeUpload,
  fetchReceipts,
  fetchReceiptCapabilities,
  retryReceipt,
} from "./api";
import type { ReceiptFilter, ReceiptSummary, UploadAssetDeclaration } from "./model";
import { ReceiptListItemCard } from "./components/ReceiptListItemCard";
import { UploadStagingQueue, StagedUploadItem, ProgressUpdater } from "./components/UploadStagingQueue";
import { useReceiptEventStream } from "./hooks/useReceiptEventStream";
import { useReceiptUploadSession } from "./hooks/useReceiptUploadSession";
import { useReceiptRealtime } from "../../providers/ReceiptRealtimeProvider";

export interface ReceiptInboxScreenProps {
  initialReceipts?: ReceiptSummary[] | any[];
  onOpenReceipt?: (id: string) => void;
}

type TabKey = "REVIEW_READY" | "PROCESSING" | "POSTED" | "FAILED" | "ALL";

interface FilterTab {
  key: TabKey;
  label: string;
}

const FILTER_TABS: FilterTab[] = [
  { key: "REVIEW_READY", label: "Cần kiểm tra" },
  { key: "PROCESSING", label: "Đang xử lý" },
  { key: "POSTED", label: "Đã ghi" },
  { key: "FAILED", label: "Có lỗi" },
  { key: "ALL", label: "Tất cả" },
];

function useSafeI18n() {
  try {
    return useI18n();
  } catch {
    return {
      lang: "vi" as const,
      t: (key: string) => key,
      setLang: () => {},
      locales: ["vi", "en", "ja"],
    };
  }
}

function useSafeNotification() {
  try {
    const ctx = useNotification();
    return {
      showNotification: (msg: string) => ctx.info(msg),
      showError: (msg: string) => ctx.error(msg),
      showSuccess: (msg: string) => ctx.success(msg),
    };
  } catch {
    return {
      showNotification: () => {},
      showError: () => {},
      showSuccess: () => {},
    };
  }
}

async function computeSha256(file: File): Promise<string> {
  try {
    const buffer = await file.arrayBuffer();
    const hashBuffer = await crypto.subtle.digest("SHA-256", buffer);
    const hashArray = Array.from(new Uint8Array(hashBuffer));
    return hashArray.map((b) => b.toString(16).padStart(2, "0")).join("");
  } catch {
    return `sha256-fallback-${Date.now()}-${file.size}`;
  }
}

export function ReceiptInboxScreen({ initialReceipts, onOpenReceipt }: ReceiptInboxScreenProps) {
  const router = useRouter();
  const { t } = useSafeI18n();
  const notification = useSafeNotification();
  const uploadSession = useReceiptUploadSession();

  const [activeTab, setActiveTab] = useState<TabKey>("REVIEW_READY");
  const [receipts, setReceipts] = useState<any[]>(initialReceipts ?? []);
  const [statusCounts, setStatusCounts] = useState<Record<string, number> | null>(null);
  const [loading, setLoading] = useState<boolean>(!initialReceipts);
  const [nextCursor, setNextCursor] = useState<string | null>(null);
  const [loadingMore, setLoadingMore] = useState<boolean>(false);
  const [error, setError] = useState<string>("");
  const [jpBannerDismissed, setJpBannerDismissed] = useState<boolean>(true);
  const [isJpMode, setIsJpMode] = useState<boolean>(true);
  const requestGenRef = useRef(0);

  const loadData = useCallback(
    async (tab: TabKey, silent = false) => {
      if (initialReceipts) return;
      const currentGen = ++requestGenRef.current;
      try {
        if (!silent) {
          setLoading(true);
        }
        setError("");
        const filterParam = (tab === "ALL" ? "ALL" : tab) as ReceiptFilter;
        const data = await fetchReceipts(filterParam);
        if (currentGen !== requestGenRef.current) {
          // Discard stale response from prior tab change or race condition
          return;
        }

        if (silent) {
          setReceipts((prev) => {
            const freshIds = new Set(data.map((r: any) => r.id));
            // First page items: directly replace with fresh items matching current tab filter
            // Subsequent items (loaded via handleLoadMore): retain only if not promoted to first page
            const subsequentItems = prev.slice(data.length).filter((p: any) => !freshIds.has(p.id));
            return [...data, ...subsequentItems];
          });
          if ((data as any).statusCounts) {
            setStatusCounts((data as any).statusCounts);
          }
          if (data.nextCursor !== undefined) {
            setNextCursor(data.nextCursor || null);
          }
        } else {
          setReceipts(data);
          setNextCursor(data.nextCursor || null);
          if ((data as any).statusCounts) {
            setStatusCounts((data as any).statusCounts);
          }
        }
      } catch (err: any) {
        if (currentGen === requestGenRef.current && !silent) {
          setError(err?.message || "Không thể tải danh sách hóa đơn");
        }
      } finally {
        if (currentGen === requestGenRef.current && !silent) {
          setLoading(false);
        }
      }
    },
    [initialReceipts],
  );

  const subscribeInitialLoad = useCallback(
    (onStoreChange: () => void) => {
      void onStoreChange;
      if (!initialReceipts) {
        void loadData(activeTab);
      }
      return () => {};
    },
    [activeTab, loadData, initialReceipts],
  );
  useSyncExternalStore(subscribeInitialLoad, () => null, () => null);

  const realtime = useReceiptRealtime();
  const fallbackStream = useReceiptEventStream({ enabled: !realtime });
  const streamSource = realtime || fallbackStream;
  const isConnected = streamSource.isConnected;

  const subscribeStreamEvents = useCallback(
    (onStoreChange: () => void) => {
      void onStoreChange;
      const unsubscribe = streamSource.subscribe((event) => {
        if (
          event.type === "receipt.review-ready" ||
          event.type === "receipt.posted" ||
          event.type === "receipt.failed" ||
          event.type === "receipt.cancelled" ||
          event.type === "stream.reset"
        ) {
          // Immediate local reconciliation for receipts transitioning out of the active tab
          if (event.receiptId) {
            setReceipts((prev) => {
              if (event.type === "receipt.posted" && activeTab === "REVIEW_READY") {
                return prev.filter((r) => r.id !== event.receiptId);
              }
              if (event.type === "receipt.review-ready" && activeTab === "PROCESSING") {
                return prev.filter((r) => r.id !== event.receiptId);
              }
              return prev;
            });
          }

          // Silently refresh data without duplicate toasts or full-screen spinner flash
          void loadData(activeTab, true /* silent */);
        }
      });
      return unsubscribe;
    },
    [streamSource, activeTab, loadData],
  );
  useSyncExternalStore(subscribeStreamEvents, () => null, () => null);

  const handleOpen = (id: string) => {
    if (onOpenReceipt) {
      onOpenReceipt(id);
      return;
    }
    const item = receipts.find((r) => r.id === id);
    if (item && (item.status === "POSTED" || item.receiptStatus === "POSTED")) {
      const txId = item.transactionId || item.confirmedTransactionId;
      router.push(txId ? `/transactions?highlight=${encodeURIComponent(txId)}` : "/transactions");
      return;
    }
    router.push(`/tools/receipt-ocr/${id}`);
  };

  const handleLoadMore = async () => {
    if (!nextCursor || loadingMore) return;
    try {
      setLoadingMore(true);
      const filterParam = (activeTab === "ALL" ? "ALL" : activeTab) as ReceiptFilter;
      const moreData = await fetchReceipts(filterParam, nextCursor, 20);
      setReceipts((prev) => {
        const existingIds = new Set(prev.map((r) => r.id));
        const newItems = moreData.filter((r) => !existingIds.has(r.id));
        return [...prev, ...newItems];
      });
      setNextCursor(moreData.nextCursor || null);
      if ((moreData as any).statusCounts) {
        setStatusCounts((moreData as any).statusCounts);
      }
    } catch (err: any) {
      notification.showError(err?.message || "Không thể tải thêm hóa đơn");
    } finally {
      setLoadingMore(false);
    }
  };

  const filteredReceipts = useMemo(() => {
    if (initialReceipts) {
      if (activeTab === "ALL") return receipts;
      return receipts.filter((r) => (r.status || r.receiptStatus) === activeTab);
    }
    return receipts;
  }, [receipts, activeTab, initialReceipts]);

  const handleUploadStart = async (
    items: StagedUploadItem[],
    sameReceipt: boolean,
    updateProgress: ProgressUpdater,
  ) => {
    try {
      if (sameReceipt) {
        const declarations: UploadAssetDeclaration[] = await Promise.all(
          items.map(async (item) => ({
            fileName: item.file.name,
            contentType: item.file.type || "image/jpeg",
            sizeBytes: item.file.size,
            sha256: await computeSha256(item.file),
          })),
        );

        const idempotencyKey = `upload-multi-${Date.now()}-${Math.random().toString(36).slice(2, 7)}`;
        let manifest;
        try {
          manifest = await createUploadManifest(declarations, idempotencyKey);
        } catch (err: any) {
          items.forEach((item) => {
            updateProgress(item.id, {
              status: "failed",
              errorMessage: err?.message || "Không thể khởi tạo phiên tải lên",
            });
          });
          notification.showError(
            err?.message || "Không thể khởi tạo phiên tải lên nhiều trang. Vui lòng thử lại.",
          );
          throw err;
        }

        let failedAny = false;
        for (let i = 0; i < manifest.intents.length; i++) {
          const intent = manifest.intents[i];
          const item = items[intent.ordinal - 1] || items[i];
          try {
            updateProgress(item.id, { progressPercent: 10, status: "uploading" });
            await uploadAssetBinary(
              manifest.receiptId,
              intent.intentId,
              item.file,
              (loaded, total) => {
                const percent = Math.min(Math.round((loaded / total) * 90), 90);
                updateProgress(item.id, {
                  progressPercent: percent,
                  loadedBytes: loaded,
                  totalBytes: total,
                });
              },
            );
            updateProgress(item.id, { progressPercent: 95 });
            await completeUpload(manifest.receiptId, intent.intentId);
            updateProgress(item.id, { progressPercent: 100, status: "completed" });
          } catch (err: any) {
            failedAny = true;
            updateProgress(item.id, {
              status: "failed",
              errorMessage: err?.message || "Tải lên trang này thất bại",
            });
            // Mark all remaining pages as failed so they don't remain stuck in "uploading"
            for (let j = i + 1; j < manifest.intents.length; j++) {
              const skippedItem = items[manifest.intents[j].ordinal - 1] || items[j];
              if (skippedItem) {
                updateProgress(skippedItem.id, {
                  status: "failed",
                  errorMessage: "Bị hủy do trang trước tải lên thất bại",
                });
              }
            }
            break;
          }
        }
        if (failedAny) {
          notification.showError(
            "Có lỗi xảy ra khi tải lên một số trang của hóa đơn. Bạn có thể thử lại các trang bị lỗi.",
          );
          throw new Error("Một số trang tải lên thất bại");
        } else {
          notification.showSuccess("Đã tải lên toàn bộ các trang hóa đơn thành công.");
          void loadData(activeTab);
        }
      } else {
        let successCount = 0;
        let failCount = 0;
        for (const item of items) {
          try {
            const sha256 = await computeSha256(item.file);
            const declaration: UploadAssetDeclaration = {
              fileName: item.file.name,
              contentType: item.file.type || "image/jpeg",
              sizeBytes: item.file.size,
              sha256,
            };

            const idempotencyKey = `upload-single-${Date.now()}-${item.id}`;
            updateProgress(item.id, {
              progressPercent: 5,
              status: "uploading",
              loadedBytes: 0,
              totalBytes: item.file.size,
            });
            const manifest = await createUploadManifest([declaration], idempotencyKey);
            const intent = manifest.intents[0];

            await uploadAssetBinary(
              manifest.receiptId,
              intent.intentId,
              item.file,
              (loaded, total) => {
                const percent = Math.min(Math.round((loaded / total) * 95), 95);
                updateProgress(item.id, {
                  progressPercent: percent,
                  loadedBytes: loaded,
                  totalBytes: total,
                });
              },
            );
            updateProgress(item.id, {
              progressPercent: 98,
              loadedBytes: item.file.size,
              totalBytes: item.file.size,
            });
            await completeUpload(manifest.receiptId, intent.intentId);
            updateProgress(item.id, { progressPercent: 100, status: "completed" });
            successCount++;
          } catch (err: any) {
            failCount++;
            updateProgress(item.id, {
              status: "failed",
              errorMessage: err?.message || "Tải lên thất bại",
            });
          }
        }
        if (successCount > 0) {
          notification.showSuccess(`Đã tải lên thành công ${successCount} hóa đơn.`);
          void loadData(activeTab);
        }
        if (failCount > 0) {
          notification.showError(`${failCount} file tải lên thất bại. Vui lòng thử lại.`);
        }
      }
    } catch (err: any) {
      // Errors already notified inside specific branches are skipped here if error message matches
      if (!sameReceipt) {
        notification.showError(err?.message || "Không thể tải lên hóa đơn. Vui lòng thử lại.");
      }
    }
  };

  const handleRetry = useCallback(
    async (id: string) => {
      try {
        await retryReceipt(id);
        notification.showSuccess("Đã gửi yêu cầu thử lại xử lý hóa đơn.");
        void loadData(activeTab);
      } catch (err: any) {
        notification.showError(err?.message || "Không thể thử lại xử lý hóa đơn.");
      }
    },
    [notification, loadData, activeTab],
  );

  const handleDismissJpBanner = useCallback(() => {
    try {
      localStorage.setItem("kakeibo.receipt.jpCapabilityBannerDismissed", "1");
    } catch {
      // localStorage unavailable; dismiss only for this session
    }
    setJpBannerDismissed(true);
  }, []);

  const subscribeCapabilitiesAndBanner = useCallback((onStoreChange: () => void) => {
    void onStoreChange;
    try {
      const dismissed = localStorage.getItem("kakeibo.receipt.jpCapabilityBannerDismissed") === "1";
      if (!dismissed) {
        setJpBannerDismissed(false);
      }
    } catch {
      setJpBannerDismissed(false);
    }

    if (typeof fetchReceiptCapabilities === "function") {
      void fetchReceiptCapabilities()
        .then((caps) => {
          if (caps?.processingMode) {
            setIsJpMode(caps.processingMode === "jp-local" || caps.profile === "jp-receipt-v1");
          }
        })
        .catch(() => {
          // Retain default
        });
    }
    return () => {};
  }, []);
  useSyncExternalStore(subscribeCapabilitiesAndBanner, () => null, () => null);

  const subscribeFallbackPolling = useCallback(
    (onStoreChange: () => void) => {
      void onStoreChange;
      if (initialReceipts) return () => {};
      const hasProcessing = receipts.some(
        (r) => (r.status || r.receiptStatus) === "PROCESSING",
      );
      // When SSE is connected, real-time events push updates instantly.
      // When SSE is disconnected, use a fallback 10s polling interval if any receipts are PROCESSING.
      if (!isConnected && (activeTab === "PROCESSING" || hasProcessing)) {
        const interval = setInterval(() => {
          void loadData(activeTab);
        }, 10000);
        return () => clearInterval(interval);
      }
      return () => {};
    },
    [activeTab, receipts, loadData, initialReceipts, isConnected],
  );
  useSyncExternalStore(subscribeFallbackPolling, () => null, () => null);

  const tabCounts = useMemo(() => {
    if (statusCounts) {
      return {
        REVIEW_READY: statusCounts["REVIEW_READY"] ?? 0,
        PROCESSING: statusCounts["PROCESSING"] ?? 0,
        POSTED: statusCounts["POSTED"] ?? 0,
        FAILED: statusCounts["FAILED"] ?? 0,
        ALL: statusCounts["ALL"] ?? receipts.length,
      };
    }
    const counts: Record<TabKey, number> = {
      REVIEW_READY: 0,
      PROCESSING: 0,
      POSTED: 0,
      FAILED: 0,
      ALL: receipts.length,
    };
    receipts.forEach((r) => {
      const s = (r.status || r.receiptStatus) as TabKey;
      if (counts[s] !== undefined) {
        counts[s]++;
      }
    });
    return counts;
  }, [receipts, statusCounts]);

  const breadcrumbLabels = useMemo(
    () => ({
      tools: t("navGroups.tools") || "Công cụ",
      receiptOcr: t("receiptOcr.title") || "Đọc hóa đơn",
      inbox: t("receiptOcr.inbox.title") || "Hộp nhận hóa đơn",
      detail: t("receiptOcr.detail.title") || "Chi tiết hóa đơn",
      receiptPrefix: t("receiptOcr.receiptPrefix") || "Hóa đơn",
    }),
    [t],
  );

  return (
    <ProtectedShell title="Hộp nhận hóa đơn">
      <div className="max-w-6xl mx-auto px-4 py-6 space-y-6">
        <Breadcrumb items={receiptOcrBreadcrumb("list", breadcrumbLabels)} />

        <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4">
          <div>
            <h1 className="text-xl font-bold text-[var(--color-text-primary)]">
              Hộp nhận hóa đơn
              {tabCounts.REVIEW_READY > 0 && (
                <span className="ml-2 text-sm font-normal text-[var(--color-text-muted)]">
                  ({tabCounts.REVIEW_READY} cần kiểm tra)
                </span>
              )}
            </h1>
            <p className="mt-1 text-sm text-[var(--color-text-muted)]">
              Tiếp nhận, kiểm tra và chuyển hóa đơn thành giao dịch chi tiêu
            </p>
          </div>
        </div>

        {/* JP capability scope banner — non-sticky, dismissible, persisted in localStorage */}
        {isJpMode && !jpBannerDismissed && (
          <div className="flex items-center justify-between gap-3 px-3.5 py-2.5 rounded-xl bg-[var(--color-primary)]/10 border border-[var(--color-primary)]/20 text-xs text-[var(--color-text-secondary)]">
            <span>{t("receiptOcr.capabilities.jpOnlyBanner")}</span>
            <button
              type="button"
              aria-label={t("receiptOcr.capabilities.dismissBanner")}
              onClick={handleDismissJpBanner}
              className="shrink-0 text-[var(--color-text-muted)] hover:text-[var(--color-text-secondary)] transition-colors"
            >
              ✕
            </button>
          </div>
        )}

        {/* Upload queue section */}
        <UploadStagingQueue
          onUploadStart={handleUploadStart}
          onCancelUpload={uploadSession.cancelUpload}
          compact={receipts.length > 0}
        />

        {streamSource.isExhausted && (
          <div className="flex items-center justify-between p-3.5 rounded-xl bg-amber-500/10 border border-amber-500/20 text-xs text-amber-800">
            <span>Mất kết nối nhận cập nhật thời gian thực sau nhiều lần thử lại.</span>
            <button
              type="button"
              onClick={() => streamSource.reconnect()}
              className="px-3 py-1.5 rounded-lg bg-amber-600 hover:bg-amber-700 text-white font-semibold transition-colors shrink-0"
            >
              Kết nối lại
            </button>
          </div>
        )}

        {/* Filter navigation */}
        <div className="border-b border-[var(--color-border-subtle)]">
          <nav className="flex space-x-2 sm:space-x-4 overflow-x-auto pb-px" aria-label="Bộ lọc trạng thái">
            {FILTER_TABS.map((tab) => {
              const isActive = activeTab === tab.key;
              const count = tabCounts[tab.key];
              return (
                <button
                  key={tab.key}
                  type="button"
                  onClick={() => setActiveTab(tab.key)}
                  className={`px-3 py-2 text-sm whitespace-nowrap border-b-2 transition-colors min-h-[44px] flex items-center gap-1.5 ${
                    isActive
                      ? "border-[var(--color-primary)] text-[var(--color-primary)] font-semibold"
                      : "border-transparent text-[var(--color-text-secondary)] hover:text-[var(--color-text-primary)] hover:border-[var(--color-border-hover)]"
                  }`}
                >
                  <span>{tab.label}</span>
                  {count > 0 && (
                    <span
                      className={`px-1.5 py-0.5 rounded-full text-xs font-normal ${
                        isActive
                          ? "bg-[var(--color-primary)]/10 text-[var(--color-primary)] font-medium"
                          : "bg-[var(--color-surface-subtle)] text-[var(--color-text-muted)]"
                      }`}
                    >
                      {count}
                    </span>
                  )}
                </button>
              );
            })}
          </nav>
        </div>

        {/* Content list */}
        {loading ? (
          <Surface className="p-8">
            <LoadingState label="Đang tải danh sách hóa đơn..." />
          </Surface>
        ) : error ? (
          <Surface className="p-8">
            <ErrorState
              title="Không thể tải hóa đơn"
              description={error}
              action={
                <button
                  type="button"
                  onClick={() => void loadData(activeTab)}
                  className="px-4 py-2 rounded-lg text-sm font-medium bg-[var(--color-primary)] text-[var(--color-primary-contrast)] hover:bg-[var(--color-primary-hover)] transition-colors min-h-[44px]"
                >
                  Thử lại
                </button>
              }
            />
          </Surface>
        ) : filteredReceipts.length === 0 ? (
          <Surface className="p-8">
            <EmptyState
              title="Không có hóa đơn nào"
              description={`Chưa có hóa đơn nào trong mục "${FILTER_TABS.find((t) => t.key === activeTab)?.label}".`}
            />
          </Surface>
        ) : (
          <div className="space-y-4">
            <div className="space-y-3">
              {filteredReceipts.map((receipt) => (
                <ReceiptListItemCard
                  key={receipt.id}
                  receipt={receipt}
                  onOpen={handleOpen}
                  onRetry={handleRetry}
                />
              ))}
            </div>

            {nextCursor && (
              <div className="flex justify-center pt-2">
                <button
                  type="button"
                  onClick={handleLoadMore}
                  disabled={loadingMore}
                  className="px-6 py-2.5 rounded-xl border border-[var(--color-border-subtle)] bg-[var(--color-surface)] hover:bg-[var(--color-surface-hover)] text-sm font-medium text-[var(--color-text-primary)] shadow-sm transition-colors min-h-[44px] disabled:opacity-50"
                >
                  {loadingMore ? "Đang tải..." : "Tải thêm hóa đơn"}
                </button>
              </div>
            )}
          </div>
        )}
      </div>
    </ProtectedShell>
  );
}
