export type RestoreStrategy = "CLEAN_RESTORE" | "MERGE";

export type RestoreStatus =
  | "UPLOADED"
  | "VALIDATED"
  | "CLEANUP_PENDING"
  | "COMMITTED"
  | "FAILED"
  | "EXPIRED";

export type ExportJobStatus = "QUEUED" | "PROCESSING" | "COMPLETED" | "FAILED" | "EXPIRED";

export interface BackupJobDto {
  jobId: string;
  exportType: string;
  format: string;
  status: ExportJobStatus;
  filePath?: string | null;
  fileSizeBytes?: number | null;
  rowCount?: number | null;
  errorMessage?: string | null;
  startedAt?: string | null;
  completedAt?: string | null;
  expiresAt: string;
  createdAt: string;
}

export interface RestorePreviewResponse {
  sessionId: string;
  schemaVersion: string;
  appVersion: string;
  exportedAt: string;
  accountCount: number;
  categoryCount: number;
  transactionCount: number;
  budgetCount: number;
  checksumSha256: string;
}

export interface RestoreCommitResponse {
  accountsRestored: number;
  categoriesRestored: number;
  transactionsRestored: number;
  budgetsRestored: number;
}

export interface RestoreSessionDto {
  id: string;
  strategy?: RestoreStrategy | null;
  status: RestoreStatus;
  manifestJson: string;
  previewJson?: string | null;
  errorMessage?: string | null;
  createdAt: string;
  completedAt?: string | null;
}
