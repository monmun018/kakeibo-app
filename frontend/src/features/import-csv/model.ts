export type UnmatchedFieldStrategy = "AUTO_CREATE" | "STRICT";

export type CsvImportStatus = "PREVIEWING" | "MAPPED" | "COMMITTED" | "EXPIRED";

export type PayPayAccountMode = "SINGLE_ACCOUNT" | "BY_METHOD";

export type CsvPresetOptionSpec = {
  key: string;
  label: string;
  description: string;
  type: string;
  defaultValue: unknown;
};

export type CsvPresetDescriptor = {
  presetId: string;
  schemaVersion: number;
  label: string;
  description: string;
  supportedEncodings: string[];
  supportedDelimiters: string[];
  options: CsvPresetOptionSpec[];
};

export type CsvPresetListResponse = {
  presets: CsvPresetDescriptor[];
};

export type PayPayMethodObservation = {
  methodKey: string;
  displayLabel: string;
  autoCreatable: boolean;
  combinedSource: boolean;
  suggestedAccountType?: string | null;
  suggestedProvider?: string | null;
  defaultRowCount: number;
  withPointsRowCount: number;
  suggestedAccountId?: string | null;
};

export type KakeiboExportAccountRef = {
  name: string;
  currencies: string[];
  suggestedAccountId?: string | null;
  ambiguous: boolean;
};

export type KakeiboExportCategoryRef = {
  mappingKey?: string;
  name: string;
  transactionType?: string;
  transactionTypes: string[];
  suggestedCategoryId?: string | null;
  ambiguous: boolean;
};

export type CsvPresetMetadata = {
  paypay?: {
    methods: PayPayMethodObservation[];
  };
  kakeiboExport?: {
    accounts: KakeiboExportAccountRef[];
    categories: KakeiboExportCategoryRef[];
  };
};

export type CsvUploadResponse = {
  sessionId: string;
  presetId: string;
  schemaVersion: number;
  presetLabel: string;
  detectedEncoding: string;
  detectedDelimiter: string;
  headers: string[];
  previewRows: string[][];
  estimatedTotalRows: number;
  defaultOptions?: Record<string, unknown>;
  presetMetadata?: CsvPresetMetadata;
};

export type UpdateSessionConfigRequest = {
  presetOptions: Record<string, unknown>;
  unmatchedStrategy: UnmatchedFieldStrategy;
  targetAccountId?: string | null;
};

export type CsvCommitResponse = {
  sessionId: string;
  importedCount: number;
  errorCount: number;
  filteredCount: number;
  duplicateCount: number;
  errorReportAvailable: boolean;
};

export type CsvImportSession = {
  sessionId: string;
  originalFilename: string;
  presetId?: string | null;
  schemaVersion?: number | null;
  detectedEncoding: string;
  detectedDelimiter: string;
  status: CsvImportStatus;
  totalRows: number;
  validRows?: number | null;
  errorRows?: number | null;
  committedCount?: number | null;
  skippedCount?: number | null;
  filteredCount: number;
  duplicateCount: number;
  hasErrorReport: boolean;
  targetAccountId?: string | null;
  targetCategoryId?: string | null;
  presetMetadata?: CsvPresetMetadata;
  createdAt: string;
  expiresAt: string;
};

export type CsvImportHistoryListResponse = {
  items: CsvImportSession[];
};
