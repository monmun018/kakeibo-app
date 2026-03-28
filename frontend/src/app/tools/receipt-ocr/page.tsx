"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useCallback, useEffect, useMemo, useState } from "react";
import { Breadcrumb } from "../../../components/breadcrumb";
import { ProtectedShell } from "../../../components/protected-shell";
import { useNotification } from "../../../components/notification-provider";
import { receiptOcrBreadcrumb } from "../../../lib/route-context";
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
  const notification = useNotification();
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
        setError((err as Error).message || "Failed to load receipts.");
      })
      .finally(() => {
        if (active) setLoading(false);
      });
    return () => {
      active = false;
    };
  }, [loadReceipts]);

  useEffect(() => {
    const timer = window.setInterval(() => {
      void loadReceipts().catch(() => undefined);
    }, 5000);
    return () => window.clearInterval(timer);
  }, [loadReceipts]);

  const handleUpload = async () => {
    if (!selectedFile) {
      setError("Please select a receipt file.");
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

      notification.success("Receipt uploaded. Redirecting to detail…");
      setSelectedFile(null);
      router.push(`/tools/receipt-ocr/${register.receiptId}`);
    } catch (err) {
      setError((err as Error).message || "Failed to upload receipt.");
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
      setError((err as Error).message || "Failed to load more receipts.");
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
      title="Receipt OCR"
      showRouteBreadcrumb={false}
      actions={
        <div className="flex flex-wrap items-center gap-2">
          <button
            type="button"
            onClick={() => void loadReceipts()}
            className="rounded-xl border border-slate-200 px-4 py-2 text-sm font-semibold text-slate-700 shadow-sm transition hover:bg-slate-50"
          >
            Refresh Inbox
          </button>
        </div>
      }
    >
      <Breadcrumb items={receiptOcrBreadcrumb("list")} />

      {error && <div className="mb-4 rounded-lg border border-rose-200 bg-rose-50 px-4 py-3 text-sm text-rose-700">{error}</div>}

      <div className="space-y-4">
        <section className="rounded-xl border border-slate-200 bg-white p-6 shadow-sm">
          <div className="flex flex-wrap items-start justify-between gap-4">
            <div>
              <p className="text-xs uppercase tracking-[0.28em] text-slate-400">Receipt OCR V2</p>
              <h1 className="mt-2 text-2xl font-semibold text-slate-900">Upload a receipt</h1>
              <p className="mt-2 text-sm text-slate-500">One receipt session corresponds to one file. After upload we jump straight into the review flow.</p>
            </div>
            <div className="rounded-2xl bg-slate-50 px-4 py-3 text-right text-xs text-slate-500">
              Supported types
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
                {uploading ? "Uploading…" : "Start Receipt OCR"}
              </button>
            </div>
          </div>
        </section>

        <section className="rounded-xl border border-slate-200 bg-white p-6 shadow-sm">
          <div className="flex items-center justify-between gap-4">
            <div>
              <h2 className="text-lg font-semibold text-slate-900">Receipt Inbox</h2>
              <p className="mt-1 text-sm text-slate-500">Sessions poll in the background so the inbox reflects processing progress without manual refresh.</p>
            </div>
            <div className="text-xs uppercase tracking-[0.24em] text-slate-400">{items.length} session(s)</div>
          </div>

          {loading && <div className="mt-6 text-sm text-slate-500">Loading receipts…</div>}

          {!loading && items.length === 0 && (
            <div className="mt-6 rounded-2xl border border-dashed border-slate-200 bg-slate-50 p-8 text-center text-sm text-slate-500">
              No receipt sessions yet.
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
                          {formatReceiptStatus(item.receiptStatus)}
                        </span>
                        {item.retryable && <span className="rounded-full bg-amber-100 px-3 py-1 text-xs font-semibold text-amber-800">Retry available</span>}
                      </div>
                      <p className="font-mono text-xs text-slate-500">{item.receiptId}</p>
                      <div className="text-sm text-slate-700">
                        <div className="font-semibold">{item.merchantPreview || "Merchant pending"}</div>
                        <div>{item.totalPreview != null ? `${item.totalPreview} ${item.currencyPreview || ""}`.trim() : "Total pending"}</div>
                        <div className="text-xs text-slate-500">{item.uploadedAt ? new Date(item.uploadedAt).toLocaleString() : "Waiting for upload"}</div>
                      </div>
                    </div>

                    <div className="flex flex-col items-end gap-3">
                      <div className="rounded-xl border border-slate-200 bg-white px-3 py-2 text-xs text-slate-500">
                        {item.previewUrl ? "Preview ready" : "Preview pending"}
                      </div>
                      <Link
                        href={`/tools/receipt-ocr/${item.receiptId}`}
                        className="inline-flex rounded-xl bg-slate-900 px-4 py-2 text-sm font-semibold text-white shadow-sm transition hover:bg-slate-800"
                      >
                        Open detail
                      </Link>
                      {item.previewUrl && (
                        <a
                          href={toApiUrl(item.previewUrl)}
                          target="_blank"
                          rel="noreferrer"
                          className="text-xs font-semibold text-sky-700 hover:text-sky-800"
                        >
                          Open preview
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
                {loadingMore ? "Loading…" : "Load more"}
              </button>
            </div>
          )}
        </section>
      </div>
    </ProtectedShell>
  );
}
