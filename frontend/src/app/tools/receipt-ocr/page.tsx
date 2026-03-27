"use client";

import Link from "next/link";
import { useCallback, useEffect, useMemo, useState } from "react";
import { ProtectedShell } from "../../../components/protected-shell";
import { Breadcrumb } from "../../../components/breadcrumb";
import { receiptOcrBreadcrumb } from "../../../lib/route-context";
import { formatJobProgress } from "./status";

type Account = { id: string; name: string; currency: string };
type Category = { id: string; name: string; type: string };
type ApiListResponse<T> = { items?: T[] };
type ApiError = { error?: { code?: string; message?: string }; code?: string; message?: string };

type UploadTarget = {
  fileId: string;
  fileName: string;
  objectKey: string;
  uploadUrl: string;
};

type CreateReceiptResponse = {
  receiptId: string;
  status: string;
  uploads: UploadTarget[];
};

type ReceiptStatusResponse = {
  receiptId: string;
  status: string;
  ocrText?: string | null;
  ocrEngine?: string | null;
  ocrVersion?: string | null;
  latestJob?: {
    jobId: string;
    status: string;
    stage?: string | null;
    stageLabel?: string | null;
    confidenceScore?: number;
    startedAt?: string;
    finishedAt?: string;
    parsedJson?: string | null;
    rawLlmOutput?: string | null;
    errorCode?: string | null;
    errorMessage?: string | null;
  } | null;
};

type DraftItem = { name: string; qty?: number; unitPrice?: number; amount: number };
type DraftWarning = { code: string; message: string };

type ReceiptDraftResponse = {
  draftId: string;
  receiptId: string;
  merchantName?: string | null;
  purchasedAt?: string | null;
  currency?: string | null;
  subtotal?: number | null;
  tax?: number | null;
  total?: number | null;
  categorySuggestedId?: string | null;
  items: DraftItem[];
  warnings: DraftWarning[];
  confidenceScore?: number | null;
  confirmed: boolean;
};

type ConfirmDraftResponse = {
  draftId: string;
  transactionId: string;
  status: string;
  confirmedAt: string;
};

type FilePreview = {
  key: string;
  name: string;
  type: string;
  size: number;
  url: string;
};

const DEFAULT_API_BASE_URL = process.env.NEXT_PUBLIC_API_BASE_URL ?? "/api";
const API_BASE_URL = DEFAULT_API_BASE_URL.trim().replace(/\/+$/, "");
function extractErrorMessage(payload: unknown): string {
  if (!payload) return "Request failed. The server did not return a response.";
  if (typeof payload === "string") return payload;
  if (typeof payload === "object") {
    const err = payload as ApiError;
    if (err.error) return [err.error.code, err.error.message].filter(Boolean).join(" — ") || "Request failed.";
    return [err.code, err.message].filter(Boolean).join(" — ") || "Request failed.";
  }
  return "Request failed.";
}

function parseNumberOrUndefined(value: string): number | undefined {
  const raw = value.trim();
  if (!raw) return undefined;
  const parsed = Number(raw);
  if (!Number.isFinite(parsed)) {
    throw new Error(`Invalid numeric value: ${value}`);
  }
  return parsed;
}

function generateIdempotencyKey() {
  if (typeof crypto !== "undefined" && "randomUUID" in crypto) {
    return crypto.randomUUID();
  }
  return `${Date.now()}-${Math.random()}`;
}

export default function ReceiptOcrPage() {
  const token = useMemo(() => (typeof window !== "undefined" ? localStorage.getItem("accessToken") || "" : ""), []);

  const [accounts, setAccounts] = useState<Account[]>([]);
  const [categories, setCategories] = useState<Category[]>([]);

  const [files, setFiles] = useState<File[]>([]);
  const [previews, setPreviews] = useState<FilePreview[]>([]);
  const [receiptId, setReceiptId] = useState<string>("");
  const [receiptStatus, setReceiptStatus] = useState<string>("");
  const [latestJobStatus, setLatestJobStatus] = useState<string>("");
  const [latestJobStage, setLatestJobStage] = useState<string>("");
  const [latestJobErrorCode, setLatestJobErrorCode] = useState<string>("");
  const [latestJobId, setLatestJobId] = useState<string>("");
  const [receiptDebug, setReceiptDebug] = useState<ReceiptStatusResponse | null>(null);
  const [isPolling, setIsPolling] = useState(false);

  const [draft, setDraft] = useState<ReceiptDraftResponse | null>(null);
  const [merchantName, setMerchantName] = useState("");
  const [purchasedAt, setPurchasedAt] = useState("");
  const [currency, setCurrency] = useState("JPY");
  const [subtotal, setSubtotal] = useState("");
  const [tax, setTax] = useState("");
  const [total, setTotal] = useState("");
  const [draftCategoryId, setDraftCategoryId] = useState("");

  const [confirmAccountId, setConfirmAccountId] = useState("");
  const [confirmCategoryId, setConfirmCategoryId] = useState("");
  const [confirmNoteTemplate, setConfirmNoteTemplate] = useState("{merchant} / OCR receipt");
  const [confirmTxnDateOverride, setConfirmTxnDateOverride] = useState("");
  const [confirmResult, setConfirmResult] = useState<ConfirmDraftResponse | null>(null);

  const [feedbackWrongField, setFeedbackWrongField] = useState("total");
  const [feedbackCorrectedValue, setFeedbackCorrectedValue] = useState("");
  const [feedbackNote, setFeedbackNote] = useState("");

  const [uploading, setUploading] = useState(false);
  const [processing, setProcessing] = useState(false);
  const [savingDraft, setSavingDraft] = useState(false);
  const [confirming, setConfirming] = useState(false);
  const [sendingFeedback, setSendingFeedback] = useState(false);
  const [loadingRefs, setLoadingRefs] = useState(false);
  const [status, setStatus] = useState<string>("");
  const [error, setError] = useState<string>("");

  const request = useCallback(
    async <T,>(path: string, options?: RequestInit): Promise<T> => {
      const headers = new Headers(options?.headers || {});
      if (token) headers.set("Authorization", `Bearer ${token}`);
      if (!(options?.body instanceof FormData) && !headers.has("Content-Type")) headers.set("Content-Type", "application/json");
      const res = await fetch(`${API_BASE_URL}${path}`, { ...options, headers });
      const text = await res.text();
      let payload: unknown = null;
      try {
        payload = text ? JSON.parse(text) : null;
      } catch {
        payload = text;
      }
      if (!res.ok) throw new Error(extractErrorMessage(payload));
      return payload as T;
    },
    [token],
  );

  const loadRefs = useCallback(async () => {
    setLoadingRefs(true);
    try {
      const [accountsRes, categoriesRes] = await Promise.all([
        request<ApiListResponse<Account> | Account[]>("/accounts"),
        request<ApiListResponse<Category> | Category[]>("/categories"),
      ]);
      const accountItems = Array.isArray(accountsRes) ? accountsRes : accountsRes.items || [];
      const categoryItems = Array.isArray(categoriesRes) ? categoriesRes : categoriesRes.items || [];
      setAccounts(accountItems);
      setCategories(categoryItems);
      if (!confirmAccountId && accountItems.length > 0) {
        setConfirmAccountId(accountItems[0].id);
      }
    } catch (err) {
      setError((err as Error).message || "Failed to load accounts/categories.");
    } finally {
      setLoadingRefs(false);
    }
  }, [confirmAccountId, request]);

  const loadDraft = useCallback(
    async (targetReceiptId: string) => {
      const loaded = await request<ReceiptDraftResponse>(`/receipts/${targetReceiptId}/draft`);
      setDraft(loaded);
      setMerchantName(loaded.merchantName || "");
      setPurchasedAt(loaded.purchasedAt || "");
      setCurrency((loaded.currency || "JPY").toUpperCase());
      setSubtotal(loaded.subtotal != null ? String(loaded.subtotal) : "");
      setTax(loaded.tax != null ? String(loaded.tax) : "");
      setTotal(loaded.total != null ? String(loaded.total) : "");
      setDraftCategoryId(loaded.categorySuggestedId || "");
      if (!confirmCategoryId && loaded.categorySuggestedId) {
        setConfirmCategoryId(loaded.categorySuggestedId);
      }
    },
    [confirmCategoryId, request],
  );

  const refreshReceiptStatus = useCallback(async () => {
    if (!receiptId) return;
    try {
      const res = await request<ReceiptStatusResponse>(`/receipts/${receiptId}`);
      setReceiptDebug(res);
      setReceiptStatus(res.status);
      setLatestJobStatus(res.latestJob?.status || "");
      setLatestJobStage(res.latestJob?.stage || "");
      setLatestJobErrorCode(res.latestJob?.errorCode || "");
      setLatestJobId(res.latestJob?.jobId || "");
      if (res.status === "READY") {
        setIsPolling(false);
        await loadDraft(receiptId);
      } else if (res.status === "FAILED") {
        setIsPolling(false);
      }
    } catch (err) {
      setError((err as Error).message || "Failed to refresh receipt status.");
      setIsPolling(false);
    }
  }, [loadDraft, receiptId, request]);

  useEffect(() => {
    loadRefs();
  }, [loadRefs]);

  useEffect(() => {
    if (!receiptId || !isPolling) return;
    const timer = window.setInterval(() => {
      void refreshReceiptStatus();
    }, 2000);
    void refreshReceiptStatus();
    return () => window.clearInterval(timer);
  }, [isPolling, receiptId, refreshReceiptStatus]);

  useEffect(() => {
    const nextPreviews = files.map((file) => ({
      key: `${file.name}-${file.size}-${file.lastModified}`,
      name: file.name,
      type: file.type || "application/octet-stream",
      size: file.size,
      url: URL.createObjectURL(file),
    }));
    setPreviews(nextPreviews);

    return () => {
      nextPreviews.forEach((preview) => URL.revokeObjectURL(preview.url));
    };
  }, [files]);

  const handleUpload = async () => {
    if (!files.length) {
      setError("Please select at least one file.");
      return;
    }
    setUploading(true);
    setError("");
    setStatus("");
    setConfirmResult(null);
    setDraft(null);
    setReceiptDebug(null);
    try {
      const payload = {
        files: files.map((file) => ({
          fileName: file.name,
          contentType: file.type || "application/octet-stream",
          sizeBytes: file.size,
        })),
      };
      const created = await request<CreateReceiptResponse>("/receipts", {
        method: "POST",
        body: JSON.stringify(payload),
      });

      const uploads = created.uploads || [];
      for (let i = 0; i < uploads.length; i += 1) {
        const upload = uploads[i];
        const currentFile = files[i];
        if (!currentFile) continue;
        const uploadUrl = upload.uploadUrl.startsWith("http") ? upload.uploadUrl : `${API_BASE_URL}${upload.uploadUrl}`;
        const fd = new FormData();
        fd.append("file", currentFile);
        const headers: Record<string, string> = token ? { Authorization: `Bearer ${token}` } : {};
        const res = await fetch(uploadUrl, { method: "POST", headers, body: fd });
        const text = await res.text();
        let responsePayload: unknown = null;
        try {
          responsePayload = text ? JSON.parse(text) : null;
        } catch {
          responsePayload = text;
        }
        if (!res.ok) {
          throw new Error(extractErrorMessage(responsePayload));
        }
      }

      setReceiptId(created.receiptId);
      setReceiptStatus(created.status);
      setStatus(`Uploaded ${files.length} file(s). Receipt ID: ${created.receiptId}`);
    } catch (err) {
      setError((err as Error).message || "Upload failed.");
    } finally {
      setUploading(false);
    }
  };

  const handleProcess = async () => {
    if (!receiptId) {
      setError("Create and upload files first.");
      return;
    }
    setProcessing(true);
    setError("");
    setStatus("");
    setLatestJobStatus("");
    setLatestJobStage("");
    setLatestJobErrorCode("");
    try {
      const res = await request<{ status: string; jobId?: string }>(`/receipts/${receiptId}/process`, {
        method: "POST",
        body: JSON.stringify({ forceReprocess: false }),
      });
      setLatestJobStatus(res.status || "QUEUED");
      setLatestJobId(res.jobId || "");
      setReceiptStatus("PROCESSING");
      setIsPolling(true);
      setStatus("OCR + Gemini job queued. Polling status...");
    } catch (err) {
      setError((err as Error).message || "Failed to start OCR processing.");
    } finally {
      setProcessing(false);
    }
  };

  const handleSaveDraft = async () => {
    if (!draft) return;
    setSavingDraft(true);
    setError("");
    setStatus("");
    try {
      const updatePayload: {
        merchantName?: string;
        purchasedAt?: string;
        currency?: string;
        subtotal?: number;
        tax?: number;
        total?: number;
        categoryId?: string;
      } = {};
      if (merchantName.trim()) updatePayload.merchantName = merchantName.trim();
      if (purchasedAt.trim()) updatePayload.purchasedAt = purchasedAt.trim();
      if (currency.trim()) updatePayload.currency = currency.trim().toUpperCase();
      const subtotalValue = parseNumberOrUndefined(subtotal);
      const taxValue = parseNumberOrUndefined(tax);
      const totalValue = parseNumberOrUndefined(total);
      if (subtotalValue !== undefined) updatePayload.subtotal = subtotalValue;
      if (taxValue !== undefined) updatePayload.tax = taxValue;
      if (totalValue !== undefined) updatePayload.total = totalValue;
      if (draftCategoryId) updatePayload.categoryId = draftCategoryId;

      const updated = await request<ReceiptDraftResponse>(`/drafts/${draft.draftId}`, {
        method: "PATCH",
        body: JSON.stringify(updatePayload),
      });
      setDraft(updated);
      setStatus("Draft updated.");
    } catch (err) {
      setError((err as Error).message || "Failed to update draft.");
    } finally {
      setSavingDraft(false);
    }
  };

  const handleConfirm = async () => {
    if (!draft) return;
    if (!confirmAccountId) {
      setError("Please select an account before confirming.");
      return;
    }
    setConfirming(true);
    setError("");
    setStatus("");
    try {
      const idempotencyKey = generateIdempotencyKey();
      const payload: {
        accountId: string;
        categoryId?: string;
        noteTemplate?: string;
        txnDateOverride?: string;
      } = { accountId: confirmAccountId };
      if (confirmCategoryId) payload.categoryId = confirmCategoryId;
      if (confirmNoteTemplate.trim()) payload.noteTemplate = confirmNoteTemplate.trim();
      if (confirmTxnDateOverride.trim()) payload.txnDateOverride = confirmTxnDateOverride.trim();

      const res = await request<ConfirmDraftResponse>(`/drafts/${draft.draftId}/confirm`, {
        method: "POST",
        headers: { "Idempotency-Key": idempotencyKey },
        body: JSON.stringify(payload),
      });
      setConfirmResult(res);
      setStatus(`Draft confirmed. Transaction ID: ${res.transactionId}`);
      await refreshReceiptStatus();
    } catch (err) {
      setError((err as Error).message || "Failed to confirm draft.");
    } finally {
      setConfirming(false);
    }
  };

  const handleFeedback = async () => {
    if (!receiptId) {
      setError("Create a receipt first.");
      return;
    }
    setSendingFeedback(true);
    setError("");
    setStatus("");
    try {
      await request<{ status: string }>(`/receipts/${receiptId}/feedback`, {
        method: "POST",
        body: JSON.stringify({
          wrongField: feedbackWrongField.trim() || "total",
          correctedValue: feedbackCorrectedValue.trim() || undefined,
          note: feedbackNote.trim() || undefined,
        }),
      });
      setStatus("Feedback submitted.");
      setFeedbackCorrectedValue("");
      setFeedbackNote("");
    } catch (err) {
      setError((err as Error).message || "Failed to submit feedback.");
    } finally {
      setSendingFeedback(false);
    }
  };

  return (
    <ProtectedShell
      title="Receipt OCR"
      description="Upload receipt images, run OCR asynchronously, parse with Gemini, review draft, then confirm to ledger."
      showRouteBreadcrumb={false}
      actions={
        <div className="flex flex-wrap items-center gap-2">
          <Link
            href="/transactions"
            className="inline-flex items-center justify-center rounded-xl border border-slate-200 px-4 py-2 text-sm font-semibold text-slate-700 shadow-sm transition hover:bg-slate-50"
          >
            View Transactions
          </Link>
          <Link
            href="/tools/import-pdf"
            className="inline-flex items-center justify-center rounded-xl border border-slate-200 px-4 py-2 text-sm font-semibold text-slate-700 shadow-sm transition hover:bg-slate-50"
          >
            Open Import PDF
          </Link>
        </div>
      }
    >
      <Breadcrumb items={receiptOcrBreadcrumb("overview")} />

      {error && <div className="mb-4 rounded-lg border border-rose-200 bg-rose-50 px-4 py-3 text-sm text-rose-700">{error}</div>}
      {status && !error && <div className="mb-4 rounded-lg border border-emerald-200 bg-emerald-50 px-4 py-3 text-sm text-emerald-700">{status}</div>}

      <div className="space-y-4">
        <section className="rounded-xl border border-slate-200 bg-white p-6 shadow-sm">
          <h2 className="text-lg font-semibold text-slate-900">1) Upload Receipt Files</h2>
          <p className="mt-1 text-sm text-slate-600">Supported: image files (`jpeg/png`) and PDF/text for fallback extraction.</p>
          <div className="mt-4 space-y-3">
            <input
              type="file"
              multiple
              accept="image/*,.pdf,.txt"
              onChange={(event) => {
                const selected = Array.from(event.target.files || []);
                setFiles(selected);
              }}
              className="block w-full text-sm text-slate-700"
            />
            {files.length > 0 && (
              <ul className="space-y-1 text-xs text-slate-600">
                {files.map((file) => (
                  <li key={`${file.name}-${file.size}`}>- {file.name} ({Math.round(file.size / 1024)} KB)</li>
                ))}
              </ul>
            )}
            {previews.length > 0 && (
              <div className="grid gap-4 md:grid-cols-2">
                {previews.map((preview) => {
                  const isPdf = preview.type.includes("pdf") || preview.name.toLowerCase().endsWith(".pdf");
                  const isImage = preview.type.startsWith("image/");
                  return (
                    <div key={preview.key} className="rounded-lg border border-slate-200 bg-slate-50 p-3">
                      <div className="mb-2 text-xs text-slate-600">
                        <div className="font-semibold text-slate-800">{preview.name}</div>
                        <div>{preview.type || "unknown type"}</div>
                        <div>{Math.round(preview.size / 1024)} KB</div>
                      </div>
                      {isImage && (
                        <img
                          src={preview.url}
                          alt={preview.name}
                          className="max-h-80 w-full rounded border border-slate-200 bg-white object-contain"
                        />
                      )}
                      {isPdf && (
                        <iframe
                          src={preview.url}
                          title={preview.name}
                          className="h-96 w-full rounded border border-slate-200 bg-white"
                        />
                      )}
                      {!isImage && !isPdf && (
                        <a
                          href={preview.url}
                          target="_blank"
                          rel="noreferrer"
                          className="inline-flex rounded-lg border border-slate-300 bg-white px-3 py-2 text-xs font-semibold text-slate-700 hover:bg-slate-100"
                        >
                          Open file preview
                        </a>
                      )}
                    </div>
                  );
                })}
              </div>
            )}
            <button
              type="button"
              onClick={() => void handleUpload()}
              disabled={uploading || files.length === 0 || loadingRefs}
              className="rounded-xl bg-blue-600 px-4 py-2 text-sm font-semibold text-white shadow-sm transition hover:bg-blue-700 disabled:cursor-not-allowed disabled:opacity-60"
            >
              {uploading ? "Uploading..." : "Create Receipt & Upload"}
            </button>
            {receiptId && (
              <p className="text-xs text-slate-600">
                Receipt ID: <span className="font-mono">{receiptId}</span>
              </p>
            )}
          </div>
        </section>

        <section className="rounded-xl border border-slate-200 bg-white p-6 shadow-sm">
          <h2 className="text-lg font-semibold text-slate-900">2) OCR + Gemini Processing (Async)</h2>
          <p className="mt-1 text-sm text-slate-600">Pipeline: FE upload → backend queue → OCR service → backend → Gemini → draft save.</p>
          <div className="mt-4 flex flex-wrap items-center gap-2">
            <button
              type="button"
              onClick={() => void handleProcess()}
              disabled={!receiptId || processing}
              className="rounded-xl bg-indigo-600 px-4 py-2 text-sm font-semibold text-white shadow-sm transition hover:bg-indigo-700 disabled:cursor-not-allowed disabled:opacity-60"
            >
              {processing ? "Queueing..." : "Start OCR + Gemini Job"}
            </button>
            <button
              type="button"
              onClick={() => void refreshReceiptStatus()}
              disabled={!receiptId}
              className="rounded-xl border border-slate-200 px-4 py-2 text-sm font-semibold text-slate-700 shadow-sm transition hover:bg-slate-50 disabled:cursor-not-allowed disabled:opacity-60"
            >
              Refresh Status
            </button>
            {isPolling && <span className="text-xs text-slate-500">Polling every 2s...</span>}
          </div>

          <dl className="mt-4 grid gap-2 text-sm text-slate-700 md:grid-cols-2">
            <div>
              <dt className="text-slate-500">Receipt Status</dt>
              <dd className="font-semibold">{receiptStatus || "—"}</dd>
            </div>
            <div>
              <dt className="text-slate-500">Latest Job</dt>
              <dd className="font-semibold">{receiptDebug?.latestJob?.stageLabel || formatJobProgress(latestJobStage, latestJobStatus)}</dd>
            </div>
            <div className="md:col-span-2">
              <dt className="text-slate-500">Job ID</dt>
              <dd className="font-mono text-xs">{latestJobId || "—"}</dd>
            </div>
            <div>
              <dt className="text-slate-500">Stage Code</dt>
              <dd className="font-mono text-xs">{latestJobStage || "—"}</dd>
            </div>
            <div>
              <dt className="text-slate-500">Error Code</dt>
              <dd className="font-mono text-xs">{latestJobErrorCode || "—"}</dd>
            </div>
          </dl>

          {receiptDebug && (
            <div className="mt-6 space-y-4 rounded-xl border border-slate-200 bg-slate-50 p-4">
              <div>
                <h3 className="text-sm font-semibold text-slate-900">OCR + Gemini Debug</h3>
                <p className="mt-1 text-xs text-slate-500">
                  Raw OCR text and Gemini parse payload from backend. This view is for debugging and does not create transactions.
                </p>
              </div>

              <dl className="grid gap-2 text-xs text-slate-700 md:grid-cols-3">
                <div>
                  <dt className="text-slate-500">OCR Engine</dt>
                  <dd className="font-medium">{receiptDebug.ocrEngine || "—"}</dd>
                </div>
                <div>
                  <dt className="text-slate-500">OCR Version</dt>
                  <dd className="font-medium">{receiptDebug.ocrVersion || "—"}</dd>
                </div>
                <div>
                  <dt className="text-slate-500">Confidence</dt>
                  <dd className="font-medium">
                    {receiptDebug.latestJob?.confidenceScore != null ? receiptDebug.latestJob.confidenceScore.toFixed(4) : "—"}
                  </dd>
                </div>
              </dl>

              {receiptDebug.latestJob?.errorMessage && (
                <div className="rounded-lg border border-rose-200 bg-rose-50 p-3 text-xs text-rose-800">
                  <span className="font-semibold">Latest Error:</span>{" "}
                  {[receiptDebug.latestJob.errorCode, receiptDebug.latestJob.errorMessage].filter(Boolean).join(" — ")}
                </div>
              )}

              <label className="block space-y-1">
                <span className="text-xs font-semibold text-slate-700">Raw OCR Text</span>
                <textarea
                  readOnly
                  value={receiptDebug.ocrText || ""}
                  rows={14}
                  className="w-full rounded-lg border border-slate-300 bg-white px-3 py-2 font-mono text-xs text-slate-800"
                />
              </label>

              <label className="block space-y-1">
                <span className="text-xs font-semibold text-slate-700">Gemini Parsed JSON</span>
                <textarea
                  readOnly
                  value={receiptDebug.latestJob?.parsedJson || ""}
                  rows={12}
                  className="w-full rounded-lg border border-slate-300 bg-white px-3 py-2 font-mono text-xs text-slate-800"
                />
              </label>

              <label className="block space-y-1">
                <span className="text-xs font-semibold text-slate-700">Raw Gemini Payload</span>
                <textarea
                  readOnly
                  value={receiptDebug.latestJob?.rawLlmOutput || ""}
                  rows={12}
                  className="w-full rounded-lg border border-slate-300 bg-white px-3 py-2 font-mono text-xs text-slate-800"
                />
              </label>
            </div>
          )}
        </section>

        <section className="rounded-xl border border-slate-200 bg-white p-6 shadow-sm">
          <div className="flex items-center justify-between gap-3">
            <h2 className="text-lg font-semibold text-slate-900">3) Review Draft</h2>
            {receiptId && (
              <button
                type="button"
                onClick={() => void loadDraft(receiptId)}
                className="rounded-lg border border-slate-200 px-3 py-1.5 text-sm font-semibold text-slate-700 hover:bg-slate-50"
              >
                Reload Draft
              </button>
            )}
          </div>

          {!draft && <p className="mt-3 text-sm text-slate-500">No draft loaded yet. Process a receipt to generate draft.</p>}

          {draft && (
            <div className="mt-4 space-y-4">
              <div className="grid gap-3 md:grid-cols-2">
                <label className="space-y-1 text-sm text-slate-700">
                  <span className="font-semibold">Merchant</span>
                  <input
                    value={merchantName}
                    onChange={(event) => setMerchantName(event.target.value)}
                    className="w-full rounded-lg border border-slate-300 px-3 py-2"
                  />
                </label>
                <label className="space-y-1 text-sm text-slate-700">
                  <span className="font-semibold">Date</span>
                  <input
                    type="date"
                    value={purchasedAt}
                    onChange={(event) => setPurchasedAt(event.target.value)}
                    className="w-full rounded-lg border border-slate-300 px-3 py-2"
                  />
                </label>
                <label className="space-y-1 text-sm text-slate-700">
                  <span className="font-semibold">Currency</span>
                  <input
                    value={currency}
                    onChange={(event) => setCurrency(event.target.value.toUpperCase())}
                    className="w-full rounded-lg border border-slate-300 px-3 py-2"
                  />
                </label>
                <label className="space-y-1 text-sm text-slate-700">
                  <span className="font-semibold">Category (draft)</span>
                  <select
                    value={draftCategoryId}
                    onChange={(event) => setDraftCategoryId(event.target.value)}
                    className="w-full rounded-lg border border-slate-300 px-3 py-2"
                  >
                    <option value="">Unassigned</option>
                    {categories.map((cat) => (
                      <option key={cat.id} value={cat.id}>
                        {cat.name} ({cat.type})
                      </option>
                    ))}
                  </select>
                </label>
                <label className="space-y-1 text-sm text-slate-700">
                  <span className="font-semibold">Subtotal</span>
                  <input
                    value={subtotal}
                    onChange={(event) => setSubtotal(event.target.value)}
                    className="w-full rounded-lg border border-slate-300 px-3 py-2"
                  />
                </label>
                <label className="space-y-1 text-sm text-slate-700">
                  <span className="font-semibold">Tax</span>
                  <input
                    value={tax}
                    onChange={(event) => setTax(event.target.value)}
                    className="w-full rounded-lg border border-slate-300 px-3 py-2"
                  />
                </label>
                <label className="space-y-1 text-sm text-slate-700 md:col-span-2">
                  <span className="font-semibold">Total</span>
                  <input
                    value={total}
                    onChange={(event) => setTotal(event.target.value)}
                    className="w-full rounded-lg border border-slate-300 px-3 py-2"
                  />
                </label>
              </div>

              <div className="flex flex-wrap items-center gap-2">
                <button
                  type="button"
                  onClick={() => void handleSaveDraft()}
                  disabled={savingDraft}
                  className="rounded-xl bg-slate-900 px-4 py-2 text-sm font-semibold text-white shadow-sm transition hover:bg-slate-800 disabled:cursor-not-allowed disabled:opacity-60"
                >
                  {savingDraft ? "Saving..." : "Save Draft"}
                </button>
                <span className="text-xs text-slate-500">Draft ID: <span className="font-mono">{draft.draftId}</span></span>
              </div>

              {draft.warnings.length > 0 && (
                <div className="rounded-lg border border-amber-200 bg-amber-50 p-3">
                  <p className="text-sm font-semibold text-amber-900">Warnings</p>
                  <ul className="mt-2 list-disc pl-5 text-xs text-amber-800">
                    {draft.warnings.map((warning, idx) => (
                      <li key={`${warning.code}-${idx}`}>
                        {warning.code}: {warning.message}
                      </li>
                    ))}
                  </ul>
                </div>
              )}

              {draft.items.length > 0 && (
                <div className="rounded-lg border border-slate-200 p-3">
                  <p className="text-sm font-semibold text-slate-900">Parsed Items</p>
                  <div className="mt-2 overflow-x-auto">
                    <table className="min-w-full text-xs">
                      <thead className="bg-slate-50 text-slate-600">
                        <tr>
                          <th className="px-2 py-1 text-left">Name</th>
                          <th className="px-2 py-1 text-right">Qty</th>
                          <th className="px-2 py-1 text-right">Unit</th>
                          <th className="px-2 py-1 text-right">Amount</th>
                        </tr>
                      </thead>
                      <tbody className="divide-y divide-slate-200">
                        {draft.items.map((item, idx) => (
                          <tr key={`${item.name}-${idx}`}>
                            <td className="px-2 py-1">{item.name}</td>
                            <td className="px-2 py-1 text-right">{item.qty ?? "—"}</td>
                            <td className="px-2 py-1 text-right">{item.unitPrice ?? "—"}</td>
                            <td className="px-2 py-1 text-right">{item.amount}</td>
                          </tr>
                        ))}
                      </tbody>
                    </table>
                  </div>
                </div>
              )}
            </div>
          )}
        </section>

        <section className="rounded-xl border border-slate-200 bg-white p-6 shadow-sm">
          <h2 className="text-lg font-semibold text-slate-900">4) Confirm to Ledger</h2>
          <div className="mt-4 grid gap-3 md:grid-cols-2">
            <label className="space-y-1 text-sm text-slate-700">
              <span className="font-semibold">Account</span>
              <select
                value={confirmAccountId}
                onChange={(event) => setConfirmAccountId(event.target.value)}
                className="w-full rounded-lg border border-slate-300 px-3 py-2"
              >
                <option value="">Select account</option>
                {accounts.map((acc) => (
                  <option key={acc.id} value={acc.id}>
                    {acc.name} ({acc.currency})
                  </option>
                ))}
              </select>
            </label>

            <label className="space-y-1 text-sm text-slate-700">
              <span className="font-semibold">Category (optional)</span>
              <select
                value={confirmCategoryId}
                onChange={(event) => setConfirmCategoryId(event.target.value)}
                className="w-full rounded-lg border border-slate-300 px-3 py-2"
              >
                <option value="">Use draft category</option>
                {categories.map((cat) => (
                  <option key={cat.id} value={cat.id}>
                    {cat.name} ({cat.type})
                  </option>
                ))}
              </select>
            </label>

            <label className="space-y-1 text-sm text-slate-700 md:col-span-2">
              <span className="font-semibold">Note template</span>
              <input
                value={confirmNoteTemplate}
                onChange={(event) => setConfirmNoteTemplate(event.target.value)}
                className="w-full rounded-lg border border-slate-300 px-3 py-2"
              />
            </label>

            <label className="space-y-1 text-sm text-slate-700 md:col-span-2">
              <span className="font-semibold">Transaction date override (optional)</span>
              <input
                type="date"
                value={confirmTxnDateOverride}
                onChange={(event) => setConfirmTxnDateOverride(event.target.value)}
                className="w-full rounded-lg border border-slate-300 px-3 py-2"
              />
            </label>
          </div>

          <div className="mt-4 flex flex-wrap items-center gap-2">
            <button
              type="button"
              onClick={() => void handleConfirm()}
              disabled={!draft || confirming || !confirmAccountId}
              className="rounded-xl bg-emerald-600 px-4 py-2 text-sm font-semibold text-white shadow-sm transition hover:bg-emerald-700 disabled:cursor-not-allowed disabled:opacity-60"
            >
              {confirming ? "Confirming..." : "Confirm Draft"}
            </button>
            {confirmResult && (
              <p className="text-xs text-slate-600">
                Confirmed transaction: <span className="font-mono">{confirmResult.transactionId}</span>
              </p>
            )}
          </div>
        </section>

        <section className="rounded-xl border border-slate-200 bg-white p-6 shadow-sm">
          <h2 className="text-lg font-semibold text-slate-900">5) Feedback</h2>
          <p className="mt-1 text-sm text-slate-600">Report OCR mistakes to improve parsing quality.</p>
          <div className="mt-4 grid gap-3 md:grid-cols-2">
            <label className="space-y-1 text-sm text-slate-700">
              <span className="font-semibold">Wrong field</span>
              <input
                value={feedbackWrongField}
                onChange={(event) => setFeedbackWrongField(event.target.value)}
                className="w-full rounded-lg border border-slate-300 px-3 py-2"
              />
            </label>
            <label className="space-y-1 text-sm text-slate-700">
              <span className="font-semibold">Corrected value</span>
              <input
                value={feedbackCorrectedValue}
                onChange={(event) => setFeedbackCorrectedValue(event.target.value)}
                className="w-full rounded-lg border border-slate-300 px-3 py-2"
              />
            </label>
            <label className="space-y-1 text-sm text-slate-700 md:col-span-2">
              <span className="font-semibold">Note</span>
              <textarea
                value={feedbackNote}
                onChange={(event) => setFeedbackNote(event.target.value)}
                rows={3}
                className="w-full rounded-lg border border-slate-300 px-3 py-2"
              />
            </label>
          </div>
          <div className="mt-4">
            <button
              type="button"
              onClick={() => void handleFeedback()}
              disabled={sendingFeedback || !receiptId}
              className="rounded-xl border border-slate-300 px-4 py-2 text-sm font-semibold text-slate-700 transition hover:bg-slate-50 disabled:cursor-not-allowed disabled:opacity-60"
            >
              {sendingFeedback ? "Sending..." : "Send Feedback"}
            </button>
          </div>
        </section>
      </div>
    </ProtectedShell>
  );
}
