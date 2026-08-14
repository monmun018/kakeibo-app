export type ReceiptListItem = {
  receiptId: string;
  uploadedAt?: string | null;
  receiptStatus: string;
  merchantPreview?: string | null;
  totalPreview?: string | number | null;
  currencyPreview?: string | null;
  previewUrl?: string | null;
  previewUrlExpiresAt?: string | null;
  retryable: boolean;
};

export type ReceiptListResponse = {
  items: ReceiptListItem[];
  nextCursor?: string | null;
};

export type ReceiptDetailResponse = {
  receiptId: string;
  receiptStatus: string;
  processingStage?: string | null;
  uploadedAt?: string | null;
  file: { fileName: string; contentType: string; sizeBytes: number };
  preview?: { url: string; expiresAt: string; contentType: string } | null;
  warnings: Array<{ code: string; message: string }>;
  error?: { code: string; message?: string | null } | null;
  draftSummary?: {
    draftId: string;
    merchantName?: string | null;
    total?: string | number | null;
    currency?: string | null;
    updatedAt: string;
  } | null;
  confirmedTransactionId?: string | null;
  retryable: boolean;
  latestJob?: {
    jobId: string;
    jobStatus: string;
    stage: string;
    attemptNo: number;
    errorCode?: string | null;
    errorMessage?: string | null;
    startedAt?: string | null;
    finishedAt?: string | null;
  } | null;
};

export type ReceiptDraftResponse = {
  draftId: string;
  receiptId: string;
  merchantName?: string | null;
  purchasedAt?: string | null;
  currency?: string | null;
  subtotal?: number | null;
  tax?: number | null;
  total?: number | null;
  categoryId?: string | null;
  items: Array<{ name: string; qty?: number | null; unitPrice?: number | null; amount: number }>;
  warnings: Array<{ code: string; message: string }>;
  confidenceScore?: number | null;
  version: number;
  updatedAt: string;
  editable: boolean;
};

export type RegisterUploadInput = {
  fileName: string;
  contentType: string;
  sizeBytes: number;
};

export type RegisterUploadResponse = {
  receiptId: string;
  receiptStatus: string;
  upload: { method: string; url: string; contentType: string };
  expiresAt: string;
};

export type UploadBinaryResponse = {
  receiptId: string;
  receiptStatus: string;
  processingStage: string;
  uploadedAt: string;
};

export type UpdateDraftInput = {
  expectedVersion: number;
  merchantName?: string;
  purchasedAt?: string;
  currency?: string;
  subtotal?: number;
  tax?: number;
  total?: number;
  categoryId?: string;
  items?: Array<{ name: string; qty?: number; unitPrice?: number; amount: number }>;
};

export type ConfirmDraftInput = {
  expectedDraftVersion: number;
  accountId: string;
  categoryId?: string;
  noteTemplate?: string;
  txnDateOverride?: string;
};

export type ConfirmDraftResponse = {
  transactionId: string;
  draftId: string;
  receiptId: string;
  receiptStatus: string;
};

export type RetryReceiptResponse = {
  receiptId: string;
  receiptStatus: string;
  processingStage: string;
  jobId: string;
  attemptNo: number;
};

export type ListReceiptsParams = {
  limit?: number;
  cursor?: string;
};
