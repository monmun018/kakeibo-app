import { getAccessToken } from "../../../lib/auth-client";

export type ApiError = { error?: { code?: string; message?: string }; code?: string; message?: string };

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

export const API_BASE_URL = (process.env.NEXT_PUBLIC_API_BASE_URL ?? "/api").trim().replace(/\/+$/, "");

export function extractErrorMessage(payload: unknown): string {
  if (!payload) return "Request failed. The server did not return a response.";
  if (typeof payload === "string") return payload;
  if (typeof payload === "object") {
    const err = payload as ApiError;
    if (err.error) return [err.error.code, err.error.message].filter(Boolean).join(" — ") || "Request failed.";
    return [err.code, err.message].filter(Boolean).join(" — ") || "Request failed.";
  }
  return "Request failed.";
}

export function getAuthToken(): string {
  if (typeof window === "undefined") return "";
  return getAccessToken();
}

export async function requestJson<T>(path: string, options?: RequestInit): Promise<T> {
  const headers = new Headers(options?.headers || {});
  const token = getAuthToken();
  if (token) headers.set("Authorization", `Bearer ${token}`);
  if (!(options?.body instanceof FormData) && !headers.has("Content-Type")) headers.set("Content-Type", "application/json");
  const res = await fetch(toApiUrl(path), { ...options, headers });
  const text = await res.text();
  let payload: unknown = null;
  try {
    payload = text ? JSON.parse(text) : null;
  } catch {
    payload = text;
  }
  if (!res.ok) throw new Error(extractErrorMessage(payload));
  return payload as T;
}

export function toApiUrl(path: string): string {
  if (path.startsWith("http://") || path.startsWith("https://")) return path;
  const normalized = path.startsWith("/") ? path : `/${path}`;
  return `${API_BASE_URL}${normalized}`;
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
