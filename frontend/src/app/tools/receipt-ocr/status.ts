export const JOB_PROGRESS_LABELS: Record<string, string> = {
  QUEUED: "Queued",
  RUNNING: "Running OCR extraction",
  OCR_REQUESTING: "Uploading to OCR",
  OCR_RESPONSE_RECEIVED: "OCR response received",
  OCR_RESPONSE_PARSING: "Parsing OCR response",
  OCR_DONE: "OCR complete",
  LLM_REQUESTING: "Calling Gemini",
  LLM_RESPONSE_RECEIVED: "Gemini response received",
  LLM_RESPONSE_PARSING: "Parsing Gemini response",
  LLM_DONE: "Gemini parsing complete",
  DRAFT_SAVING: "Saving draft",
  SUCCEEDED: "Completed",
  FAILED: "Failed",
};

export function formatJobProgress(stage?: string | null, status?: string | null): string {
  const value = stage || status;
  if (!value) return "—";
  return JOB_PROGRESS_LABELS[value] ?? value;
}
