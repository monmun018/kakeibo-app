"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useCallback, useEffect, useMemo, useState } from "react";
import { Breadcrumb } from "../../components/breadcrumb";
import { Button } from "../../components/button";
import { useI18n } from "../../components/i18n-provider";
import { useNotification } from "../../components/notification-provider";
import { ProtectedShell } from "../../components/protected-shell";
import { EmptyState, ErrorState, LoadingState } from "../../components/ui/empty-state";
import { Surface } from "../../components/ui/surface";
import { extractErrorMessage } from "../../lib/api-error";
import { receiptOcrBreadcrumb } from "../../lib/route-context";
import { listReceipts, registerReceiptUpload, toReceiptBffUrl, uploadReceiptBinary } from "./api";
import type { ReceiptListItem } from "./model";
import { formatReceiptStatus, statusBadgeClass } from "./status";

export function ReceiptInboxScreen() {
  const router = useRouter();
  const { lang, t } = useI18n();
  const notification = useNotification();

  const [selectedFile, setSelectedFile] = useState<File | null>(null);
  const [items, setItems] = useState<ReceiptListItem[]>([]);
  const [nextCursor, setNextCursor] = useState<string | null>(null);
  const [loading, setLoading] = useState(true);
  const [uploading, setUploading] = useState(false);
  const [loadingMore, setLoadingMore] = useState(false);
  const [error, setError] = useState("");

  const loadReceipts = useCallback(async (cursor?: string, append = false) => {
    const response = await listReceipts({ limit: 20, cursor });
    setItems((current) => (append ? [...current, ...response.items] : response.items));
    setNextCursor(response.nextCursor || null);
  }, []);

  useEffect(() => {
    let active = true;
    setLoading(true);
    setError("");
    loadReceipts()
      .catch((err) => {
        if (!active) return;
        setError(extractErrorMessage(err, t) || t("receiptOcr.inbox.errors.load"));
      })
      .finally(() => {
        if (active) setLoading(false);
      });
    return () => {
      active = false;
    };
  }, [loadReceipts, t]);

  useEffect(() => {
    const timer = window.setInterval(() => {
      void loadReceipts().catch(() => undefined);
    }, 5000);
    return () => window.clearInterval(timer);
  }, [loadReceipts]);

  const handleUpload = async () => {
    if (!selectedFile) {
      setError(t("receiptOcr.upload.errors.selectFile"));
      return;
    }
    setUploading(true);
    setError("");
    try {
      const register = await registerReceiptUpload({
        fileName: selectedFile.name,
        contentType: selectedFile.type || "application/octet-stream",
        sizeBytes: selectedFile.size,
      });

      await uploadReceiptBinary(register.upload.url, selectedFile);

      notification.success(t("receiptOcr.upload.success"));
      setSelectedFile(null);
      router.push(`/tools/receipt-ocr/${register.receiptId}`);
    } catch (err) {
      setError(extractErrorMessage(err, t) || t("receiptOcr.upload.errors.upload"));
    } finally {
      setUploading(false);
    }
  };

  const handleLoadMore = async () => {
    if (!nextCursor) return;
    setLoadingMore(true);
    try {
      await loadReceipts(nextCursor, true);
    } catch (err) {
      setError(extractErrorMessage(err, t) || t("receiptOcr.inbox.errors.loadMore"));
    } finally {
      setLoadingMore(false);
    }
  };

  const fileSummary = useMemo(() => {
    if (!selectedFile) return null;
    return `${selectedFile.name} • ${Math.round(selectedFile.size / 1024)} KB`;
  }, [selectedFile]);

  return (
    <ProtectedShell
      title={t("receiptOcr.title")}
      showRouteBreadcrumb={false}
      actions={
        <div className="flex flex-wrap items-center gap-2">
          <Button variant="secondary" onClick={() => void loadReceipts()}>
            {t("receiptOcr.inbox.refresh")}
          </Button>
        </div>
      }
    >
      <Breadcrumb
        items={receiptOcrBreadcrumb("list", {
          tools: t("navGroups.tools"),
          receiptOcr: t("nav.receiptOcr"),
          inbox: t("receiptOcr.breadcrumb.inbox"),
          detail: t("shell.detail"),
          receiptPrefix: t("receiptOcr.breadcrumb.receiptPrefix"),
        })}
      />

      {error ? <ErrorState variant="compact" className="mb-4" title={error} /> : null}

      <div className="space-y-4">
        <Surface as="section" padding="lg">
          <div className="flex flex-wrap items-start justify-between gap-4">
            <div>
              <p className="eyebrow-label text-[var(--color-text-muted)]">{t("receiptOcr.title")}</p>
              <h1 className="headline-md mt-2 text-[var(--color-text-strong)]">
                {t("receiptOcr.upload.title")}
              </h1>
              <p className="body-md mt-2 text-[var(--color-text-muted)]">
                {t("receiptOcr.upload.description")}
              </p>
            </div>
            <div className="body-sm rounded-[14px] bg-[var(--color-surface-muted)] px-4 py-3 text-right text-[var(--color-text-muted)]">
              {t("receiptOcr.upload.supportedTypes")}
              <div className="mt-1 font-semibold text-[var(--color-text-strong)]">JPEG, PNG, PDF</div>
            </div>
          </div>

          <div className="mt-6 flex flex-col gap-4 rounded-[16px] border border-dashed border-[var(--color-border-strong)] bg-[var(--color-surface-muted)] p-5">
            <input
              type="file"
              accept="image/jpeg,image/png,application/pdf"
              onChange={(event) => setSelectedFile(event.target.files?.[0] ?? null)}
              className="body-md block w-full text-[var(--color-text-base)]"
            />
            {fileSummary && <p className="body-sm text-[var(--color-text-muted)]">{fileSummary}</p>}
            <div>
              <Button
                onClick={() => void handleUpload()}
                disabled={uploading || !selectedFile}
                loading={uploading}
              >
                {uploading ? t("receiptOcr.upload.uploading") : t("receiptOcr.upload.submit")}
              </Button>
            </div>
          </div>
        </Surface>

        <Surface as="section" padding="lg">
          <div className="flex items-center justify-between gap-4">
            <div>
              <h2 className="headline-sm text-[var(--color-text-strong)]">{t("receiptOcr.inbox.title")}</h2>
              <p className="body-sm mt-1 text-[var(--color-text-muted)]">
                {t("receiptOcr.inbox.description")}
              </p>
            </div>
            <div className="eyebrow-label text-[var(--color-text-muted)]">
              {items.length} {t("receiptOcr.inbox.sessionCountSuffix")}
            </div>
          </div>

          {loading ? (
            <LoadingState variant="compact" className="mt-6" label={t("receiptOcr.inbox.loading")} />
          ) : null}

          {!loading && items.length === 0 && (
            <EmptyState variant="compact" className="mt-6" title={t("receiptOcr.inbox.empty")} />
          )}

          {items.length > 0 && (
            <div className="mt-6 grid gap-4">
              {items.map((item) => (
                <article
                  key={item.receiptId}
                  className="rounded-[16px] border border-[var(--color-border-subtle)] bg-[var(--color-surface-muted)] p-5"
                >
                  <div className="flex flex-wrap items-start justify-between gap-4">
                    <div className="space-y-2">
                      <div className="flex flex-wrap items-center gap-2">
                        <span
                          className={`rounded-full px-3 py-1 text-sm font-semibold ${statusBadgeClass(item.receiptStatus, item.retryable)}`}
                        >
                          {formatReceiptStatus(item.receiptStatus, t)}
                        </span>
                        {item.retryable && (
                          <span className="rounded-full bg-amber-100 px-3 py-1 text-xs font-semibold text-amber-800">
                            {t("receiptOcr.inbox.retryAvailable")}
                          </span>
                        )}
                      </div>
                      <p className="font-mono text-xs text-[var(--color-text-muted)]">{item.receiptId}</p>
                      <div className="body-sm text-[var(--color-text-base)]">
                        <div className="font-semibold">
                          {item.merchantPreview || t("receiptOcr.inbox.merchantPending")}
                        </div>
                        <div>
                          {item.totalPreview != null
                            ? `${item.totalPreview} ${item.currencyPreview || ""}`.trim()
                            : t("receiptOcr.inbox.totalPending")}
                        </div>
                        <div className="text-xs text-[var(--color-text-muted)]">
                          {item.uploadedAt
                            ? new Date(item.uploadedAt).toLocaleString(lang)
                            : t("receiptOcr.inbox.waitingForUpload")}
                        </div>
                      </div>
                    </div>

                    <div className="flex flex-col items-end gap-3">
                      <div className="rounded-[12px] border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-3 py-2 text-xs text-[var(--color-text-muted)]">
                        {item.previewUrl
                          ? t("receiptOcr.inbox.previewReady")
                          : t("receiptOcr.inbox.previewPending")}
                      </div>
                      <Link
                        href={`/tools/receipt-ocr/${item.receiptId}`}
                        className="label-lg inline-flex h-10 items-center rounded-[14px] bg-[var(--color-primary-700)] px-4 text-white shadow-[var(--shadow-button-primary)]"
                      >
                        {t("receiptOcr.inbox.openDetail")}
                      </Link>
                      {item.previewUrl && (
                        <a
                          href={toReceiptBffUrl(item.previewUrl)}
                          target="_blank"
                          rel="noreferrer"
                          className="text-xs font-semibold text-[var(--color-primary-800)] hover:underline"
                        >
                          {t("receiptOcr.inbox.openPreview")}
                        </a>
                      )}
                    </div>
                  </div>
                </article>
              ))}
            </div>
          )}

          {nextCursor && (
            <div className="mt-6">
              <Button
                variant="secondary"
                onClick={() => void handleLoadMore()}
                disabled={loadingMore}
                loading={loadingMore}
              >
                {loadingMore ? t("common.loading") : t("receiptOcr.inbox.loadMore")}
              </Button>
            </div>
          )}
        </Surface>
      </div>
    </ProtectedShell>
  );
}
