import { presentApiError, type Translate } from "../../lib/api-error";
import { bffRequest } from "../../lib/bff-request";
import { listAccountOptions, type AccountOption } from "../accounts";
import { listCategoryOptions, type CategoryOption } from "../categories";
import type {
  BulkCandidateAction,
  BulkCandidateResponse,
  CandidateActionResponse,
  CandidateReview,
  CandidateStatus,
  CreateRunResponse,
  MailCandidate,
  MailCandidatePage,
  MailImportConnection,
  MailImportRange,
  MailImportRun,
  SuggestCategoriesResponse,
  VerificationCheck,
} from "./mail-import-types";

export const getConnection = () => bffRequest<MailImportConnection>("/mail-import/connection");
export const checkVerification = () =>
  bffRequest<VerificationCheck>("/mail-import/connection/verification/check", { method: "POST" });
export const setupComplete = () =>
  bffRequest<void>("/mail-import/connection/setup-complete", { method: "POST" });
export const rotateConnection = () =>
  bffRequest<MailImportConnection>("/mail-import/connection/rotate", { method: "POST" });
export const setDefaultAccount = (accountId: string | null) =>
  bffRequest<MailImportConnection>("/mail-import/connection/default-account", {
    method: "PATCH",
    json: { accountId },
  });
export const createRun = (range: MailImportRange) =>
  bffRequest<CreateRunResponse>("/mail-import/runs", { method: "POST", json: { range } });
export const getRun = (runId: string) =>
  bffRequest<MailImportRun>(`/mail-import/runs/${encodeURIComponent(runId)}`);
export const listRuns = (page = 0, size = 20) =>
  bffRequest<{ items: MailImportRun[]; page: number; size: number }>(
    `/mail-import/runs?page=${page}&size=${size}`,
  );
export const listCandidates = ({
  status = "PENDING_REVIEW",
  sort = "transactionDate,desc",
  cursor,
  limit = 50,
}: {
  status?: CandidateStatus;
  sort?: "transactionDate,desc" | "transactionDate,asc";
  cursor?: string;
  limit?: number;
} = {}) => {
  const query = new URLSearchParams({ status, sort, limit: String(Math.min(50, Math.max(1, limit))) });
  if (cursor) query.set("cursor", cursor);
  return bffRequest<MailCandidatePage>(`/mail-import/candidates?${query}`);
};
export const getCandidate = (candidateId: string) =>
  bffRequest<MailCandidate>(`/mail-import/candidates/${encodeURIComponent(candidateId)}`);
export const patchCandidate = (candidateId: string, review: CandidateReview) =>
  bffRequest<CandidateActionResponse>(`/mail-import/candidates/${encodeURIComponent(candidateId)}`, {
    method: "PATCH",
    json: review,
  });
export function candidateAction(
  candidateId: string,
  action: "confirm",
  payload: CandidateReview | number,
): Promise<CandidateActionResponse>;
export function candidateAction(
  candidateId: string,
  action: "defer" | "discard" | "reopen",
  expectedVersion: number,
): Promise<CandidateActionResponse>;
export function candidateAction(
  candidateId: string,
  action: "confirm" | "defer" | "discard" | "reopen",
  payload: CandidateReview | number,
): Promise<CandidateActionResponse> {
  const json = typeof payload === "number" ? { expectedVersion: payload } : payload;
  return bffRequest<CandidateActionResponse>(
    `/mail-import/candidates/${encodeURIComponent(candidateId)}/${action}`,
    { method: "POST", json },
  );
}
export const bulkAction = (
  action: "confirm" | "defer" | "discard",
  actions: BulkCandidateAction[],
  options?: { accountId?: string; categoryId?: string | null },
) =>
  bffRequest<BulkCandidateResponse>(`/mail-import/candidates/bulk-${action}`, {
    method: "POST",
    json: {
      actions: actions.slice(0, 50),
      ...(action === "confirm" && options?.accountId ? { accountId: options.accountId } : {}),
      ...(action === "confirm" && options?.categoryId ? { categoryId: options.categoryId } : {}),
    },
  });

export const suggestCategories = (candidateIds: string[]) =>
  bffRequest<SuggestCategoriesResponse>("/mail-import/candidates/ai-suggest-categories", {
    method: "POST",
    json: { candidateIds: candidateIds.slice(0, 50) },
  });

export const listAccounts = async (): Promise<AccountOption[]> => {
  return listAccountOptions();
};

export const listExpenseCategories = async (): Promise<CategoryOption[]> => {
  const categories = await listCategoryOptions();
  return categories.filter((category) => category.type.toLowerCase() === "expense");
};

export function mailImportErrorMessage(reason: unknown, t: Translate, fallbackKey: string) {
  const code =
    typeof reason === "object" && reason !== null && "code" in reason && typeof reason.code === "string"
      ? reason.code
      : "UNKNOWN";
  const error = presentApiError({ error: { code } }, t);
  return error.title === t("apiErrors.fallback.title") && code === "UNKNOWN"
    ? t(fallbackKey)
    : `${error.title}. ${error.description}`;
}
