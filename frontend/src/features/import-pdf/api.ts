import { bffRequest } from "../../lib/bff-request";
import type {
  CommitImportInput,
  ImportHistoryDetailResponse,
  ImportHistoryPageResponse,
  ImportPreview,
  ImportResult,
} from "./model";

export async function createImportPreview(
  file: File,
  profileHint: string = "AUTO",
  defaultCurrency?: string,
): Promise<ImportPreview> {
  const formData = new FormData();
  formData.append("file", file);
  formData.append("profileHint", profileHint);
  if (defaultCurrency) {
    formData.append("defaultCurrency", defaultCurrency);
  }

  return bffRequest<ImportPreview>("/transactions/import/pdf/preview", {
    method: "POST",
    body: formData,
  });
}

export async function commitImport(input: CommitImportInput): Promise<ImportResult> {
  return bffRequest<ImportResult>("/transactions/import/pdf/commit", {
    method: "POST",
    json: input,
  });
}

export async function listImportHistory(
  page: number = 0,
  size: number = 20,
): Promise<ImportHistoryPageResponse> {
  return bffRequest<ImportHistoryPageResponse>(
    `/transactions/import/pdf/history?page=${page}&size=${size}`,
  );
}

export async function getImportHistoryDetail(
  fileId: string,
): Promise<ImportHistoryDetailResponse> {
  return bffRequest<ImportHistoryDetailResponse>(
    `/transactions/import/pdf/history/${encodeURIComponent(fileId)}`,
  );
}
