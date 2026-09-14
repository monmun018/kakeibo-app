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
  transactionDate?: string | null;
  fileName?: string | null;
  confirmedTransactionId?: string | null;
};

export type ReceiptListResponse = {
  items: ReceiptListItem[];
  nextCursor?: string | null;
  statusCounts?: Record<string, number>;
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
  totalAmount?: string | number | null;
  accountId?: string | null;
  note?: string | null;
  evidence?: ReceiptEvidenceItem[];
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
import { z } from "zod";

export type ReceiptStatus = "UPLOADING" | "PROCESSING" | "REVIEW_READY" | "POSTED" | "FAILED" | "CANCELLED";
export type ReceiptFilter = ReceiptStatus | "ALL";
export interface BoundingBox {
  ymin: number;
  xmin: number;
  ymax: number;
  xmax: number;
}
export interface ReceiptEvidenceItem {
  id: string;
  fieldPath: string;
  pageId?: string | null;
  assetId?: string | null;
  pageNumber?: number | null;
  receiptPageOrdinal?: number | null;
  boundingBox: BoundingBox | null;
  extractedText: string | null;
  confidenceScore: number | null;
}
const decimal = z.string().regex(/^-?\d+(?:\.\d+)?$/);
const itemSchema = z
  .object({
    ordinal: z.number().int().positive(),
    label: z.string(),
    quantity: decimal.nullable(),
    unitPrice: decimal.nullable(),
    amount: decimal.nullable(),
  })
  .strict();
const snapshotSchema = z
  .object({
    merchantName: z.string().nullable(),
    transactionDate: z.iso.date().nullable(),
    currency: z
      .string()
      .regex(/^[A-Z]{3}$/)
      .nullable(),
    totalAmount: decimal.nullable(),
    accountId: z.string().min(1).nullable(),
    categoryId: z.string().min(1).nullable(),
    note: z.string().nullable(),
    items: z.array(itemSchema),
  })
  .strict();
export type ReceiptDraftItem = z.infer<typeof itemSchema>;
export type ReceiptSnapshot = z.infer<typeof snapshotSchema>;
export type ReceiptDraftPatch = Partial<ReceiptSnapshot>;
export interface ReceiptDraft extends ReceiptSnapshot {
  id: string;
  receiptId: string;
  version: number;
  evidence: ReceiptEvidenceItem[];
  validationWarnings: string[];
}
export interface ReceiptPage {
  id: string;
  assetId: string;
  pageNumber: number;
  receiptPageOrdinal: number;
  previewUrl: string;
  width: number;
  height: number;
}
export interface ReceiptSummary {
  id: string;
  status: ReceiptStatus;
  version: number;
  fileName: string;
  merchantName: string | null;
  totalAmount: string | null;
  currency: string | null;
  transactionDate: string | null;
  thumbnailUrl: string | null;
  transactionId: string | null;
  availableActions: string[];
  createdAt: string;
  updatedAt: string;
}
export interface ReceiptDetail extends ReceiptSummary {
  draft: ReceiptDraft | null;
  pages: ReceiptPage[];
}
export interface ReceiptCapabilities {
  maxFileBytes: number;
  maxPagesPerReceipt: number;
  maxReceiptsPerBatch: number;
  supportedMimeTypes: string[];
  processingMode?: string | null;
  profile?: string | null;
}
export interface UploadAssetDeclaration {
  fileName: string;
  contentType: string;
  sizeBytes: number;
  sha256: string;
}
export interface UploadIntentResponse {
  receiptId: string;
  duplicateReceiptId: string | null;
  intents: Array<{
    intentId: string;
    ordinal: number;
    url: string;
    headers: Record<string, string>;
    expiresAt: string;
  }>;
}
const streamSchema = z
  .object({
    eventId: z.string().min(1),
    receiptId: z.string().nullable(),
    aggregateVersion: z.number().int().nonnegative(),
    type: z.enum([
      "receipt.processing",
      "receipt.review-ready",
      "receipt.failed",
      "receipt.posted",
      "receipt.cancelled",
      "draft.updated",
      "stream.reset",
      "stream.init",
    ]),
    occurredAt: z.iso.datetime({ offset: true }),
    payload: z.record(z.string(), z.unknown()),
  })
  .refine((event) => event.type.startsWith("stream.") || !!event.receiptId);
export type ReceiptStreamEvent = z.infer<typeof streamSchema>;
export function parseReceiptStreamEvent(raw: string): ReceiptStreamEvent {
  return streamSchema.parse(JSON.parse(raw));
}
export function isValidDraftUpdate(patch: unknown): patch is ReceiptDraftPatch {
  return snapshotSchema.partial().safeParse(patch).success;
}
