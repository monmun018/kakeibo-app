export type ExportFormat = "CSV" | "XLSX" | "JSON_ZIP";
export type ExportScope = "SELECTED" | "FILTERED" | "ALL";
export type ExportStatus = "QUEUED" | "PROCESSING" | "COMPLETED" | "FAILED" | "EXPIRED";

export interface CreateTransactionExportInput {
  from?: string;
  to?: string;
  accountId?: string;
  categoryId?: string;
  type?: string;
  scope?: ExportScope;
  format?: ExportFormat;
}

export interface ExportJob {
  jobId: string;
  exportType: string;
  format: ExportFormat;
  scope?: ExportScope;
  status: ExportStatus;
  rowCount?: number;
  fileSizeBytes?: number;
  errorMessage?: string;
  createdAt: string;
  startedAt?: string;
  completedAt?: string;
  expiresAt: string;
}

export interface ExportJobListResponse {
  items: ExportJob[];
}
