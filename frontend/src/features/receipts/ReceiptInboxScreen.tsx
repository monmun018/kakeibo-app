"use client";

import React, { useCallback, useEffect, useMemo, useState } from "react";
import { useRouter } from "next/navigation";
import { Breadcrumb } from "../../components/breadcrumb";
import { useI18n } from "../../components/i18n-provider";
import { useNotification } from "../../components/notification-provider";
import { ProtectedShell } from "../../components/protected-shell";
import { EmptyState, ErrorState, LoadingState } from "../../components/ui/empty-state";
import { Surface } from "../../components/ui/surface";
import { receiptOcrBreadcrumb } from "../../lib/route-context";
import { fetchReceipts } from "./api";
import type { ReceiptFilter, ReceiptSummary } from "./model";
import { ReceiptListItemCard } from "./components/ReceiptListItemCard";
import { UploadStagingQueue, StagedUploadItem } from "./components/UploadStagingQueue";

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
    return useNotification();
  } catch {
    return {
      showNotification: () => {},
      showError: () => {},
      showSuccess: () => {},
    };
  }
}

export function ReceiptInboxScreen({ initialReceipts, onOpenReceipt }: ReceiptInboxScreenProps) {
  const router = useRouter();
  const { t } = useSafeI18n();
  const notification = useSafeNotification();

  const [activeTab, setActiveTab] = useState<TabKey>("REVIEW_READY");
  const [receipts, setReceipts] = useState<any[]>(initialReceipts ?? []);
  const [loading, setLoading] = useState<boolean>(!initialReceipts);
  const [error, setError] = useState<string>("");

  const loadData = useCallback(
    async (tab: TabKey) => {
      if (initialReceipts) return;
      try {
        setLoading(true);
        setError("");
        const filterParam = (tab === "ALL" ? "ALL" : tab) as ReceiptFilter;
        const data = await fetchReceipts(filterParam);
        setReceipts(data);
      } catch (err: any) {
        setError(err?.message || "Không thể tải danh sách hóa đơn");
      } finally {
        setLoading(false);
      }
    },
    [initialReceipts],
  );

  useEffect(() => {
    if (!initialReceipts) {
      void loadData(activeTab);
    }
  }, [activeTab, loadData, initialReceipts]);

  const handleOpen = (id: string) => {
    if (onOpenReceipt) {
      onOpenReceipt(id);
    } else {
      router.push(`/tools/receipt-ocr/${id}`);
    }
  };

  const filteredReceipts = useMemo(() => {
    if (initialReceipts) {
      if (activeTab === "ALL") return receipts;
      return receipts.filter((r) => (r.status || r.receiptStatus) === activeTab);
    }
    return receipts;
  }, [receipts, activeTab, initialReceipts]);

  const handleUploadStart = (items: StagedUploadItem[], sameReceipt: boolean) => {
    // Staged items ready for processing
  };

  const breadcrumbLabels = useMemo(
    () => ({
      tools: t("nav.tools") || "Công cụ",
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
            </h1>
            <p className="mt-1 text-sm text-[var(--color-text-muted)]">
              Tiếp nhận, kiểm tra và chuyển hóa đơn thành giao dịch chi tiêu
            </p>
          </div>
        </div>

        {/* Sticky upload queue section */}
        <UploadStagingQueue onUploadStart={handleUploadStart} />

        {/* Filter navigation */}
        <div className="border-b border-[var(--color-border-subtle)]">
          <nav className="flex space-x-2 sm:space-x-4 overflow-x-auto pb-px" aria-label="Bộ lọc trạng thái">
            {FILTER_TABS.map((tab) => {
              const isActive = activeTab === tab.key;
              return (
                <button
                  key={tab.key}
                  type="button"
                  onClick={() => setActiveTab(tab.key)}
                  className={`px-3 py-2 text-sm whitespace-nowrap border-b-2 transition-colors min-h-[44px] ${
                    isActive
                      ? "border-[var(--color-primary)] text-[var(--color-primary)] font-semibold"
                      : "border-transparent text-[var(--color-text-secondary)] hover:text-[var(--color-text-primary)] hover:border-[var(--color-border-hover)]"
                  }`}
                >
                  {tab.label}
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
          <div className="space-y-3">
            {filteredReceipts.map((receipt) => (
              <ReceiptListItemCard
                key={receipt.id}
                receipt={receipt}
                onOpen={handleOpen}
                onRetry={() => void loadData(activeTab)}
              />
            ))}
          </div>
        )}
      </div>
    </ProtectedShell>
  );
}
