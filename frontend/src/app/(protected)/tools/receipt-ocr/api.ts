import { extractErrorMessage, type Translate } from "../../../../lib/api-error";
import { localizedBffFetch } from "../../../../lib/bff-fetch";

export type ReceiptListItem = {
  receiptId: string;
  uploadedAt?: string | null;
  receiptStatus: string;
  merchantPreview?: string | null;
  totalPreview?: string | number | null;
  currencyPreview?: string | null;
  previewUrl?: string | null;
  previewUrlExpiresAt?: string | null;
  retryable: boolean;
};

export type ReceiptListResponse = {
  items: ReceiptListItem[];
  nextCursor?: string | null;
};

export type ReceiptDetailResponse = {
  receiptId: string;
  receiptStatus: string;
  processingStage?: string | null;
  uploadedAt?: string | null;
  file: { fileName: string; contentType: string; sizeBytes: number };
  preview?: { url: string; expiresAt: string; contentType: string } | null;
  warnings: Array<{ code: string; message: string }>;
  error?: { code: string; message?: string | null } | null;
  draftSummary?: {
    draftId: string;
    merchantName?: string | null;
    total?: string | number | null;
    currency?: string | null;
    updatedAt: string;
  } | null;
  confirmedTransactionId?: string | null;
  retryable: boolean;
  latestJob?: {
    jobId: string;
    jobStatus: string;
    stage: string;
    attemptNo: number;
    errorCode?: string | null;
    errorMessage?: string | null;
    startedAt?: string | null;
    finishedAt?: string | null;
  } | null;
};

export type ReceiptDraftResponse = {
  draftId: string;
  receiptId: string;
  merchantName?: string | null;
  purchasedAt?: string | null;
  currency?: string | null;
  subtotal?: number | null;
  tax?: number | null;
  total?: number | null;
  categoryId?: string | null;
  items: Array<{ name: string; qty?: number | null; unitPrice?: number | null; amount: number }>;
  warnings: Array<{ code: string; message: string }>;
  confidenceScore?: number | null;
  version: number;
  updatedAt: string;
  editable: boolean;
};

export type RegisterUploadResponse = {
  receiptId: string;
  receiptStatus: string;
  upload: { method: string; url: string; contentType: string };
  expiresAt: string;
};

export type UploadBinaryResponse = {
  receiptId: string;
  receiptStatus: string;
  processingStage: string;
  uploadedAt: string;
};

export type RetryReceiptResponse = {
  receiptId: string;
  receiptStatus: string;
  processingStage: string;
  jobId: string;
  attemptNo: number;
};

export type ConfirmDraftResponse = {
  transactionId: string;
  draftId: string;
  receiptId: string;
  receiptStatus: string;
};

export type Account = { id: string; name: string; currency: string };
export type Category = { id: string; name: string; type: string };
export type ApiListResponse<T> = { items?: T[] };

export async function requestJson<T>(path: string, t: Translate, options?: RequestInit): Promise<T> {
  const headers = new Headers(options?.headers || {});
  if (!(options?.body instanceof FormData) && !headers.has("Content-Type")) headers.set("Content-Type", "application/json");
  const res = await localizedBffFetch(t, toBffUrl(path), { ...options, headers });
  const text = await res.text();
  let payload: unknown = null;
  try {
    payload = text ? JSON.parse(text) : null;
  } catch {
    payload = text;
  }
  if (!res.ok) throw new Error(extractErrorMessage(payload, t));
  return payload as T;
}

export function toBffUrl(path: string): string {
  const parsed = new URL(path, "http://backend.local");
  const pathname = parsed.pathname.startsWith("/api/") ? parsed.pathname.slice(4) : parsed.pathname;
  const normalized = pathname.startsWith("/") ? pathname : `/${pathname}`;
  return `/api/bff${normalized}${parsed.search}${parsed.hash}`;
}

export function getOrCreateIdempotencyKey(currentKey: string, generator: () => string): string {
  return currentKey || generator();
}

export function generateIdempotencyKey() {
  if (typeof crypto !== "undefined" && "randomUUID" in crypto) {
    return crypto.randomUUID();
  }
  return `${Date.now()}-${Math.random()}`;
}
