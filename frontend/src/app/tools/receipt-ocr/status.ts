export const PROCESSING_STAGE_LABELS: Record<string, string> = {
  QUEUED: "Queued",
  FILE_ACCEPTED: "File accepted",
  NORMALIZING: "Normalizing",
  OCR_RUNNING: "Running OCR",
  OCR_DONE: "OCR complete",
  AI_PARSING: "Parsing receipt",
  AI_DONE: "AI parse complete",
  DRAFT_SAVING: "Saving draft",
  DRAFT_READY: "Draft ready",
  ERROR: "Failed",
};

export const RECEIPT_STATUS_LABELS: Record<string, string> = {
  AWAITING_UPLOAD: "Awaiting upload",
  PROCESSING: "Processing",
  READY_FOR_REVIEW: "Ready for review",
  CONFIRMED: "Confirmed",
  FAILED: "Failed",
};

export function formatProcessingStage(stage?: string | null): string {
  if (!stage) return "—";
  return PROCESSING_STAGE_LABELS[stage] ?? stage;
}

export function formatReceiptStatus(status?: string | null): string {
  if (!status) return "—";
  return RECEIPT_STATUS_LABELS[status] ?? status;
}

export function canRetryReceipt(status?: string | null, retryable?: boolean): boolean {
  return status === "FAILED" && Boolean(retryable);
}

export function statusBadgeClass(status?: string | null, retryable?: boolean): string {
  if (status === "CONFIRMED") return "bg-emerald-100 text-emerald-800";
  if (status === "READY_FOR_REVIEW") return "bg-sky-100 text-sky-800";
  if (status === "PROCESSING") return "bg-amber-100 text-amber-800";
  if (canRetryReceipt(status, retryable)) return "bg-rose-100 text-rose-800";
  if (status === "FAILED") return "bg-slate-100 text-slate-700";
  return "bg-slate-100 text-slate-700";
}
