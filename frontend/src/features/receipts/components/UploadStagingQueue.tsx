"use client";

import React, { useState, useRef, useCallback } from "react";
import type { UploadAssetDeclaration } from "../model";

export interface StagedUploadItem {
  id: string;
  file: File;
  status: "staged" | "uploading" | "completed" | "failed" | "cancelled";
  progressPercent: number;
  loadedBytes: number;
  totalBytes: number;
  errorMessage?: string;
  previewUrl?: string;
}

export type ProgressUpdater = (id: string, progress: Partial<StagedUploadItem>) => void;

export interface UploadStagingQueueProps {
  onUploadStart?: (
    items: StagedUploadItem[],
    sameReceipt: boolean,
    updateProgress: ProgressUpdater,
  ) => Promise<void> | void;
  onCancelUpload?: () => void;
  onUploadComplete?: (receiptId: string) => void;
  disabled?: boolean;
  compact?: boolean;
}

export function UploadStagingQueue({
  onUploadStart,
  onCancelUpload,
  disabled = false,
  compact = false,
}: UploadStagingQueueProps) {
  const [items, setItems] = useState<StagedUploadItem[]>([]);
  const [sameReceipt, setSameReceipt] = useState(false);
  const [isDragging, setIsDragging] = useState(false);
  const [isSubmitting, setIsSubmitting] = useState(false);
  const fileInputRef = useRef<HTMLInputElement>(null);

  const MAX_FILE_SIZE_BYTES = 10 * 1024 * 1024; // 10 MiB

  const addFiles = useCallback((files: FileList | File[]) => {
    const newItems: StagedUploadItem[] = Array.from(files).map((file) => {
      let isInvalid = false;
      let errorMsg: string | undefined;

      const isImage = file.type.startsWith("image/");
      const isPdf = file.type === "application/pdf" || file.name.toLowerCase().endsWith(".pdf");

      if (!isImage && !isPdf) {
        isInvalid = true;
        errorMsg = "Định dạng không hỗ trợ. Chỉ nhận ảnh hoặc PDF.";
      } else if (file.size > MAX_FILE_SIZE_BYTES) {
        isInvalid = true;
        errorMsg = "Kích thước tệp vượt quá 10 MiB.";
      }

      const previewUrl = isImage ? URL.createObjectURL(file) : undefined;

      return {
        id: `upload-${Date.now()}-${Math.random().toString(36).slice(2, 7)}`,
        file,
        status: isInvalid ? ("failed" as const) : ("staged" as const),
        progressPercent: 0,
        loadedBytes: 0,
        totalBytes: file.size,
        errorMessage: errorMsg,
        previewUrl,
      };
    });
    setItems((prev) => [...prev, ...newItems]);
  }, []);

  const handleFileChange = (e: React.ChangeEvent<HTMLInputElement>) => {
    if (e.target.files && e.target.files.length > 0) {
      addFiles(e.target.files);
      e.target.value = "";
    }
  };

  const handleDrop = (e: React.DragEvent) => {
    e.preventDefault();
    setIsDragging(false);
    if (e.dataTransfer.files && e.dataTransfer.files.length > 0) {
      addFiles(e.dataTransfer.files);
    }
  };

  const removeItem = (id: string) => {
    setItems((prev) => {
      const target = prev.find((item) => item.id === id);
      if (target?.previewUrl) {
        URL.revokeObjectURL(target.previewUrl);
      }
      return prev.filter((item) => item.id !== id);
    });
  };

  const clearAllItems = () => {
    setItems((prev) => {
      prev.forEach((item) => {
        if (item.previewUrl) URL.revokeObjectURL(item.previewUrl);
      });
      return [];
    });
  };

  const moveItem = (index: number, direction: "up" | "down") => {
    setItems((prev) => {
      const targetIndex = direction === "up" ? index - 1 : index + 1;
      if (targetIndex < 0 || targetIndex >= prev.length) return prev;
      const copy = [...prev];
      const temp = copy[index];
      copy[index] = copy[targetIndex];
      copy[targetIndex] = temp;
      return copy;
    });
  };

  const retryAllFailed = () => {
    setItems((prev) =>
      prev.map((i) =>
        (i.status === "failed" || i.status === "cancelled") && i.file.size <= MAX_FILE_SIZE_BYTES
          ? { ...i, status: "staged", progressPercent: 0, errorMessage: undefined }
          : i,
      ),
    );
  };

  const handleStartUpload = async () => {
    const staged = items.filter((i) => i.status === "staged");
    if (staged.length === 0 || isSubmitting) return;

    setIsSubmitting(true);
    setItems((prev) =>
      prev.map((i) => (i.status === "staged" ? { ...i, status: "uploading", progressPercent: 10 } : i)),
    );

    const updateProgress: ProgressUpdater = (id, update) => {
      setItems((prev) => prev.map((item) => (item.id === id ? { ...item, ...update } : item)));
    };

    try {
      if (onUploadStart) {
        await onUploadStart(items, sameReceipt, updateProgress);
      }
      // When completely successful, remove completed items
      setItems((prev) => prev.filter((i) => i.status !== "completed"));
    } catch (err: any) {
      const isAbort = err?.name === "AbortError";
      setItems((prev) =>
        prev
          .filter((i) => (sameReceipt ? true : i.status !== "completed"))
          .map((i) =>
            i.status === "uploading"
              ? {
                  ...i,
                  status: isAbort ? ("cancelled" as const) : ("failed" as const),
                  errorMessage: isAbort ? "Đã hủy tải lên" : err?.message || "Tải lên thất bại",
                }
              : i,
          ),
      );
    } finally {
      setIsSubmitting(false);
    }
  };

  const stagedCount = items.filter((i) => i.status === "staged").length;
  const failedCount = items.filter((i) => i.status === "failed").length;
  const activeCount = items.filter((i) => i.status === "uploading").length;

  if (compact && items.length === 0) {
    return (
      <div className="rounded-xl border border-[var(--color-border-subtle)] bg-[var(--color-surface)] px-4 py-3 shadow-sm">
        <input
          ref={fileInputRef}
          type="file"
          multiple
          accept="image/*,application/pdf"
          onChange={handleFileChange}
          className="hidden"
          disabled={disabled}
        />
        <div
          role="button"
          tabIndex={0}
          aria-label="Kéo thả hoặc nhấn để chọn tệp hóa đơn tải lên"
          onKeyDown={(e) => {
            if (e.key === "Enter" || e.key === " ") {
              e.preventDefault();
              fileInputRef.current?.click();
            }
          }}
          onDragOver={(e) => {
            e.preventDefault();
            setIsDragging(true);
          }}
          onDragLeave={() => setIsDragging(false)}
          onDrop={handleDrop}
          onClick={() => fileInputRef.current?.click()}
          className={`flex items-center justify-between gap-4 p-2.5 rounded-lg border border-dashed transition-colors cursor-pointer ${
            isDragging
              ? "border-[var(--color-primary)] bg-[var(--color-surface-hover)]"
              : "border-[var(--color-border-subtle)] hover:border-[var(--color-border-hover)] bg-[var(--color-surface-subtle)]"
          }`}
        >
          <div className="flex items-center gap-3">
            <div className="p-2 rounded-lg bg-[var(--color-primary)]/10 text-[var(--color-primary)]">
              <svg className="h-5 w-5" fill="none" stroke="currentColor" viewBox="0 0 24 24">
                <path
                  strokeLinecap="round"
                  strokeLinejoin="round"
                  strokeWidth={2}
                  d="M4 16v1a3 3 0 003 3h10a3 3 0 003-3v-1m-4-8l-4-4m0 0L8 8m4-4v12"
                />
              </svg>
            </div>
            <div>
              <p className="text-sm font-medium text-[var(--color-text-primary)]">
                Tải lên hóa đơn mới
              </p>
              <p className="text-xs text-[var(--color-text-muted)]">
                Kéo thả hoặc nhấn để chọn ảnh/PDF (tối đa 10 MiB)
              </p>
            </div>
          </div>
          <button
            type="button"
            className="px-3 py-1.5 rounded-lg text-sm font-medium bg-[var(--color-primary)] text-[var(--color-primary-contrast)] hover:bg-[var(--color-primary-hover)] transition-colors min-h-[44px] shrink-0"
          >
            Chọn tệp
          </button>
        </div>
      </div>
    );
  }

  return (
    <div className="rounded-xl border border-[var(--color-border-subtle)] bg-[var(--color-surface)] p-4 shadow-sm">
      <div
        role="button"
        tabIndex={0}
        aria-label="Kéo thả hoặc nhấn để chọn tệp hóa đơn tải lên"
        onKeyDown={(e) => {
          if (e.key === "Enter" || e.key === " ") {
            e.preventDefault();
            fileInputRef.current?.click();
          }
        }}
        onDragOver={(e) => {
          e.preventDefault();
          setIsDragging(true);
        }}
        onDragLeave={() => setIsDragging(false)}
        onDrop={handleDrop}
        className={`border-2 border-dashed rounded-lg p-6 text-center transition-colors cursor-pointer focus:outline-none focus:ring-2 focus:ring-[var(--color-primary)] ${
          isDragging
            ? "border-[var(--color-primary)] bg-[var(--color-surface-hover)]"
            : "border-[var(--color-border-subtle)] hover:border-[var(--color-border-hover)] bg-[var(--color-surface-subtle)]"
        }`}
        onClick={() => fileInputRef.current?.click()}
      >
        <input
          ref={fileInputRef}
          type="file"
          multiple
          accept="image/*,application/pdf"
          onChange={handleFileChange}
          className="hidden"
          disabled={disabled}
        />
        <svg
          className="mx-auto h-10 w-10 text-[var(--color-text-muted)]"
          fill="none"
          stroke="currentColor"
          viewBox="0 0 24 24"
        >
          <path
            strokeLinecap="round"
            strokeLinejoin="round"
            strokeWidth={1.5}
            d="M4 16v1a3 3 0 003 3h10a3 3 0 003-3v-1m-4-8l-4-4m0 0L8 8m4-4v12"
          />
        </svg>
        <p className="mt-2 text-sm font-medium text-[var(--color-text-primary)]">
          Kéo thả hoặc chọn ảnh/PDF hóa đơn
        </p>
        <p className="mt-1 text-xs text-[var(--color-text-muted)]">
          Hỗ trợ JPG, PNG, WEBP, PDF (tối đa 10 MiB/file)
        </p>
      </div>

      {items.length > 0 && (
        <div className="mt-4 space-y-3">
          <div className="flex flex-col sm:flex-row items-start sm:items-center justify-between gap-3 pt-2 border-t border-[var(--color-border-subtle)]">
            <label className="flex items-center gap-2 cursor-pointer text-sm text-[var(--color-text-primary)]">
              <input
                type="checkbox"
                checked={sameReceipt}
                onChange={(e) => setSameReceipt(e.target.checked)}
                className="rounded border-[var(--color-border-subtle)] text-[var(--color-primary)] focus:ring-[var(--color-primary)]"
              />
              <span>Cùng một hóa đơn (gộp nhiều trang/ảnh)</span>
            </label>
            <div className="flex items-center gap-2 w-full sm:w-auto">
              {isSubmitting && onCancelUpload && (
                <button
                  type="button"
                  onClick={onCancelUpload}
                  className="px-3 py-1.5 rounded-lg text-sm font-medium text-rose-600 hover:bg-rose-500/10 border border-rose-300 transition-colors min-h-[44px]"
                >
                  Hủy tải lên
                </button>
              )}
              {failedCount > 0 && !isSubmitting && (
                <button
                  type="button"
                  onClick={retryAllFailed}
                  disabled={isSubmitting}
                  className="px-3 py-1.5 rounded-lg text-sm text-[var(--color-primary)] hover:bg-[var(--color-surface-hover)] border border-[var(--color-primary)]/30 transition-colors min-h-[44px]"
                >
                  Thử lại lỗi ({failedCount})
                </button>
              )}
              <button
                type="button"
                onClick={clearAllItems}
                disabled={isSubmitting}
                className="px-3 py-1.5 rounded-lg text-sm text-[var(--color-text-secondary)] hover:bg-[var(--color-surface-hover)] border border-[var(--color-border-subtle)] transition-colors min-h-[44px]"
              >
                Xóa hàng đợi
              </button>
              <button
                type="button"
                onClick={handleStartUpload}
                disabled={stagedCount === 0 || disabled || isSubmitting}
                className="flex-1 sm:flex-initial px-4 py-1.5 rounded-lg text-sm font-medium bg-[var(--color-primary)] hover:bg-[var(--color-primary-hover)] text-[var(--color-primary-contrast)] disabled:opacity-50 transition-colors min-h-[44px]"
              >
                {isSubmitting ? "Đang xử lý..." : `Đọc hóa đơn (${stagedCount})`}
              </button>
            </div>
          </div>

          <div className="space-y-2 max-h-60 overflow-y-auto">
            {items.map((item, idx) => (
              <div
                key={item.id}
                className="flex items-center justify-between p-2.5 rounded-lg bg-[var(--color-surface-subtle)] border border-[var(--color-border-subtle)] text-sm"
              >
                {sameReceipt && items.length > 1 && (
                  <div className="flex flex-col gap-0.5 mr-2 shrink-0">
                    <button
                      type="button"
                      onClick={() => moveItem(idx, "up")}
                      disabled={idx === 0 || isSubmitting}
                      className="p-1 rounded text-[11px] text-slate-500 hover:text-slate-900 hover:bg-slate-200 disabled:opacity-20 transition-colors"
                      title="Di chuyển lên"
                      aria-label="Di chuyển lên"
                    >
                      ▲
                    </button>
                    <button
                      type="button"
                      onClick={() => moveItem(idx, "down")}
                      disabled={idx === items.length - 1 || isSubmitting}
                      className="p-1 rounded text-[11px] text-slate-500 hover:text-slate-900 hover:bg-slate-200 disabled:opacity-20 transition-colors"
                      title="Di chuyển xuống"
                      aria-label="Di chuyển xuống"
                    >
                      ▼
                    </button>
                  </div>
                )}

                {item.previewUrl ? (
                  // eslint-disable-next-line @next/next/no-img-element
                  <img
                    src={item.previewUrl}
                    alt={item.file.name}
                    className="h-10 w-10 object-cover rounded border border-[var(--color-border-subtle)] shrink-0 mr-3"
                  />
                ) : (
                  <div className="h-10 w-10 rounded bg-[var(--color-surface)] border border-[var(--color-border-subtle)] flex items-center justify-center text-[10px] font-bold text-slate-500 shrink-0 mr-3">
                    PDF
                  </div>
                )}

                <div className="min-w-0 flex-1 mr-3">
                  <div className="flex items-center justify-between mb-1">
                    <div className="flex items-center gap-1.5 min-w-0">
                      {sameReceipt && (
                        <span className="text-[10px] font-semibold px-1.5 py-0.5 rounded bg-slate-200 text-slate-700 shrink-0">
                          Trang {idx + 1}
                        </span>
                      )}
                      <span className="font-medium text-[var(--color-text-primary)] truncate">
                        {item.file.name}
                      </span>
                    </div>
                    <span className="text-xs text-[var(--color-text-muted)] ml-2 shrink-0">
                      {(item.file.size / 1024).toFixed(0)} KB
                    </span>
                  </div>
                  {item.status === "uploading" && (
                    <div className="mt-1 space-y-1">
                      <div className="flex items-center justify-between text-[11px] text-[var(--color-text-secondary)]">
                        <span>
                          {item.progressPercent >= 100
                            ? "Đang hoàn tất lưu trữ..."
                            : item.loadedBytes > 0 && item.totalBytes > 0
                              ? `${(item.loadedBytes / 1024).toFixed(0)} / ${(item.totalBytes / 1024).toFixed(0)} KB`
                              : "Đang tải lên..."}
                        </span>
                        <span className="font-medium">{item.progressPercent}%</span>
                      </div>
                      <div className="w-full bg-[var(--color-surface)] rounded-full h-1.5 overflow-hidden border border-[var(--color-border-subtle)]">
                        <div
                          className="bg-[var(--color-primary)] h-1.5 rounded-full transition-all duration-300"
                          style={{ width: `${item.progressPercent}%` }}
                        />
                      </div>
                    </div>
                  )}
                  {item.status === "failed" && item.errorMessage && (
                    <p className="text-xs text-rose-600 mt-1">{item.errorMessage}</p>
                  )}
                </div>
                <div className="flex items-center gap-1">
                  {item.status === "failed" && (
                    <button
                      type="button"
                      onClick={() => {
                        setItems((prev) =>
                          prev.map((i) =>
                            i.id === item.id && i.file.size <= MAX_FILE_SIZE_BYTES
                              ? { ...i, status: "staged", progressPercent: 0, errorMessage: undefined }
                              : i,
                          ),
                        );
                      }}
                      className="text-xs text-[var(--color-primary)] hover:underline font-medium p-1 min-h-[44px] min-w-[44px] flex items-center justify-center"
                    >
                      Thử lại
                    </button>
                  )}
                  {(item.status === "staged" || item.status === "failed") && (
                    <button
                      type="button"
                      onClick={() => removeItem(item.id)}
                      className="text-[var(--color-text-muted)] hover:text-[var(--color-text-primary)] p-1 rounded min-w-[44px] min-h-[44px] flex items-center justify-center"
                      aria-label="Xóa file"
                    >
                      ✕
                    </button>
                  )}
                </div>
              </div>
            ))}
          </div>
        </div>
      )}
    </div>
  );
}
