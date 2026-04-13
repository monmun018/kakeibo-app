"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useCallback, useEffect, useMemo, useState } from "react";
import { Breadcrumb } from "../../../components/breadcrumb";
import { useI18n } from "../../../components/i18n-provider";
import { ProtectedShell } from "../../../components/protected-shell";
import { useNotification } from "../../../components/notification-provider";
import { receiptOcrBreadcrumb } from "../../../lib/route-context";
import { isUiDemoMode } from "../../../lib/ui-demo-mode";
import { demoReceiptSessions } from "../../../lib/ui-demo-data";
import { Surface } from "../../../components/ui/surface";
import { EmptyState, LoadingState } from "../../../components/ui/empty-state";
import { Button } from "../../../components/button";
import {
  ReceiptListItem,
  ReceiptListResponse,
  RegisterUploadResponse,
  requestJson,
  toApiUrl,
} from "./api";
import { formatReceiptStatus, statusBadgeClass } from "./status";

export default function ReceiptOcrInboxPage() {
  const router = useRouter();
  const { lang, t } = useI18n();
  const notification = useNotification();
  if (isUiDemoMode()) {
    return (
      <ProtectedShell title={t("receiptOcr.title")} showRouteBreadcrumb={false} hideContentHeader>
        <div className="space-y-4">
          <Surface padding="md">
            <div className="flex flex-wrap items-start justify-between gap-4">
              <div>
                <p className="eyebrow-label">{t("navGroups.tools")}</p>
                <h1 className="headline-lg mt-2 text-[var(--color-text-strong)]">{t("receiptOcr.title")}</h1>
                <p className="body-md mt-2 text-[var(--color-text-muted)]">
                  Demo mode: upload and polling are disabled. Use this inbox to validate layout and review flow.
                </p>
              </div>
              <div className="flex flex-wrap items-center gap-2">
                <Button variant="secondary" disabled>
                  {t("receiptOcr.inbox.refresh")}
                </Button>
              </div>
            </div>
          </Surface>

          <Breadcrumb
            items={receiptOcrBreadcrumb("list", {
              tools: t("navGroups.tools"),
              receiptOcr: t("nav.receiptOcr"),
              inbox: t("receiptOcr.breadcrumb.inbox"),
              detail: t("shell.detail"),
              receiptPrefix: t("receiptOcr.breadcrumb.receiptPrefix"),
            })}
          />

          <Surface padding="md">
            <div className="flex items-center justify-between gap-3">
              <div>
                <p className="eyebrow-label">{t("receiptOcr.upload.supportedTypes")}</p>
                <h2 className="headline-sm mt-2 text-[var(--color-text-strong)]">{t("receiptOcr.upload.title")}</h2>
                <p className="body-md mt-2 text-[var(--color-text-muted)]">{t("receiptOcr.upload.description")}</p>
              </div>
              <Button variant="primary" disabled>
                {t("receiptOcr.upload.submit")}
              </Button>
            </div>
          </Surface>

          <Surface padding="md">
            <div className="flex items-center justify-between gap-3">
              <div>
                <h2 className="headline-sm text-[var(--color-text-strong)]">{t("receiptOcr.inbox.title")}</h2>
                <p className="body-md mt-2 text-[var(--color-text-muted)]">{t("receiptOcr.inbox.description")}</p>
              </div>
              <span className="app-soft-chip">{demoReceiptSessions.length} {t("receiptOcr.inbox.sessionCountSuffix")}</span>
            </div>

            {demoReceiptSessions.length === 0 ? (
              <div className="mt-4">
                <EmptyState title={t("receiptOcr.inbox.empty")} description={t("receiptOcr.upload.description")} />
              </div>
            ) : (
              <div className="mt-4 grid gap-2">
                {demoReceiptSessions.map((item) => (
                  <Surface key={item.receiptId} variant="interactive" padding="md">
                    <div className="flex flex-wrap items-start justify-between gap-4">
                      <div className="min-w-0">
                        <p className="title-sm text-[var(--color-text-strong)]">
                          {item.merchant ?? t("receiptOcr.inbox.merchantPending")}
                        </p>
                        <p className="body-sm mt-1 text-[var(--color-text-muted)] font-mono">{item.receiptId}</p>
                        <p className="body-sm mt-2 text-[var(--color-text-muted)]">
                          {item.total ? `${item.total} ${item.currency ?? ""}`.trim() : t("receiptOcr.inbox.totalPending")}
                        </p>
                      </div>
                      <div className="flex shrink-0 flex-col items-end gap-2">
                        <span className="app-soft-chip">{item.status}</span>
                        <Link href={`/tools/receipt-ocr/${item.receiptId}`} className="inline-flex">
                          <Button variant="secondary">{t("receiptOcr.inbox.openDetail")}</Button>
                        </Link>
                      </div>
                    </div>
                  </Surface>
                ))}
              </div>
            )}
          </Surface>
        </div>
      </ProtectedShell>
    );
  }
  const [selectedFile, setSelectedFile] = useState<File | null>(null);
  const [items, setItems] = useState<ReceiptListItem[]>([]);
  const [nextCursor, setNextCursor] = useState<string | null>(null);
  const [loading, setLoading] = useState(true);
  const [uploading, setUploading] = useState(false);
  const [loadingMore, setLoadingMore] = useState(false);
  const [error, setError] = useState("");

  const loadReceipts = useCallback(async (cursor?: string, append = false) => {
    const params = new URLSearchParams();
    params.set("limit", "20");
    if (cursor) params.set("cursor", cursor);
    const response = await requestJson<ReceiptListResponse>(`/receipts?${params.toString()}`);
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
        setError((err as Error).message || t("receiptOcr.inbox.errors.load"));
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
      const register = await requestJson<RegisterUploadResponse>("/receipts/uploads/register", {
        method: "POST",
        body: JSON.stringify({
          fileName: selectedFile.name,
          contentType: selectedFile.type || "application/octet-stream",
          sizeBytes: selectedFile.size,
        }),
      });

      const formData = new FormData();
      formData.append("file", selectedFile);
      await requestJson(`${register.upload.url}`, {
        method: "POST",
        body: formData,
      });

      notification.success(t("receiptOcr.upload.success"));
      setSelectedFile(null);
      router.push(`/tools/receipt-ocr/${register.receiptId}`);
    } catch (err) {
      setError((err as Error).message || t("receiptOcr.upload.errors.upload"));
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
      setError((err as Error).message || t("receiptOcr.inbox.errors.loadMore"));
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
          <button
            type="button"
            onClick={() => void loadReceipts()}
            className="rounded-xl border border-slate-200 px-4 py-2 text-sm font-semibold text-slate-700 shadow-sm transition hover:bg-slate-50"
          >
            {t("receiptOcr.inbox.refresh")}
          </button>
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

      {error && <div className="mb-4 rounded-lg border border-rose-200 bg-rose-50 px-4 py-3 text-sm text-rose-700">{error}</div>}

      <div className="space-y-4">
        <section className="rounded-xl border border-slate-200 bg-white p-6 shadow-sm">
          <div className="flex flex-wrap items-start justify-between gap-4">
            <div>
              <p className="text-xs uppercase tracking-[0.28em] text-slate-400">{t("receiptOcr.title")}</p>
              <h1 className="mt-2 text-2xl font-semibold text-slate-900">{t("receiptOcr.upload.title")}</h1>
              <p className="mt-2 text-sm text-slate-500">{t("receiptOcr.upload.description")}</p>
            </div>
            <div className="rounded-2xl bg-slate-50 px-4 py-3 text-right text-xs text-slate-500">
              {t("receiptOcr.upload.supportedTypes")}
              <div className="mt-1 font-semibold text-slate-700">JPEG, PNG, PDF</div>
            </div>
          </div>

          <div className="mt-6 flex flex-col gap-4 rounded-2xl border border-dashed border-slate-200 bg-slate-50 p-5">
            <input
              type="file"
              accept="image/jpeg,image/png,application/pdf"
              onChange={(event) => setSelectedFile(event.target.files?.[0] ?? null)}
              className="block w-full text-sm text-slate-700"
            />
            {fileSummary && <p className="text-sm text-slate-600">{fileSummary}</p>}
            <div>
              <button
                type="button"
                onClick={() => void handleUpload()}
                disabled={uploading || !selectedFile}
                className="rounded-xl bg-blue-600 px-4 py-2 text-sm font-semibold text-white shadow-sm transition hover:bg-blue-700 disabled:cursor-not-allowed disabled:opacity-60"
              >
                {uploading ? t("receiptOcr.upload.uploading") : t("receiptOcr.upload.submit")}
              </button>
            </div>
          </div>
        </section>

        <section className="rounded-xl border border-slate-200 bg-white p-6 shadow-sm">
          <div className="flex items-center justify-between gap-4">
            <div>
              <h2 className="text-lg font-semibold text-slate-900">{t("receiptOcr.inbox.title")}</h2>
              <p className="mt-1 text-sm text-slate-500">{t("receiptOcr.inbox.description")}</p>
            </div>
            <div className="text-xs uppercase tracking-[0.24em] text-slate-400">
              {items.length} {t("receiptOcr.inbox.sessionCountSuffix")}
            </div>
          </div>

          {loading && <div className="mt-6 text-sm text-slate-500">{t("receiptOcr.inbox.loading")}</div>}

          {!loading && items.length === 0 && (
            <div className="mt-6 rounded-2xl border border-dashed border-slate-200 bg-slate-50 p-8 text-center text-sm text-slate-500">
              {t("receiptOcr.inbox.empty")}
            </div>
          )}

          {items.length > 0 && (
            <div className="mt-6 grid gap-4">
              {items.map((item) => (
                <article key={item.receiptId} className="rounded-2xl border border-slate-200 bg-slate-50 p-5">
                  <div className="flex flex-wrap items-start justify-between gap-4">
                    <div className="space-y-2">
                      <div className="flex flex-wrap items-center gap-2">
                        <span className={`rounded-full px-3 py-1 text-sm font-semibold ${statusBadgeClass(item.receiptStatus, item.retryable)}`}>
                          {formatReceiptStatus(item.receiptStatus, t)}
                        </span>
                        {item.retryable && <span className="rounded-full bg-amber-100 px-3 py-1 text-xs font-semibold text-amber-800">{t("receiptOcr.inbox.retryAvailable")}</span>}
                      </div>
                      <p className="font-mono text-xs text-slate-500">{item.receiptId}</p>
                      <div className="text-sm text-slate-700">
                        <div className="font-semibold">{item.merchantPreview || t("receiptOcr.inbox.merchantPending")}</div>
                        <div>{item.totalPreview != null ? `${item.totalPreview} ${item.currencyPreview || ""}`.trim() : t("receiptOcr.inbox.totalPending")}</div>
                        <div className="text-xs text-slate-500">{item.uploadedAt ? new Date(item.uploadedAt).toLocaleString(lang) : t("receiptOcr.inbox.waitingForUpload")}</div>
                      </div>
                    </div>

                    <div className="flex flex-col items-end gap-3">
                      <div className="rounded-xl border border-slate-200 bg-white px-3 py-2 text-xs text-slate-500">
                        {item.previewUrl ? t("receiptOcr.inbox.previewReady") : t("receiptOcr.inbox.previewPending")}
                      </div>
                      <Link
                        href={`/tools/receipt-ocr/${item.receiptId}`}
                        className="inline-flex rounded-xl bg-slate-900 px-4 py-2 text-sm font-semibold text-white shadow-sm transition hover:bg-slate-800"
                      >
                        {t("receiptOcr.inbox.openDetail")}
                      </Link>
                      {item.previewUrl && (
                        <a
                          href={toApiUrl(item.previewUrl)}
                          target="_blank"
                          rel="noreferrer"
                          className="text-xs font-semibold text-sky-700 hover:text-sky-800"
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
              <button
                type="button"
                onClick={() => void handleLoadMore()}
                disabled={loadingMore}
                className="rounded-xl border border-slate-200 px-4 py-2 text-sm font-semibold text-slate-700 shadow-sm transition hover:bg-slate-50 disabled:cursor-not-allowed disabled:opacity-60"
              >
                {loadingMore ? t("common.loading") : t("receiptOcr.inbox.loadMore")}
              </button>
            </div>
          )}
        </section>
      </div>
    </ProtectedShell>
  );
}
