"use client";

import { ArrowDown, ArrowUp, Camera, FileText, Upload, X } from "lucide-react";
import { useCallback, useRef, useState, useSyncExternalStore, type ChangeEvent, type DragEvent } from "react";
import { useI18n } from "../../../components/i18n-provider";
import { Button } from "../../../components/ui/button";
import { Surface } from "../../../components/ui/surface";
import type { ReceiptCapabilities } from "../model";

export interface StagedUploadItem {
  id: string;
  file: File;
  status: "staged" | "uploading" | "completed" | "failed" | "cancelled";
  progressPercent: number;
  loadedBytes: number;
  totalBytes: number;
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
  const retryable = items.filter(
    (item) => !item.invalid && (item.status === "failed" || item.status === "cancelled"),
  );
  const canCombine = maxPages > 1 && staged.length > 1 && staged.length <= maxPages;
  const sameReceipt = combine && canCombine;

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
    setItems((previous) => [...previous, ...added]);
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
    setItems(moved);
  };

  const stageAgain = (ids: Set<string>) => {
    setItems((pending) =>
      pending.map((item) =>
        ids.has(item.id)
          ? { ...item, status: "staged", progressPercent: 0, loadedBytes: 0, errorMessage: undefined }
          : item,
      ),
    );
  };

  const upload = async () => {
    if (!onUploadStart || blocked || staged.length === 0) return;
    const ids = new Set(staged.map((item) => item.id));
    const completed = new Set<string>();
    setUploading(true);
    setItems((pending) =>
      pending.map((item) => (ids.has(item.id) ? { ...item, status: "uploading" } : item)),
    );
    try {
      await onUploadStart(staged, sameReceipt, (id, progress) => {
        if (progress.status === "completed") completed.add(id);
        setItems((pending) => pending.map((item) => (item.id === id ? { ...item, ...progress } : item)));
      });
    } catch (error) {
      const aborted = error instanceof DOMException && error.name === "AbortError";
      if (sameReceipt) completed.clear();
      setItems((pending) =>
        pending.map((item) =>
          item.status === "uploading" || (sameReceipt && item.status === "completed")
            ? {
                ...item,
                status: aborted ? "cancelled" : "failed",
                errorMessage: t(aborted ? "receiptOcr.staging.cancelled" : "receiptOcr.upload.errors.upload"),
              }
            : item,
        ),
      );
    } finally {
      for (const id of completed) release(id);
      setItems((pending) => pending.filter((item) => !completed.has(item.id)));
      setUploading(false);
      setCancelling(false);
    }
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
        className={`lg:rounded-xl lg:border lg:border-dashed lg:p-3 ${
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
        <div className="mt-3 flex flex-wrap gap-2 lg:grid">
          <Button
            type="button"
            size="lg"
            className="flex-1 lg:hidden"
            disabled={blocked}
            leftIcon={<Camera aria-hidden="true" className="size-4" />}
            onClick={() => cameraInput.current?.click()}
          >
            {t("receiptOcr.staging.camera")}
          </Button>
          <Button
            type="button"
            size="lg"
            variant="secondary"
            className="flex-1"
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
                  {item.errorMessage && (
                    <p className="break-words text-xs text-[var(--color-error-700)]">{item.errorMessage}</p>
                  )}
                  {item.status === "uploading" && (
                    <progress
                      aria-label={item.file.name}
                      value={item.progressPercent}
                      max={100}
                      className="h-2 w-full"
                    />
                  )}
                </div>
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
                      setItems((pending) => pending.filter((current) => current.id !== item.id));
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
                  onChange={(event) => setCombine(event.target.checked)}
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
