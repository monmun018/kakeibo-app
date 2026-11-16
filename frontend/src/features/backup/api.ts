import { bffRequest } from "../../lib/bff-request";
import { reauthHeaders } from "../reauth";
import type {
  BackupJobDto,
  RestoreCommitResponse,
  RestorePreviewResponse,
  RestoreSessionDto,
  RestoreStrategy,
} from "./model";

/** Initiates a full backup async export job. */
export async function createBackupJob(grantId?: string): Promise<BackupJobDto> {
  return bffRequest<BackupJobDto>("/export/backup", {
    method: "POST",
    headers: reauthHeaders(grantId),
  });
}

/** Retrieves the current state of a backup job. */
export async function getBackupJob(jobId: string): Promise<BackupJobDto> {
  return bffRequest<BackupJobDto>(`/export/jobs/${encodeURIComponent(jobId)}`);
}

/** Downloads the generated backup ZIP file. */
export async function downloadBackupZip(jobId: string, grantId?: string): Promise<Blob> {
  return bffRequest<Blob>(`/export/jobs/${encodeURIComponent(jobId)}/download`, {
    headers: reauthHeaders(grantId),
    responseType: "blob",
  });
}

/** Uploads a full backup ZIP archive to validate and inspect its manifest. */
export async function uploadRestoreArchive(file: File): Promise<RestorePreviewResponse> {
  const formData = new FormData();
  formData.append("file", file);

  return bffRequest<RestorePreviewResponse>("/restore/upload", {
    method: "POST",
    body: formData,
  });
}

/** Commits database restoration with chosen strategy. */
export async function commitRestore(
  sessionId: string,
  strategy: RestoreStrategy,
  grantId?: string,
): Promise<RestoreCommitResponse> {
  return bffRequest<RestoreCommitResponse>(`/restore/sessions/${encodeURIComponent(sessionId)}/commit`, {
    method: "POST",
    headers: reauthHeaders(grantId),
    json: { strategy },
  });
}

/** Retrieves status of a restore session. */
export async function getRestoreSession(sessionId: string): Promise<RestoreSessionDto> {
  return bffRequest<RestoreSessionDto>(`/restore/sessions/${encodeURIComponent(sessionId)}`);
}

/** Lists past restore sessions for the user. */
export async function listRestoreHistory(limit = 10): Promise<RestoreSessionDto[]> {
  return bffRequest<RestoreSessionDto[]>(`/restore/history?limit=${limit}`);
}
