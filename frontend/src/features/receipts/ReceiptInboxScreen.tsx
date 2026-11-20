"use client";

import { useCallback, useId, useMemo, useRef, useState, useSyncExternalStore } from "react";
import { Plus, Trash2, X } from "lucide-react";
import { useRouter } from "next/navigation";
import { Breadcrumb } from "../../components/breadcrumb";
import { useI18n } from "../../components/i18n-provider";
import { useNotification } from "../../components/notification-provider";
import { ProtectedShell } from "../../components/protected-shell";
import { Button } from "../../components/ui/button";
import { EmptyState, ErrorState, LoadingState } from "../../components/ui/empty-state";
import { Surface } from "../../components/ui/surface";
import { usePageHeader } from "../../hooks/use-page-header";
import { receiptOcrBreadcrumb } from "../../lib/route-context";
import { fetchReceipts, fetchReceiptCapabilities, cancelReceipt, generateIdempotencyKey } from "./api";
import type { ReceiptCapabilities, ReceiptSummary } from "./model";
import { ReceiptListItemCard } from "./components/ReceiptListItemCard";
import { UploadStagingQueue, StagedUploadItem, ProgressUpdater } from "./components/UploadStagingQueue";
import { useReceiptUploadSession } from "./hooks/useReceiptUploadSession";
import { RemoveReceiptDialog } from "./components/RemoveReceiptDialog";
import { useReceiptRealtime } from "../../providers/ReceiptRealtimeProvider";

export interface ReceiptInboxScreenProps {
  initialReceipts?: ReceiptSummary[];
  onOpenReceipt?: (id: string) => void;
}

type TabKey = "REVIEW_READY" | "PROCESSING" | "POSTED" | "FAILED" | "ALL";

const FILTER_TABS: { key: TabKey; label: string }[] = [
  { key: "REVIEW_READY", label: "receiptOcr.list.review" },
  { key: "PROCESSING", label: "receiptOcr.list.processing" },
  { key: "POSTED", label: "receiptOcr.list.posted" },
  { key: "FAILED", label: "receiptOcr.list.failed" },
  { key: "ALL", label: "receiptOcr.list.all" },
];

function useSafeNotification() {
  try {
    const ctx = useNotification();
    return {
      showError: (msg: string) => ctx.error(msg),
      showSuccess: (msg: string) => ctx.success(msg),
    };
  } catch {
    return {
      showError: () => {},
      showSuccess: () => {},
    };
  }
}

export function ReceiptInboxScreen({ initialReceipts, onOpenReceipt }: ReceiptInboxScreenProps) {
  const router = useRouter();
  const { t } = useI18n();
  const notification = useSafeNotification();
  const uploadSession = useReceiptUploadSession();
  const visibleCount = useRef(20);
  const [selectedIds, setSelectedIds] = useState<Set<string>>(new Set());
  const [selectingAll, setSelectingAll] = useState(false);
  const [removeOpen, setRemoveOpen] = useState(false);
  const selectionGeneration = useRef(0);
  const [isRemoving, setIsRemoving] = useState(false);
  const [uploadOpen, setUploadOpen] = useState(false);
  const uploadPanelId = useId();

  const [activeTab, setActiveTab] = useState<TabKey>("REVIEW_READY");
  const activeTabRef = useRef<TabKey>(activeTab);
  const [receipts, setReceipts] = useState<ReceiptSummary[]>(initialReceipts ?? []);
  const [statusCounts, setStatusCounts] = useState<Record<string, number> | null>(null);
  const [loading, setLoading] = useState<boolean>(!initialReceipts);
  const [nextCursor, setNextCursor] = useState<string | null>(null);
  const [loadingMore, setLoadingMore] = useState<boolean>(false);
  const [error, setError] = useState(false);
  const [jpBannerDismissed, setJpBannerDismissed] = useState<boolean>(true);
  const [capabilities, setCapabilities] = useState<ReceiptCapabilities | null>(null);
  const isJpMode =
    !capabilities || capabilities.processingMode === "jp-local" || capabilities.profile === "jp-receipt-v1";
  const requestGenRef = useRef(0);

  const loadData = useCallback(
    async (tab: TabKey, silent = false) => {
      if (initialReceipts || activeTabRef.current !== tab) return;
      const currentGen = ++requestGenRef.current;
      try {
        if (!silent) {
          setLoading(true);
        }
        const targetCount = silent ? visibleCount.current : 20;
        const data = await fetchReceipts(tab);
        const loaded = [...data];
        let cursor = data.nextCursor ?? null;
        while (cursor && loaded.length < targetCount) {
          const nextPage = await fetchReceipts(tab, cursor, 20);
          if (currentGen !== requestGenRef.current) return;
          loaded.push(...nextPage);
          cursor = nextPage.nextCursor ?? null;
        }
        if (currentGen !== requestGenRef.current) return;

        visibleCount.current = Math.max(20, loaded.length);
        setReceipts(Array.from(new Map(loaded.map((receipt) => [receipt.id, receipt])).values()));
        setError(false);
        setStatusCounts(data.statusCounts ?? null);
        setNextCursor(cursor);
      } catch {
        if (currentGen === requestGenRef.current && !silent) setError(true);
      } finally {
        if (currentGen === requestGenRef.current) setLoading(false);
      }
    },
    [initialReceipts],
  );

  const subscribeInitialLoad = useCallback(() => {
    void loadData(activeTab);
    return () => {};
  }, [activeTab, loadData]);
  useSyncExternalStore(
    subscribeInitialLoad,
    () => null,
    () => null,
  );

  const streamSource = useReceiptRealtime();
  const isConnected = streamSource?.isConnected ?? false;
  const subscribe = streamSource?.subscribe;
  const refreshState = useRef({
    running: false,
    pending: false,
    timer: null as ReturnType<typeof setTimeout> | null,
  });

  const scheduleRefresh = useCallback(() => {
    if (initialReceipts) return;
    const state = refreshState.current;
    state.pending = true;
    if (state.running || state.timer !== null) return;
    state.timer = setTimeout(async () => {
      state.timer = null;
      state.running = true;
      try {
        while (state.pending) {
          state.pending = false;
          await loadData(activeTabRef.current, true);
        }
      } finally {
        state.running = false;
      }
    }, 200);
  }, [initialReceipts, loadData]);

  const subscribeRefreshLifecycle = useCallback(() => {
    return () => {
      const state = refreshState.current;
      state.pending = false;
      if (state.timer !== null) clearTimeout(state.timer);
      state.timer = null;
      requestGenRef.current++;
    };
  }, []);
  useSyncExternalStore(
    subscribeRefreshLifecycle,
    () => null,
    () => null,
  );

  const subscribeReceiptEvents = useCallback(() => {
    return (
      subscribe?.((event) => {
        if (
          event.type === "receipt.processing" ||
          event.type === "receipt.review-ready" ||
          event.type === "receipt.posted" ||
          event.type === "receipt.failed" ||
          event.type === "receipt.cancelled" ||
          event.type === "stream.reset"
        ) {
          scheduleRefresh();
        }
      }) ?? (() => {})
    );
  }, [scheduleRefresh, subscribe]);
  useSyncExternalStore(
    subscribeReceiptEvents,
    () => null,
    () => null,
  );

  const subscribeConnectionRecovery = useCallback(() => {
    if (isConnected) scheduleRefresh();
    return () => {};
  }, [isConnected, scheduleRefresh]);
  useSyncExternalStore(
    subscribeConnectionRecovery,
    () => null,
    () => null,
  );

  const handleOpen = (id: string) => {
    if (onOpenReceipt) {
      onOpenReceipt(id);
      return;
    }
    const item = receipts.find((r) => r.id === id);
    if (item?.status === "POSTED") {
      const txId = item.transactionId;
      router.push(txId ? `/transactions?highlight=${encodeURIComponent(txId)}` : "/transactions");
      return;
    }
    router.push(`/tools/receipt-ocr/${id}`);
  };

  const handleLoadMore = async () => {
    if (!nextCursor || loadingMore) return;
    const generation = ++requestGenRef.current;
    try {
      setLoadingMore(true);
      const data = await fetchReceipts(activeTab, nextCursor, 20);
      if (generation !== requestGenRef.current) return;
      setReceipts((previous) => {
        const ids = new Set(previous.map((receipt) => receipt.id));
        return [...previous, ...data.filter((receipt) => !ids.has(receipt.id))];
      });
      visibleCount.current += data.length;
      setNextCursor(data.nextCursor ?? null);
      if (data.statusCounts) setStatusCounts(data.statusCounts);
    } catch {
      if (generation === requestGenRef.current) notification.showError(t("receiptOcr.inbox.errors.loadMore"));
    } finally {
      setLoadingMore(false);
    }
  };

  const filteredReceipts = receipts.filter(
    (receipt) => receipt.status !== "CANCELLED" && (activeTab === "ALL" || receipt.status === activeTab),
  );

  const selectReceipt = (id: string, selected: boolean) => {
    setSelectedIds((previous) => {
      const next = new Set(previous);
      if (selected) next.add(id);
      else next.delete(id);
      return next;
    });
  };

  const selectAll = async () => {
    if (selectingAll || isRemoving) return;
    const tab = activeTabRef.current;
    const generation = ++selectionGeneration.current;
    setSelectingAll(true);
    try {
      const firstPage = initialReceipts ? null : await fetchReceipts(tab, null, 100);
      const all = initialReceipts ? [...initialReceipts] : [...(firstPage ?? [])];
      let cursor = firstPage?.nextCursor ?? null;
      // Read each cursor page before committing the selection.
      const seenCursors = new Set<string>();
      while (cursor) {
        if (seenCursors.has(cursor)) throw new Error("Receipt pagination did not advance");
        seenCursors.add(cursor);
        const page = await fetchReceipts(tab, cursor, 100);
        all.push(...page);
        cursor = page.nextCursor ?? null;
        if (generation !== selectionGeneration.current || tab !== activeTabRef.current) return;
      }
      if (generation !== selectionGeneration.current || tab !== activeTabRef.current) return;
      setSelectedIds(
        new Set(
          all
            .filter(
              (item) =>
                item.status !== "POSTED" &&
                item.status !== "CANCELLED" &&
                (tab === "ALL" || item.status === tab),
            )
            .map((item) => item.id),
        ),
      );
    } catch {
      notification.showError(t("receiptOcr.list.selectAllError"));
    } finally {
      setSelectingAll(false);
    }
  };

  const handleRemove = async () => {
    if (!selectedIds.size || isRemoving) return;
    setIsRemoving(true);
    const succeeded: string[] = [];
    const failed: string[] = [];
    for (const id of selectedIds) {
      try {
        await cancelReceipt(id, generateIdempotencyKey());
        succeeded.push(id);
      } catch {
        failed.push(id);
      }
    }
    setReceipts((items) => items.filter((receipt) => !succeeded.includes(receipt.id)));
    setSelectedIds(new Set(failed));
    setRemoveOpen(false);
    if (succeeded.length)
      notification.showSuccess(t("receiptOcr.list.bulkRemoved", { count: succeeded.length }));
    if (failed.length) notification.showError(t("receiptOcr.list.bulkFailed", { count: failed.length }));
    setIsRemoving(false);
    void loadData(activeTabRef.current, true);
  };

  const handleUploadStart = async (
    items: StagedUploadItem[],
    sameReceipt: boolean,
    updateProgress: ProgressUpdater,
  ) => {
    let successes = 0;
    try {
      await uploadSession.executeSessionUpload(items, sameReceipt, updateProgress, () => {
        successes++;
      });
      setUploadOpen(false);
    } catch (error) {
      if (!(error instanceof DOMException && error.name === "AbortError")) {
        notification.showError(t("receiptOcr.upload.errors.upload"));
      }
      throw error;
    } finally {
      if (successes > 0) notification.showSuccess(t("receiptOcr.staging.uploaded", { count: successes }));
      scheduleRefresh();
    }
  };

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

    void fetchReceiptCapabilities()
      .then(setCapabilities)
      .catch(() => {});
    return () => {};
  }, []);
  useSyncExternalStore(
    subscribeCapabilitiesAndBanner,
    () => null,
    () => null,
  );

  const processingCount =
    statusCounts?.PROCESSING ?? receipts.filter((receipt) => receipt.status === "PROCESSING").length;
  const subscribeFallback = useCallback(() => {
    if (initialReceipts || processingCount === 0) return () => {};
    const timer = setInterval(scheduleRefresh, 10000);
    return () => clearInterval(timer);
  }, [initialReceipts, processingCount, scheduleRefresh]);
  useSyncExternalStore(
    subscribeFallback,
    () => null,
    () => null,
  );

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
      ALL: receipts.filter((receipt) => receipt.status !== "CANCELLED").length,
    };
    receipts.forEach((r) => {
      const s = r.status as TabKey;
      if (counts[s] !== undefined) {
        counts[s]++;
      }
    });
    return counts;
  }, [receipts, statusCounts]);

  const selectTab = useCallback(
    (key: TabKey) => {
      if (activeTabRef.current === key) return;
      selectionGeneration.current++;
      setSelectedIds(new Set());
      activeTabRef.current = key;
      requestGenRef.current++;
      setNextCursor(null);
      setError(false);
      setLoading(!initialReceipts);
      setActiveTab(key);
    },
    [initialReceipts],
  );

  const title = t("nav.receiptOcr");
  const uploadLabel = t("receiptOcr.staging.title");
  usePageHeader(
    {
      title,
      stackControlsOnMobile: true,
      controls: (
        <nav
          className="flex min-w-0 scroll-px-1 items-center gap-1 overflow-x-auto rounded-xl bg-[var(--color-bg-subtle)] p-1"
          aria-label={t("receiptOcr.list.filters")}
        >
          {FILTER_TABS.map(({ key, label }) => {
            const count = tabCounts[key];
            const selected = key === activeTab;
            return (
              <Button
                key={key}
                type="button"
                size="sm"
                aria-pressed={selected}
                variant={selected ? "secondary" : "ghost"}
                className="h-11 gap-1 rounded-[9px] px-2 text-xs sm:px-3 sm:text-sm lg:h-9"
                onClick={() => selectTab(key)}
              >
                {t(label)}
                {count > 0 && (
                  <span className="ml-1 text-xs tabular-nums text-[var(--color-text-muted)]">{count}</span>
                )}
              </Button>
            );
          })}
        </nav>
      ),
      actions: (
        <Button
          type="button"
          variant="secondary"
          aria-label={uploadLabel}
          aria-expanded={uploadOpen}
          aria-controls={uploadPanelId}
          className="w-10 !border-[var(--color-primary-200)] !px-0 !text-[var(--color-primary-800)] hover:!bg-[var(--color-primary-50)] lg:w-auto lg:!px-4"
          leftIcon={<Plus aria-hidden="true" className="size-4" />}
          onClick={() => setUploadOpen((open) => !open)}
        >
          <span className="hidden lg:inline">{uploadLabel}</span>
        </Button>
      ),
    },
    [activeTab, selectTab, t, tabCounts, title, uploadLabel, uploadOpen, uploadPanelId],
  );

  return (
    <ProtectedShell title={title} hideContentHeader>
      <div className="mx-auto w-full max-w-7xl min-w-0 space-y-4">
        <div className="hidden lg:block">
          <Breadcrumb
            items={receiptOcrBreadcrumb("list", {
              tools: t("navGroups.tools"),
              receiptOcr: title,
              detail: t("receiptOcr.detail.title"),
            })}
          />
        </div>

        <div id={uploadPanelId} hidden={!uploadOpen}>
          <UploadStagingQueue
            onUploadStart={handleUploadStart}
            onCancelUpload={uploadSession.cancelUpload}
            capabilities={capabilities}
          />
        </div>
        {isJpMode && !jpBannerDismissed && (
          <div className="flex items-center gap-2 rounded-xl bg-[var(--color-surface-muted)] pl-3 text-xs text-[var(--color-text-muted)]">
            <span className="grow py-2">{t("receiptOcr.capabilities.jpOnlyBanner")}</span>
            <Button
              type="button"
              variant="ghost"
              size="lg"
              className="w-11 !px-0"
              onClick={handleDismissJpBanner}
              aria-label={t("receiptOcr.capabilities.dismissBanner")}
            >
              <X aria-hidden="true" className="size-4" />
            </Button>
          </div>
        )}

        <section className="min-w-0 space-y-3">
          {processingCount > 0 && activeTab !== "PROCESSING" && (
            <div className="flex flex-wrap items-center justify-between gap-2 rounded-xl bg-[var(--color-surface-muted)] px-3 text-sm">
              <span role="status">{t("receiptOcr.list.processingCount", { count: processingCount })}</span>
              <Button type="button" variant="ghost" onClick={() => selectTab("PROCESSING")}>
                {t("receiptOcr.list.processing")}
              </Button>
            </div>
          )}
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
          {!loading && !error && filteredReceipts.length > 0 && (
            <div className="flex min-w-0 flex-wrap items-center gap-2 rounded-xl bg-[var(--color-surface-muted)] px-3 py-2">
              {selectedIds.size > 0 && (
                <>
                  <Button
                    type="button"
                    variant="ghost"
                    className="w-10 !px-0"
                    aria-label={t("receiptOcr.list.clearSelection")}
                    disabled={isRemoving || selectingAll}
                    onClick={() => setSelectedIds(new Set())}
                  >
                    <X aria-hidden="true" className="size-4" />
                  </Button>
                  <span role="status" className="text-sm font-semibold">
                    {t("receiptOcr.list.selectedCount", { count: selectedIds.size })}
                  </span>
                </>
              )}
              <Button
                type="button"
                variant="ghost"
                disabled={isRemoving || selectingAll}
                loading={selectingAll}
                onClick={() => void selectAll()}
              >
                {t("receiptOcr.list.selectAll")}
              </Button>
              {selectedIds.size > 0 && (
                <Button
                  type="button"
                  variant="ghost"
                  className="ml-auto !text-[var(--color-error-700)]"
                  leftIcon={<Trash2 aria-hidden="true" className="size-4" />}
                  disabled={isRemoving || selectingAll}
                  onClick={() => setRemoveOpen(true)}
                >
                  {t("receiptOcr.list.removeSelected")}
                </Button>
              )}
            </div>
          )}
          {loading ? (
            <Surface className="p-6">
              <LoadingState label={t("receiptOcr.inbox.loading")} />
            </Surface>
          ) : error ? (
            <ErrorState
              title={t("receiptOcr.inbox.errors.load")}
              action={
                <Button type="button" variant="secondary" onClick={() => void loadData(activeTab)}>
                  {t("common.retry")}
                </Button>
              }
            />
          ) : filteredReceipts.length === 0 ? (
            <Surface className="p-4 sm:p-8">
              <EmptyState
                title={t("receiptOcr.list.emptyTitle")}
                action={
                  (activeTab === "ALL" || activeTab === "REVIEW_READY") && !uploadOpen ? (
                    <Button type="button" onClick={() => setUploadOpen(true)}>
                      {uploadLabel}
                    </Button>
                  ) : undefined
                }
                description={t(
                  activeTab === "REVIEW_READY"
                    ? "receiptOcr.list.emptyReview"
                    : activeTab === "ALL"
                      ? "receiptOcr.list.emptyAll"
                      : "receiptOcr.list.emptyFilter",
                )}
              />
            </Surface>
          ) : (
            <Surface>
              <ul className="divide-y divide-[var(--color-border-subtle)]">
                {filteredReceipts.map((receipt) => (
                  <ReceiptListItemCard
                    key={receipt.id}
                    receipt={receipt}
                    onOpen={handleOpen}
                    selected={selectedIds.has(receipt.id)}
                    onSelect={selectReceipt}
                  />
                ))}
              </ul>
            </Surface>
          )}
          {!loading && !error && nextCursor && (
            <div className="flex justify-center">
              <Button
                type="button"
                variant="secondary"
                size="lg"
                onClick={handleLoadMore}
                loading={loadingMore}
              >
                {t("receiptOcr.inbox.loadMore")}
              </Button>
            </div>
          )}
        </section>

        {removeOpen && (
          <RemoveReceiptDialog
            count={selectedIds.size}
            busy={isRemoving}
            onClose={() => setRemoveOpen(false)}
            onConfirm={handleRemove}
          />
        )}
      </div>
    </ProtectedShell>
  );
}
