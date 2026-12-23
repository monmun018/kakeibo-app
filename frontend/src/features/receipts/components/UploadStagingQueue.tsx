"use client";

import { ArrowDown, ArrowUp, Camera, CheckCircle2, FileText, RotateCcw, Upload, X } from "lucide-react";
import { useCallback, useRef, useState, useSyncExternalStore, type ChangeEvent, type DragEvent } from "react";
import { useI18n } from "../../../components/i18n-provider";
import { Button } from "../../../components/ui/button";
import { Surface } from "../../../components/ui/surface";
import type { ReceiptUploadErrorCode } from "../api";
import type { ReceiptCapabilities } from "../model";

export type UploadItemStage =
  | "staged"
  | "preparing"
  | "uploading"
  | "confirming"
  | "completed"
  | "failed"
  | "cancelled";

export interface StagedUploadItem {
  id: string;
  file: File;
  status: "staged" | "uploading" | "completed" | "failed" | "cancelled";
  stage?: UploadItemStage;
  progressPercent: number;
  loadedBytes: number;
  totalBytes: number;
  optimizedBytes?: number;
  errorCode?: ReceiptUploadErrorCode;
  errorMessage?: string;
  previewUrl?: string;
  invalid?: boolean;
}

export type ProgressUpdater = (id: string, progress: Partial<StagedUploadItem>) => void;

interface UploadStagingQueueProps {
  onUploadStart?: (
    items: StagedUploadItem[],
    sameReceipt: boolean,
    updateProgress: ProgressUpdater,
  ) => Promise<void> | void;
  onCancelUpload?: () => void;
  disabled?: boolean;
  capabilities?: ReceiptCapabilities | null;
}

const mimeLabels: Record<string, string> = {
  "image/jpeg": "JPG",
  "image/png": "PNG",
  "image/webp": "WebP",
  "image/heic": "HEIC",
  "image/heif": "HEIF",
  "application/pdf": "PDF",
};

export function UploadStagingQueue({
  onUploadStart,
  onCancelUpload,
  disabled = false,
  capabilities,
}: UploadStagingQueueProps) {
  const { t, lang } = useI18n();
  const [items, setItems] = useState<StagedUploadItem[]>([]);
  const [combine, setCombine] = useState(false);
  const [dragging, setDragging] = useState(false);
  const [uploading, setUploading] = useState(false);
  const [cancelling, setCancelling] = useState(false);
  const fileInput = useRef<HTMLInputElement>(null);
  const cameraInput = useRef<HTMLInputElement>(null);
  const previews = useRef(new Map<string, string>());

  const subscribePreviews = useCallback(() => {
    const urls = previews.current;
    return () => {
      for (const url of urls.values()) URL.revokeObjectURL(url);
      urls.clear();
    };
  }, []);
  useSyncExternalStore(
    subscribePreviews,
    () => null,
    () => null,
  );

  const accepted = capabilities?.supportedMimeTypes ?? Object.keys(mimeLabels);
  const limit = capabilities?.maxFileBytes ?? 10 * 1024 * 1024;
  const maxPages = capabilities?.maxPagesPerReceipt ?? 1;
  const formatSize = (bytes: number) =>
    new Intl.NumberFormat(lang, {
      style: "unit",
      unit: "megabyte",
      maximumFractionDigits: 1,
    }).format(bytes / 1024 / 1024);
  const size = formatSize(limit);
  const blocked = uploading || disabled;
  const staged = items.filter((item) => item.status === "staged");
  const validItems = items.filter((item) => !item.invalid);
  const retryable = validItems.filter((item) => item.status === "failed" || item.status === "cancelled");
  const canCombine = maxPages > 1 && validItems.length > 1 && validItems.length <= maxPages;
  const sameReceipt = combine && canCombine;

  const resetCompletedItems = (list: StagedUploadItem[]) =>
    list.map((item) =>
      item.status === "completed"
        ? {
            ...item,
            status: "staged" as const,
            stage: "staged" as const,
            progressPercent: 0,
            loadedBytes: 0,
            errorCode: undefined,
            errorMessage: undefined,
          }
        : item,
    );

  const release = (id: string) => {
    const url = previews.current.get(id);
    if (url) URL.revokeObjectURL(url);
    previews.current.delete(id);
  };

  const addFiles = (files: FileList | File[]) => {
    if (blocked) return;
    const added = Array.from(files).map((file): StagedUploadItem => {
      const id = crypto.randomUUID?.() ?? `upload-${Date.now()}-${Math.random()}`;
      const errorMessage = !accepted.includes(file.type)
        ? t("receiptOcr.staging.formatError")
        : file.size > limit
          ? t("receiptOcr.staging.sizeError", { size })
          : undefined;
      const previewUrl =
        !errorMessage && file.type.startsWith("image/") ? URL.createObjectURL(file) : undefined;
      if (previewUrl) previews.current.set(id, previewUrl);
      return {
        id,
        file,
        previewUrl,
        errorMessage,
        invalid: Boolean(errorMessage),
        status: errorMessage ? "failed" : "staged",
        progressPercent: 0,
        loadedBytes: 0,
        totalBytes: file.size,
      };
    });
    setItems((previous) => [...resetCompletedItems(previous), ...added]);
  };

  const handleFiles = (event: ChangeEvent<HTMLInputElement>) => {
    if (event.target.files) addFiles(event.target.files);
    event.target.value = "";
  };

  const handleDrop = (event: DragEvent) => {
    event.preventDefault();
    setDragging(false);
    addFiles(event.dataTransfer.files);
  };

  const move = (index: number, offset: number) => {
    const moved = [...items];
    [moved[index], moved[index + offset]] = [moved[index + offset], moved[index]];
    setItems(resetCompletedItems(moved));
  };

  const stageAgain = (ids: Set<string>) => {
    setItems((pending) =>
      pending.map((item) =>
        ids.has(item.id)
          ? {
              ...item,
              status: "staged",
              stage: "staged",
              progressPercent: 0,
              loadedBytes: 0,
              errorCode: undefined,
              errorMessage: undefined,
            }
          : item,
      ),
    );
  };

  const runUpload = async (targetItems: StagedUploadItem[], combineReceipt: boolean) => {
    if (!onUploadStart || blocked || targetItems.length === 0) return;
    const idsToStart = new Set(
      targetItems.filter((item) => item.status !== "completed").map((item) => item.id),
    );
    const completed = new Set(
      targetItems.filter((item) => item.status === "completed").map((item) => item.id),
    );
    setUploading(true);
    setItems((pending) =>
      pending.map((item) =>
        idsToStart.has(item.id)
          ? {
              ...item,
              status: "uploading",
              stage: "preparing",
              progressPercent: 0,
              loadedBytes: 0,
              errorCode: undefined,
              errorMessage: undefined,
            }
          : item,
      ),
    );
    try {
      await onUploadStart(targetItems, combineReceipt, (id, progress) => {
        if (progress.status === "completed") completed.add(id);
        setItems((pending) => pending.map((item) => (item.id === id ? { ...item, ...progress } : item)));
      });
    } catch (error) {
      const aborted = error instanceof DOMException && error.name === "AbortError";
      setItems((pending) =>
        pending.map((item) =>
          item.status === "uploading"
            ? {
                ...item,
                status: aborted ? "cancelled" : "failed",
                stage: aborted ? "cancelled" : "failed",
                errorMessage:
                  item.errorMessage ||
                  t(aborted ? "receiptOcr.staging.cancelled" : "receiptOcr.upload.errors.upload"),
              }
            : item,
        ),
      );
    } finally {
      if (!combineReceipt || completed.size === targetItems.length) {
        for (const id of completed) release(id);
        setItems((pending) => pending.filter((item) => !completed.has(item.id)));
      }
      setUploading(false);
      setCancelling(false);
    }
  };

  const upload = () => {
    const targetItems = sameReceipt
      ? validItems.filter((item) => item.status === "completed" || item.status === "staged")
      : staged;
    return runUpload(targetItems, sameReceipt && targetItems.length > 1);
  };

  const retrySingleItem = (item: StagedUploadItem) => {
    if (blocked || !onUploadStart || item.invalid) return;
    const groupToRetry = sameReceipt ? validItems : [item];
    void runUpload(groupToRetry, sameReceipt && groupToRetry.length > 1);
  };

  const formats = accepted
    .map((mime) => mimeLabels[mime])
    .filter(Boolean)
    .join(", ");
  return (
    <Surface className="min-w-0 overflow-hidden p-3 sm:p-4">
      <input
        ref={fileInput}
        type="file"
        multiple
        accept={accepted.join(",")}
        onChange={handleFiles}
        className="hidden"
        disabled={blocked}
      />
      <input
        ref={cameraInput}
        type="file"
        accept="image/*"
        capture="environment"
        onChange={handleFiles}
        className="hidden"
        disabled={blocked}
      />

      <div
        onDragOver={(event) => {
          event.preventDefault();
          if (!blocked) setDragging(true);
        }}
        onDragLeave={() => setDragging(false)}
        onDrop={handleDrop}
        className={`rounded-xl border border-dashed p-3 sm:p-4 ${
          dragging
            ? "border-[var(--color-primary)] bg-[var(--color-surface-muted)]"
            : "border-[var(--color-border-subtle)]"
        }`}
      >
        <h2 className="text-base font-semibold text-[var(--color-text-strong)]">
          {t("receiptOcr.staging.title")}
        </h2>
        {formats && (
          <p className="mt-1 text-xs text-[var(--color-text-muted)]">
            {t("receiptOcr.staging.limits", { types: formats, size })}
          </p>
        )}
        <div className="mt-3 flex flex-wrap gap-2">
          <Button
            type="button"
            size="lg"
            className="lg:hidden"
            disabled={blocked}
            leftIcon={<Camera aria-hidden="true" className="size-4" />}
            onClick={() => cameraInput.current?.click()}
          >
            {t("receiptOcr.staging.camera")}
          </Button>
          <Button
            type="button"
            size="lg"
            variant="primary"
            disabled={blocked}
            leftIcon={<Upload aria-hidden="true" className="size-4" />}
            onClick={() => fileInput.current?.click()}
          >
            {t("receiptOcr.staging.choose")}
          </Button>
        </div>
        <p className="mt-2 hidden text-xs text-[var(--color-text-muted)] lg:block">
          {t("receiptOcr.staging.drop")}
        </p>
      </div>

      {items.length > 0 && (
        <>
          <ul className="mt-3 max-h-64 space-y-2 overflow-y-auto" aria-live="polite">
            {items.map((item, index) => (
              <li
                key={item.id}
                className="flex min-w-0 items-center gap-2 rounded-lg bg-[var(--color-surface-muted)] p-2"
              >
                {item.previewUrl ? (
                  // eslint-disable-next-line @next/next/no-img-element
                  <img alt="" src={item.previewUrl} className="size-10 shrink-0 rounded object-cover" />
                ) : (
                  <FileText aria-hidden="true" className="m-2 size-5 shrink-0" />
                )}
                <div className="min-w-0 grow">
                  <p className="truncate text-sm font-medium" title={item.file.name}>
                    {item.file.name}
                  </p>
                  {item.status === "completed" && (
                    <p className="flex items-center gap-1 text-xs text-[var(--color-success-700)]">
                      <CheckCircle2 aria-hidden="true" className="size-3.5 shrink-0" />
                      {t("receiptOcr.staging.queuedForOcr")}
                    </p>
                  )}
                  {item.errorMessage && (
                    <p className="break-words text-xs text-[var(--color-error-700)]">{item.errorMessage}</p>
                  )}
                  {item.status === "uploading" && item.stage === "preparing" && (
                    <div className="mt-1 space-y-1">
                      <p className="text-xs text-[var(--color-text-muted)]">
                        {t("receiptOcr.staging.preparing")}
                      </p>
                      <progress aria-label={item.file.name} className="h-2 w-full" />
                    </div>
                  )}
                  {item.status === "uploading" && item.stage === "confirming" && (
                    <div className="mt-1 space-y-1">
                      <p className="text-xs text-[var(--color-text-muted)]">
                        {t("receiptOcr.staging.confirming")}
                      </p>
                      <progress aria-label={item.file.name} className="h-2 w-full" />
                    </div>
                  )}
                  {item.status === "uploading" &&
                    item.stage !== "preparing" &&
                    item.stage !== "confirming" && (
                      <div className="mt-1 space-y-1">
                        <div className="flex items-center justify-between gap-2 text-xs text-[var(--color-text-muted)]">
                          <span>
                            {t("receiptOcr.staging.uploadingProgress", {
                              percent: item.progressPercent,
                            })}
                          </span>
                          <span className="tabular-nums">
                            {formatSize(item.loadedBytes)} / {formatSize(item.totalBytes)}
                          </span>
                        </div>
                        <progress
                          aria-label={item.file.name}
                          value={item.progressPercent}
                          max={100}
                          className="h-2 w-full"
                        />
                      </div>
                    )}
                </div>
                {!uploading &&
                  !item.invalid &&
                  (item.status === "failed" || item.status === "cancelled") &&
                  onUploadStart && (
                    <Button
                      type="button"
                      variant="ghost"
                      size="lg"
                      className="!px-0 w-11 shrink-0"
                      aria-label={t("receiptOcr.staging.retryItem")}
                      onClick={() => retrySingleItem(item)}
                    >
                      <RotateCcw aria-hidden="true" className="size-4" />
                    </Button>
                  )}
                {sameReceipt && (
                  <div className="flex shrink-0 flex-col">
                    <Button
                      type="button"
                      variant="ghost"
                      size="sm"
                      className="!px-0 w-9"
                      aria-label={t("receiptOcr.staging.previous")}
                      disabled={blocked || index === 0}
                      onClick={() => move(index, -1)}
                    >
                      <ArrowUp aria-hidden="true" className="size-4" />
                    </Button>
                    <Button
                      type="button"
                      variant="ghost"
                      size="sm"
                      className="!px-0 w-9"
                      aria-label={t("receiptOcr.staging.next")}
                      disabled={blocked || index === items.length - 1}
                      onClick={() => move(index, 1)}
                    >
                      <ArrowDown aria-hidden="true" className="size-4" />
                    </Button>
                  </div>
                )}
                {!uploading && (
                  <Button
                    type="button"
                    variant="ghost"
                    size="lg"
                    className="!px-0 w-11"
                    aria-label={t("receiptOcr.staging.remove")}
                    onClick={() => {
                      release(item.id);
                      setItems((pending) =>
                        resetCompletedItems(pending.filter((current) => current.id !== item.id)),
                      );
                    }}
                  >
                    <X aria-hidden="true" className="size-4" />
                  </Button>
                )}
              </li>
            ))}
          </ul>

          <div className="mt-3 space-y-2">
            {canCombine && (
              <label className="flex min-h-11 items-center gap-2 text-sm">
                <input
                  type="checkbox"
                  checked={sameReceipt}
                  onChange={(event) => {
                    const checked = event.target.checked;
                    setCombine(checked);
                    if (!checked) setItems((pending) => resetCompletedItems(pending));
                  }}
                  disabled={blocked}
                  className="size-4 accent-[var(--color-primary)]"
                />
                {t("receiptOcr.staging.multi")}
              </label>
            )}
            <Button
              type="button"
              size="lg"
              fullWidth
              onClick={upload}
              loading={uploading}
              loadingLabel={t("receiptOcr.upload.uploading")}
              disabled={staged.length === 0 || disabled || !onUploadStart}
            >
              {t("receiptOcr.staging.read", { count: staged.length })}
            </Button>
            <div className="flex flex-wrap gap-1">
              {uploading && onCancelUpload && (
                <Button
                  type="button"
                  size="lg"
                  variant="ghost"
                  disabled={cancelling}
                  onClick={() => {
                    setCancelling(true);
                    onCancelUpload();
                  }}
                >
                  {t("receiptOcr.staging.cancel")}
                </Button>
              )}
              {!uploading && retryable.length > 0 && (
                <Button
                  type="button"
                  size="lg"
                  variant="ghost"
                  onClick={() => stageAgain(new Set(retryable.map((item) => item.id)))}
                >
                  {t("receiptOcr.staging.retry", { count: retryable.length })}
                </Button>
              )}
              {!uploading && items.length > 1 && (
                <Button
                  type="button"
                  size="lg"
                  variant="ghost"
                  onClick={() => {
                    items.forEach((item) => release(item.id));
                    setItems([]);
                  }}
                >
                  {t("receiptOcr.staging.clear")}
                </Button>
              )}
            </div>
          </div>
        </>
      )}
    </Surface>
  );
}
