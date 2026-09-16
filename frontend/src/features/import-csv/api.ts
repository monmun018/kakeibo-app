import { bffRequest } from "../../lib/bff-request";
import type {
  CsvUploadResponse,
  UpdateMappingRequest,
  CsvImportSession,
  CsvCommitResponse,
  CsvImportHistoryListResponse,
} from "./model";

export async function uploadCsvFile(file: File): Promise<CsvUploadResponse> {
  const formData = new FormData();
  formData.append("file", file);

  return bffRequest<CsvUploadResponse>("/import/csv/upload", {
    method: "POST",
    body: formData,
  });
}

export async function updateMapping(
  sessionId: string,
  request: UpdateMappingRequest,
): Promise<CsvImportSession> {
  return bffRequest<CsvImportSession>(`/import/csv/sessions/${encodeURIComponent(sessionId)}`, {
    method: "PATCH",
    json: request,
  });
}

export async function commitImport(sessionId: string): Promise<CsvCommitResponse> {
  return bffRequest<CsvCommitResponse>(`/import/csv/sessions/${encodeURIComponent(sessionId)}/commit`, {
    method: "POST",
  });
}

export async function getSession(sessionId: string): Promise<CsvImportSession> {
  return bffRequest<CsvImportSession>(`/import/csv/sessions/${encodeURIComponent(sessionId)}`);
}

export async function listImportHistory(limit = 15): Promise<CsvImportHistoryListResponse> {
  return bffRequest<CsvImportHistoryListResponse>(`/import/csv/history?limit=${limit}`);
}

export async function downloadErrorReport(sessionId: string): Promise<Blob> {
  return bffRequest<Blob>(`/import/csv/sessions/${encodeURIComponent(sessionId)}/error-report`, {
    responseType: "blob",
  });
}
