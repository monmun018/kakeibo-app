import { presentApiError, type Translate } from "../../lib/api-error";
import { bffFetch } from "../../lib/bff-fetch";
import type { BulkCandidateAction, BulkCandidateResponse, CandidateActionResponse, CandidateReview, CandidateStatus, CreateRunResponse, MailCandidate, MailCandidatePage, MailImportAccount, MailImportCategory, MailImportConnection, MailImportRange, MailImportRun, VerificationCheck, VerificationRedirect } from "./mail-import-types";

async function request<T>(path: string, init?: RequestInit): Promise<T> {
  const headers = new Headers(init?.headers);
  if (init?.body && !headers.has("Content-Type")) headers.set("Content-Type", "application/json");
  const response = await bffFetch(`/api/bff/mail-import${path}`, { ...init, headers });
  const payload = await response.json().catch(() => null);
  if (!response.ok) throw Object.assign(new Error(), payload?.error || payload || {});
  return payload as T;
}

async function referenceRequest<T>(path: string): Promise<T> {
  const response = await bffFetch(`/api/bff${path}`);
  const payload = await response.json().catch(() => null);
  if (!response.ok) throw Object.assign(new Error(), payload?.error || payload || {});
  return payload as T;
}

export const getConnection = () => request<MailImportConnection>("/connection");
export const createConnection = () => request<MailImportConnection>("/connection", { method: "POST" });
export const checkVerification = () => request<VerificationCheck>("/connection/verification/check", { method: "POST" });
export const openVerification = (sessionId: string) => request<VerificationRedirect>(`/verification/${encodeURIComponent(sessionId)}/open`, { method: "POST" });
export const setupComplete = () => request<void>("/connection/setup-complete", { method: "POST" });
export const createRun = (range: MailImportRange) => request<CreateRunResponse>("/runs", { method: "POST", body: JSON.stringify({ range }) });
export const getRun = (runId: string) => request<MailImportRun>(`/runs/${encodeURIComponent(runId)}`);
export const listRuns = (page = 0, size = 20) => request<{ items: MailImportRun[]; page: number; size: number }>(`/runs?page=${page}&size=${size}`);
export const listCandidates = ({ status = "PENDING_REVIEW", sort = "transactionDate,desc", cursor, limit = 50 }: { status?: CandidateStatus; sort?: "transactionDate,desc" | "transactionDate,asc"; cursor?: string; limit?: number } = {}) => {
  const query = new URLSearchParams({ status, sort, limit: String(Math.min(50, Math.max(1, limit))) });
  if (cursor) query.set("cursor", cursor);
  return request<MailCandidatePage>(`/candidates?${query}`);
};
export const getCandidate = (candidateId: string) => request<MailCandidate>(`/candidates/${encodeURIComponent(candidateId)}`);
export const patchCandidate = (candidateId: string, review: CandidateReview) => request<CandidateActionResponse>(`/candidates/${encodeURIComponent(candidateId)}`, { method: "PATCH", body: JSON.stringify(review) });
export const candidateAction = (candidateId: string, action: "confirm" | "defer" | "discard" | "reopen", expectedVersion: number) => request<CandidateActionResponse>(`/candidates/${encodeURIComponent(candidateId)}/${action}`, { method: "POST", body: JSON.stringify({ expectedVersion }) });
export const bulkAction = (action: "confirm" | "defer" | "discard", actions: BulkCandidateAction[]) => request<BulkCandidateResponse>(`/candidates/bulk-${action}`, { method: "POST", body: JSON.stringify({ actions: actions.slice(0, 50) }) });
export const listAccounts = async () => {
  const result = await referenceRequest<MailImportAccount[] | { items?: MailImportAccount[] }>("/accounts");
  return Array.isArray(result) ? result : result.items || [];
};
export const listExpenseCategories = async () => {
  const result = await referenceRequest<MailImportCategory[] | { items?: MailImportCategory[] }>("/categories");
  return (Array.isArray(result) ? result : result.items || []).filter((category) => category.type.toLowerCase() === "expense");
};

export function mailImportErrorMessage(reason: unknown, t: Translate, fallbackKey: string) {
  const code = typeof reason === "object" && reason !== null && "code" in reason && typeof reason.code === "string" ? reason.code : "UNKNOWN";
  const error = presentApiError({ error: { code } }, t);
  return error.title === t("apiErrors.fallback.title") && code === "UNKNOWN" ? t(fallbackKey) : `${error.title}. ${error.description}`;
}
