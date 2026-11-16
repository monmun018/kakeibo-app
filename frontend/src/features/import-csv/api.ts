import { BffRequestError, bffRequest } from "../../lib/bff-request";
import type {
  CsvPresetListResponse,
  CsvUploadResponse,
  UpdateSessionConfigRequest,
  CsvImportSession,
  CsvCommitResponse,
  CsvImportHistoryListResponse,
} from "./model";

export type CsvApiErrorInfo = {
  isApiError: boolean;
  code: string;
  serverMessage?: string;
  details: Record<string, unknown>;
};

export function extractCsvApiError(err: unknown): CsvApiErrorInfo {
  if (err instanceof BffRequestError) {
    return {
      isApiError: true,
      code: err.code,
      serverMessage: err.serverMessage,
      details: err.details,
    };
  }
  return {
    isApiError: false,
    code: "UNKNOWN",
    serverMessage: err instanceof Error ? err.message : undefined,
    details: {},
  };
}

export async function listCsvPresets(): Promise<CsvPresetListResponse> {
  return bffRequest<CsvPresetListResponse>("/import/csv/presets");
}

export async function uploadCsvFile(
  file: File,
  presetId?: string | null,
): Promise<CsvUploadResponse> {
  const formData = new FormData();
  formData.append("file", file);
  if (presetId && presetId !== "AUTO") {
    formData.append("presetId", presetId);
  }

  return bffRequest<CsvUploadResponse>("/import/csv/upload", {
    method: "POST",
    body: formData,
  });
}

export async function updateSessionConfig(
  sessionId: string,
  request: UpdateSessionConfigRequest,
): Promise<CsvImportSession> {
  return bffRequest<CsvImportSession>(`/import/csv/sessions/${encodeURIComponent(sessionId)}`, {
    method: "PATCH",
    json: request,
  });
}

export async function commitImport(sessionId: string): Promise<CsvCommitResponse> {
  return bffRequest<CsvCommitResponse>(
    `/import/csv/sessions/${encodeURIComponent(sessionId)}/commit`,
    {
      method: "POST",
    },
  );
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
