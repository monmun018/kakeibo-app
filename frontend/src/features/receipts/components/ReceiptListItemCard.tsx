"use client";

import React from "react";
import type { ReceiptSummary, ReceiptStatus } from "../model";

export interface ReceiptListItemCardProps {
  receipt: ReceiptSummary | any;
  onOpen?: (id: string) => void;
  onRetry?: (id: string) => void;
}

export function getStatusLabel(status: ReceiptStatus | string): string {
  switch (status) {
    case "REVIEW_READY":
      return "Sẵn sàng kiểm tra";
    case "PROCESSING":
      return "Đang đọc";
    case "UPLOADING":
      return "Đã nhận";
    case "POSTED":
      return "Đã ghi";
    case "FAILED":
      return "Có lỗi";
    case "CANCELLED":
      return "Đã hủy";
    default:
      return status;
  }
}

export function getCtaText(status: ReceiptStatus | string): string {
  switch (status) {
    case "REVIEW_READY":
      return "Kiểm tra ngay";
    case "POSTED":
      return "Xem giao dịch";
    case "FAILED":
      return "Thử lại";
    case "PROCESSING":
    case "UPLOADING":
      return "Đang xử lý";
    default:
      return "Xem chi tiết";
  }
}

export function ReceiptListItemCard({ receipt, onOpen, onRetry }: ReceiptListItemCardProps) {
  const [imageError, setImageError] = React.useState(false);
  const status = receipt.status || receipt.receiptStatus;
  const cta = getCtaText(status);
  const statusLabel = getStatusLabel(status);

  const displayTitle = receipt.merchantName || receipt.fileName || "Hóa đơn không tên";
  const currencyText = receipt.currency || "";
  const displayAmount = receipt.totalAmount
    ? `${Number(receipt.totalAmount).toLocaleString()}${currencyText ? " " + currencyText : ""}`
    : null;
  const displayDate = receipt.transactionDate || "Chưa rõ ngày mua";

  return (
    <div
      data-testid={`receipt-card-${receipt.id}`}
      className="flex flex-col sm:flex-row items-start sm:items-center justify-between p-3 sm:p-4 rounded-xl border border-[var(--color-border-subtle)] bg-[var(--color-surface)] hover:border-[var(--color-border-hover)] transition-colors gap-3"
    >
      <div className="flex items-center gap-3 min-w-0">
        <div className="w-12 h-12 rounded-lg bg-[var(--color-surface-subtle)] flex items-center justify-center overflow-hidden flex-shrink-0 border border-[var(--color-border-subtle)]">
          {receipt.thumbnailUrl && !imageError ? (
            // eslint-disable-next-line @next/next/no-img-element
            <img
              src={receipt.thumbnailUrl}
              alt={displayTitle}
              onError={() => setImageError(true)}
              className="w-full h-full object-cover"
            />
          ) : (
            <svg
              className="w-6 h-6 text-[var(--color-text-muted)]"
              fill="none"
              stroke="currentColor"
              viewBox="0 0 24 24"
            >
              <path
                strokeLinecap="round"
                strokeLinejoin="round"
                strokeWidth={1.5}
                d="M9 12h6m-6 4h6m2 5H7a2 2 0 01-2-2V5a2 2 0 012-2h5.586a1 1 0 01.707.293l5.414 5.414a1 1 0 01.293.707V19a2 2 0 01-2 2z"
              />
            </svg>
          )}
        </div>
        <div className="min-w-0">
          <div className="flex items-center gap-2 flex-wrap">
            <h4 className="text-sm font-medium text-[var(--color-text-primary)] truncate max-w-xs sm:max-w-md">
              {displayTitle}
            </h4>
            <span className="inline-flex items-center px-2 py-0.5 rounded text-xs font-medium bg-[var(--color-surface-subtle)] text-[var(--color-text-secondary)] border border-[var(--color-border-subtle)]">
              {statusLabel}
            </span>
          </div>
          <div className="flex items-center gap-3 mt-1 text-xs text-[var(--color-text-muted)]">
            <span className={receipt.transactionDate ? "" : "italic text-[var(--color-text-muted)]"}>
              {displayDate}
            </span>
            {receipt.itemCount ? <span>{receipt.itemCount} mặt hàng</span> : null}
          </div>
        </div>
      </div>

      <div className="flex items-center justify-between sm:justify-end w-full sm:w-auto gap-4 self-stretch sm:self-center">
        <div className="text-left sm:text-right">
          {displayAmount ? (
            <span className="text-sm font-semibold text-[var(--color-text-primary)] tabular-nums">
              {displayAmount}
            </span>
          ) : (
            <span className="text-xs text-[var(--color-text-muted)] italic">
              Chưa rõ số tiền
            </span>
          )}
        </div>
        <div>
          {status === "FAILED" ? (
            <button
              type="button"
              onClick={() => onRetry?.(receipt.id)}
              className="inline-flex items-center justify-center px-3 py-1.5 rounded-lg text-sm font-medium bg-[var(--color-surface-subtle)] hover:bg-[var(--color-surface-hover)] text-[var(--color-text-primary)] border border-[var(--color-border-subtle)] transition-colors min-h-[44px] min-w-[44px]"
            >
              {cta}
            </button>
          ) : (
            <button
              type="button"
              onClick={() => onOpen?.(receipt.id)}
              className="inline-flex items-center justify-center px-3 py-1.5 rounded-lg text-sm font-medium bg-[var(--color-primary)] hover:bg-[var(--color-primary-hover)] text-[var(--color-primary-contrast)] shadow-sm transition-colors min-h-[44px] min-w-[44px]"
            >
              {cta}
            </button>
          )}
        </div>
      </div>
    </div>
  );
}
