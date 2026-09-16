export type UnmatchedFieldStrategy = "AUTO_CREATE" | "STRICT";

export type CsvImportStatus = "PREVIEWING" | "MAPPED" | "COMMITTED" | "EXPIRED";

export type CsvColumnMapping = {
  txnDateColumn?: string | null;
  amountColumn?: string | null;
  incomeAmountColumn?: string | null;
  expenseAmountColumn?: string | null;
  typeColumn?: string | null;
  accountColumn?: string | null;
  toAccountColumn?: string | null;
  categoryColumn?: string | null;
  counterpartyColumn?: string | null;
  noteColumn?: string | null;
};

export type CsvUploadResponse = {
  sessionId: string;
  detectedEncoding: string;
  detectedDelimiter: string;
  headers: string[];
  suggestedMapping: CsvColumnMapping;
  previewRows: string[][];
  estimatedTotalRows: number;
};

export type UpdateMappingRequest = {
  mapping: CsvColumnMapping;
  unmatchedStrategy: UnmatchedFieldStrategy;
  targetAccountId?: string | null;
  targetCategoryId?: string | null;
};

export type CsvCommitResponse = {
  sessionId: string;
  importedCount: number;
  errorCount: number;
  errorReportAvailable: boolean;
};

export type CsvImportSession = {
  sessionId: string;
  originalFilename: string;
  detectedEncoding: string;
  detectedDelimiter: string;
  status: CsvImportStatus;
  totalRows: number;
  validRows?: number | null;
  errorRows?: number | null;
  committedCount?: number | null;
  skippedCount?: number | null;
  hasErrorReport: boolean;
  targetAccountId?: string | null;
  targetCategoryId?: string | null;
  createdAt: string;
  expiresAt: string;
};

export type CsvImportHistoryListResponse = {
  items: CsvImportSession[];
};
