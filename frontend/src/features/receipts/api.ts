import { bffRequest } from "../../lib/bff-request";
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

export async function requestJson<T>(
  path: string,
  _t?: unknown,
  options?: RequestInit,
): Promise<T> {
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
