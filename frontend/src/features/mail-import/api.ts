import { extractErrorMessage } from "../../lib/api-error";
import { bffFetch } from "../../lib/bff-fetch";
import type { BulkCandidateAction, BulkCandidateResponse, CandidateActionResponse, CandidateReview, CandidateStatus, CreateRunResponse, MailCandidate, MailCandidatePage, MailImportConnection, MailImportRange, MailImportRun, VerificationCheck, VerificationRedirect } from "./mail-import-types";

async function request<T>(path: string, init?: RequestInit): Promise<T> {
  const headers = new Headers(init?.headers);
  if (init?.body && !headers.has("Content-Type")) headers.set("Content-Type", "application/json");
  const response = await bffFetch(`/api/bff/mail-import${path}`, { ...init, headers });
  const payload = await response.json().catch(() => null);
  if (!response.ok) throw Object.assign(new Error(extractErrorMessage(payload, (key: string) => key)), payload?.error || {});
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
export const listCandidates = ({ status = "PENDING_REVIEW", cursor, limit = 50 }: { status?: CandidateStatus; cursor?: string; limit?: number } = {}) => {
  const query = new URLSearchParams({ status, limit: String(Math.min(50, Math.max(1, limit))) });
  if (cursor) query.set("cursor", cursor);
  return request<MailCandidatePage>(`/candidates?${query}`);
};
export const getCandidate = (candidateId: string) => request<MailCandidate>(`/candidates/${encodeURIComponent(candidateId)}`);
export const patchCandidate = (candidateId: string, review: CandidateReview) => request<CandidateActionResponse>(`/candidates/${encodeURIComponent(candidateId)}`, { method: "PATCH", body: JSON.stringify(review) });
export const candidateAction = (candidateId: string, action: "confirm" | "defer" | "discard" | "reopen", expectedVersion: number) => request<CandidateActionResponse>(`/candidates/${encodeURIComponent(candidateId)}/${action}`, { method: "POST", body: JSON.stringify({ expectedVersion }) });
export const bulkAction = (action: "confirm" | "defer" | "discard", actions: BulkCandidateAction[]) => request<BulkCandidateResponse>(`/candidates/bulk-${action}`, { method: "POST", body: JSON.stringify({ actions: actions.slice(0, 50) }) });
