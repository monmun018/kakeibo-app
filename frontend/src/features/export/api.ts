import { bffRequest } from "../../lib/bff-request";
import type {
  CreateTransactionExportInput,
  ExportJob,
  ExportJobListResponse,
} from "./model";

/** Triggers an asynchronous transaction export job. */
export async function createTransactionExport(
  input: CreateTransactionExportInput,
): Promise<ExportJob> {
  return bffRequest<ExportJob>("/export/transactions", {
    method: "POST",
    json: input,
  });
}

/** Lists the user's recent export jobs. */
export async function listExportJobs(limit: number = 10): Promise<ExportJobListResponse> {
  return bffRequest<ExportJobListResponse>(`/export/jobs?limit=${limit}`);
}

/** Retrieves the current state of a specific export job. */
export async function getExportJob(jobId: string): Promise<ExportJob> {
  return bffRequest<ExportJob>(`/export/jobs/${encodeURIComponent(jobId)}`);
}

/** Downloads the completed export artifact as a Blob. */
export async function downloadExportArtifact(jobId: string): Promise<Blob> {
  return bffRequest<Blob>(`/export/jobs/${encodeURIComponent(jobId)}/download`, {
    responseType: "blob",
  });
}
