type Translator = (key: string) => string;

export const PROCESSING_STAGE_KEYS: Record<string, string> = {
  QUEUED: "receiptOcr.status.processingStage.QUEUED",
  FILE_ACCEPTED: "receiptOcr.status.processingStage.FILE_ACCEPTED",
  NORMALIZING: "receiptOcr.status.processingStage.NORMALIZING",
  OCR_RUNNING: "receiptOcr.status.processingStage.OCR_RUNNING",
  OCR_DONE: "receiptOcr.status.processingStage.OCR_DONE",
  AI_PARSING: "receiptOcr.status.processingStage.AI_PARSING",
  AI_DONE: "receiptOcr.status.processingStage.AI_DONE",
  DRAFT_SAVING: "receiptOcr.status.processingStage.DRAFT_SAVING",
  DRAFT_READY: "receiptOcr.status.processingStage.DRAFT_READY",
  ERROR: "receiptOcr.status.processingStage.ERROR",
};

export const RECEIPT_STATUS_KEYS: Record<string, string> = {
  AWAITING_UPLOAD: "receiptOcr.status.receiptStatus.AWAITING_UPLOAD",
  UPLOADING: "receiptOcr.status.receiptStatus.AWAITING_UPLOAD",
  PROCESSING: "receiptOcr.status.receiptStatus.PROCESSING",
  READY_FOR_REVIEW: "receiptOcr.status.receiptStatus.READY_FOR_REVIEW",
  REVIEW_READY: "receiptOcr.status.receiptStatus.READY_FOR_REVIEW",
  CONFIRMED: "receiptOcr.status.receiptStatus.CONFIRMED",
  POSTED: "receiptOcr.status.receiptStatus.CONFIRMED",
  FAILED: "receiptOcr.status.receiptStatus.FAILED",
  CANCELLED: "receiptOcr.status.receiptStatus.FAILED",
};

export function formatProcessingStage(stage: string | null | undefined, t: Translator): string {
  if (!stage) return "—";
  return PROCESSING_STAGE_KEYS[stage] ? t(PROCESSING_STAGE_KEYS[stage]) : stage;
}

export function formatReceiptStatus(status: string | null | undefined, t: Translator): string {
  if (!status) return "—";
  return RECEIPT_STATUS_KEYS[status] ? t(RECEIPT_STATUS_KEYS[status]) : status;
}

export function canRetryReceipt(status?: string | null, retryable?: boolean): boolean {
  return status === "FAILED" && Boolean(retryable);
}

export function statusBadgeClass(status?: string | null, retryable?: boolean): string {
  if (status === "CONFIRMED" || status === "POSTED") return "bg-emerald-100 text-emerald-800";
  if (status === "READY_FOR_REVIEW" || status === "REVIEW_READY") return "bg-sky-100 text-sky-800";
  if (status === "PROCESSING" || status === "UPLOADING") return "bg-amber-100 text-amber-800";
  if (canRetryReceipt(status, retryable)) return "bg-rose-100 text-rose-800";
  if (status === "FAILED" || status === "CANCELLED") return "bg-slate-100 text-slate-700";
  return "bg-slate-100 text-slate-700";
}
