import { bffRequest } from "../../lib/bff-request";
import type {
  ReceiptCapabilities,
  ReceiptDetail,
  ReceiptDraft,
  ReceiptDraftPatch,
  ReceiptFilter,
  ReceiptSnapshot,
  ReceiptSummary,
  UploadAssetDeclaration,
  UploadIntentResponse,
} from "./model";

export function fetchReceiptCapabilities(): Promise<ReceiptCapabilities> {
  return bffRequest("/receipts/capabilities");
}
export interface ReceiptPageResponse {
  items: ReceiptSummary[];
  nextCursor: string | null;
  statusCounts?: Record<string, number>;
}

export type ReceiptListResult = ReceiptSummary[] & {
  nextCursor?: string | null;
  statusCounts?: Record<string, number>;
};

export async function fetchReceipts(
  filter: ReceiptFilter = "REVIEW_READY",
  cursor?: string | null,
  limit?: number,
): Promise<ReceiptListResult> {
  const params = new URLSearchParams();
  if (filter && filter !== "ALL") {
    params.set("filter", filter);
  }
  if (cursor) {
    params.set("cursor", cursor);
  }
  if (limit) {
    params.set("limit", String(limit));
  }
  const query = params.toString() ? `?${params.toString()}` : "";
  const res = await bffRequest<
    ReceiptListResponse | Array<ReceiptListResponse["items"][number] | ReceiptSummary>
  >(`/receipts${query}`);
  const list = Array.isArray(res) ? res : res && Array.isArray(res.items) ? res.items : [];
  const mapped: ReceiptListResult = list.map((item) => {
    if ("id" in item) return item;
    const preview =
      item.previewUrl && !item.fileName?.toLowerCase().endsWith(".pdf")
        ? new URL(toReceiptBffUrl(item.previewUrl), "http://bff.local")
        : null;
    preview?.searchParams.set("thumbnail", "1");
    return {
      id: item.receiptId,
      status: item.receiptStatus as ReceiptSummary["status"],
      version: 1,
      fileName: item.fileName ?? "",
      merchantName: item.merchantPreview ?? null,
      totalAmount: item.totalPreview == null ? null : String(item.totalPreview),
      currency: item.currencyPreview ?? null,
      transactionDate: item.transactionDate ?? null,
      thumbnailUrl: preview ? preview.pathname + preview.search : null,
      transactionId: item.confirmedTransactionId ?? null,
      availableActions: [],
      createdAt: item.uploadedAt ?? "",
      updatedAt: item.uploadedAt ?? "",
    };
  });
  if (!Array.isArray(res)) {
    mapped.statusCounts = res.statusCounts;
    mapped.nextCursor = res.nextCursor;
  }
  return mapped;
}
export function fetchReceiptDetail(id: string): Promise<ReceiptDetail> {
  return bffRequest(`/receipts/${encodeURIComponent(id)}`);
}
export function patchReceiptDraft(
  id: string,
  version: number,
  patch: ReceiptDraftPatch,
  key: string,
): Promise<ReceiptDraft> {
  return bffRequest(`/receipts/${encodeURIComponent(id)}/draft`, {
    method: "PATCH",
    headers: { "X-Expected-Version": String(version), "X-Idempotency-Key": key },
    json: patch,
  });
}
export function confirmReceipt(
  id: string,
  version: number,
  snapshot: ReceiptSnapshot,
  key: string,
): Promise<{ transactionId: string }> {
  return bffRequest(`/receipts/${encodeURIComponent(id)}/confirm`, {
    method: "POST",
    headers: { "X-Expected-Version": String(version), "X-Idempotency-Key": key },
    json: snapshot,
  });
}
export function createUploadManifest(
  assets: UploadAssetDeclaration[],
  key: string,
  allowDuplicate = false,
): Promise<UploadIntentResponse> {
  return bffRequest("/receipts/upload-manifest", {
    method: "POST",
    headers: { "X-Idempotency-Key": key },
    json: { assets, allowDuplicate },
  });
}
export function completeUpload(receiptId: string, intentId: string): Promise<ReceiptSummary> {
  return bffRequest(
    `/receipts/${encodeURIComponent(receiptId)}/assets/${encodeURIComponent(intentId)}/complete`,
    { method: "POST" },
  );
}
export type ReceiptUploadErrorCode =
  | "network"
  | "timeout"
  | "too_large"
  | "unauthorized"
  | "server_busy"
  | "invalid"
  | "unknown";

export class ReceiptUploadError extends Error {
  readonly code: ReceiptUploadErrorCode;
  readonly status?: number;

  constructor(code: ReceiptUploadErrorCode, message: string, status?: number) {
    super(message);
    this.name = "ReceiptUploadError";
    this.code = code;
    this.status = status;
  }
}

export function classifyUploadHttpStatus(status: number): ReceiptUploadErrorCode {
  if (status === 413) return "too_large";
  if (status === 401) return "unauthorized";
  if (status === 408 || status === 504) return "timeout";
  if (status === 502 || status === 503) return "server_busy";
  if (status === 400 || status === 422) return "invalid";
  return "unknown";
}

export type UploadAssetBinaryOptions = {
  onTransferComplete?: () => void;
  timeoutMs?: number;
};

const DEFAULT_UPLOAD_XHR_TIMEOUT_MS = 65_000;

export function uploadAssetBinary(
  receiptId: string,
  intentId: string,
  file: File,
  onProgress?: (loaded: number, total: number) => void,
  signal?: AbortSignal,
  options?: UploadAssetBinaryOptions,
): Promise<{ receiptId: string; intentId: string; status: string }> {
  const formData = new FormData();
  formData.append("file", file);

  if (signal?.aborted) {
    return Promise.reject(new DOMException("Aborted", "AbortError"));
  }

  if (!onProgress || typeof XMLHttpRequest === "undefined") {
    return bffRequest<{ receiptId: string; intentId: string; status: string }>(
      `/receipts/${encodeURIComponent(receiptId)}/assets/${encodeURIComponent(intentId)}/binary`,
      {
        method: "POST",
        body: formData,
        signal,
      },
    ).then((res) => {
      options?.onTransferComplete?.();
      return res;
    });
  }

  return new Promise((resolve, reject) => {
    const xhr = new XMLHttpRequest();
    let settled = false;
    const rejectOnce = (error: unknown) => {
      if (settled) return;
      settled = true;
      reject(error);
    };
    const resolveOnce = (value: { receiptId: string; intentId: string; status: string }) => {
      if (settled) return;
      settled = true;
      resolve(value);
    };
    const handleAbort = () => {
      xhr.abort();
      rejectOnce(new DOMException("Aborted", "AbortError"));
    };
    const cleanup = () => {
      if (signal) signal.removeEventListener("abort", handleAbort);
    };

    xhr.open(
      "POST",
      `/api/bff/receipts/${encodeURIComponent(receiptId)}/assets/${encodeURIComponent(intentId)}/binary`,
    );
    xhr.setRequestHeader("Accept", "application/json");
    xhr.timeout = options?.timeoutMs ?? DEFAULT_UPLOAD_XHR_TIMEOUT_MS;

    if (signal) {
      signal.addEventListener("abort", handleAbort, { once: true });
    }

    if (xhr.upload) {
      xhr.upload.onprogress = (event) => {
        if (event.lengthComputable) {
          onProgress(event.loaded, event.total);
        }
      };
      xhr.upload.onloadend = () => {
        if (!settled && !signal?.aborted) {
          options?.onTransferComplete?.();
        }
      };
    }

    xhr.onload = () => {
      cleanup();
      if (xhr.status >= 200 && xhr.status < 300) {
        try {
          resolveOnce(JSON.parse(xhr.responseText));
        } catch {
          resolveOnce({ receiptId, intentId, status: "UPLOADED" });
        }
      } else {
        const code = classifyUploadHttpStatus(xhr.status);
        try {
          const errJson = JSON.parse(xhr.responseText);
          rejectOnce(
            new ReceiptUploadError(
              code,
              errJson.message || errJson.error || `Upload failed with status ${xhr.status}`,
              xhr.status,
            ),
          );
        } catch {
          rejectOnce(new ReceiptUploadError(code, `Upload failed with status ${xhr.status}`, xhr.status));
        }
      }
    };

    xhr.onabort = () => {
      cleanup();
      rejectOnce(new DOMException("Aborted", "AbortError"));
    };
    xhr.ontimeout = () => {
      cleanup();
      rejectOnce(new ReceiptUploadError("timeout", "Upload timed out"));
    };
    xhr.onerror = () => {
      cleanup();
      rejectOnce(new ReceiptUploadError("network", "Network error during file upload"));
    };
    xhr.send(formData);
  });
}
export function cancelReceipt(receiptId: string, key: string): Promise<ReceiptSummary> {
  return bffRequest(`/receipts/${encodeURIComponent(receiptId)}/cancel`, {
    method: "POST",
    headers: { "X-Idempotency-Key": key },
  });
}
import type {
  ConfirmDraftInput,
  ConfirmDraftResponse,
  ListReceiptsParams,
  ReceiptDetailResponse,
  ReceiptDraftResponse,
  ReceiptListResponse,
  RegisterUploadInput,
  RegisterUploadResponse,
  RetryReceiptResponse,
  UpdateDraftInput,
  UploadBinaryResponse,
} from "./model";

export async function listReceipts(params?: ListReceiptsParams): Promise<ReceiptListResponse> {
  const searchParams = new URLSearchParams();
  const limit = params?.limit ?? 20;
  searchParams.set("limit", String(limit));
  if (params?.cursor) {
    searchParams.set("cursor", params.cursor);
  }
  return bffRequest<ReceiptListResponse>(`/receipts?${searchParams.toString()}`);
}

export async function registerReceiptUpload(input: RegisterUploadInput): Promise<RegisterUploadResponse> {
  return bffRequest<RegisterUploadResponse>("/receipts/uploads/register", {
    method: "POST",
    json: input,
  });
}

export async function uploadReceiptBinary(uploadUrl: string, file: File): Promise<UploadBinaryResponse> {
  const formData = new FormData();
  formData.append("file", file);

  const cleanPath = uploadUrl.startsWith("/api/bff") ? uploadUrl.slice(8) : uploadUrl;
  return bffRequest<UploadBinaryResponse>(cleanPath, {
    method: "POST",
    body: formData,
  });
}

export async function getReceipt(receiptId: string): Promise<ReceiptDetailResponse> {
  return bffRequest<ReceiptDetailResponse>(`/receipts/${encodeURIComponent(receiptId)}`);
}

export async function getReceiptDraft(receiptId: string): Promise<ReceiptDraftResponse> {
  return bffRequest<ReceiptDraftResponse>(`/receipts/${encodeURIComponent(receiptId)}/draft`);
}

export async function updateReceiptDraft(
  draftId: string,
  input: UpdateDraftInput,
): Promise<ReceiptDraftResponse> {
  return bffRequest<ReceiptDraftResponse>(`/drafts/${encodeURIComponent(draftId)}`, {
    method: "PATCH",
    json: input,
  });
}

export async function retryReceipt(receiptId: string): Promise<RetryReceiptResponse> {
  return bffRequest<RetryReceiptResponse>(`/receipts/${encodeURIComponent(receiptId)}/retry`, {
    method: "POST",
  });
}

export async function confirmReceiptDraft(
  draftId: string,
  input: ConfirmDraftInput,
  idempotencyKey?: string,
): Promise<ConfirmDraftResponse> {
  const headers: Record<string, string> = {};
  if (idempotencyKey) {
    headers["Idempotency-Key"] = idempotencyKey;
  }
  return bffRequest<ConfirmDraftResponse>(`/drafts/${encodeURIComponent(draftId)}/confirm`, {
    method: "POST",
    headers: Object.keys(headers).length > 0 ? headers : undefined,
    json: input,
  });
}

export function toReceiptBffUrl(path: string): string {
  const parsed = new URL(path, "http://backend.local");
  const pathname = parsed.pathname.startsWith("/api/") ? parsed.pathname.slice(4) : parsed.pathname;
  const normalized = pathname.startsWith("/") ? pathname : `/${pathname}`;
  return `/api/bff${normalized}${parsed.search}${parsed.hash}`;
}

export const toBffUrl = toReceiptBffUrl;

export function getOrCreateIdempotencyKey(currentKey: string, generator: () => string): string {
  return currentKey || generator();
}

export function generateIdempotencyKey(): string {
  if (typeof crypto !== "undefined" && "randomUUID" in crypto) {
    return crypto.randomUUID();
  }
  return `${Date.now()}-${Math.random()}`;
}

export async function requestJson<T>(path: string, _t?: unknown, options?: RequestInit): Promise<T> {
  const { body, headers, method } = options ?? {};
  const headerObj: Record<string, string> = {};
  if (headers) {
    new Headers(headers).forEach((v, k) => {
      headerObj[k] = v;
    });
  }

  const cleanPath = path.startsWith("/api/bff") ? path.slice(8) : path;

  if (body instanceof FormData) {
    return bffRequest<T>(cleanPath, {
      method,
      headers: Object.keys(headerObj).length > 0 ? headerObj : undefined,
      body,
    });
  }

  let jsonPayload: unknown = undefined;
  if (typeof body === "string") {
    try {
      jsonPayload = JSON.parse(body);
    } catch {
      // not JSON string
    }
  }

  if (jsonPayload !== undefined) {
    return bffRequest<T>(cleanPath, {
      method,
      headers: Object.keys(headerObj).length > 0 ? headerObj : undefined,
      json: jsonPayload,
    });
  }

  return bffRequest<T>(cleanPath, {
    method,
    headers: Object.keys(headerObj).length > 0 ? headerObj : undefined,
    body: body as BodyInit,
  });
}
