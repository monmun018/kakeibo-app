export type ImportItem = {
  id: string;
  txnDate?: string;
  description?: string;
  amountSigned?: number;
  currency?: string;
  type?: string;
  runningBalance?: number;
  rawLine?: string;
};

export type ImportWarning = {
  code?: string;
  message?: string;
  rowIndex?: number;
  rawLine?: string;
};

export type ImportPreview = {
  previewId: string;
  parserVersion: string;
  items: ImportItem[];
  warnings: ImportWarning[];
};

export type ImportResult = {
  created: number;
  skipped: number;
  warnings: number;
  skippedReasons: { rowId: string; reason: string }[];
};

export type CommitImportInput = {
  previewId: string;
  accountId: string;
  categoryId?: string | null;
  noteTemplate?: string;
  dedupeStrategy?: string;
  selectedRowIds: string[];
};

export type ImportHistoryItem = {
  id: string;
  parserVersion: string;
  profile?: string;
  accountId?: string;
  title?: string;
  currency?: string;
  parsedRows: number;
  warningsCount: number;
  createdAt: string;
  expiresAt: string;
};

export type ImportHistoryPageResponse = {
  items: ImportHistoryItem[];
  page: number;
  size: number;
  total: number;
};

export type ImportHistoryDetailResponse = {
  id: string;
  parserVersion: string;
  profile?: string;
  accountId?: string;
  createdAt: string;
  expiresAt: string;
  preview: unknown;
};
