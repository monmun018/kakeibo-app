import type { AccountOption } from "../accounts";
import type { CategoryOption } from "../categories";

export type MailImportAccount = AccountOption;
export type MailImportCategory = CategoryOption;

export type MailImportRange = "2w" | "1m" | "3m";
export type CandidateStatus = "PENDING_REVIEW" | "DEFERRED" | "CONFIRMED" | "DISCARDED";
export type RunStatus =
  | "QUEUED"
  | "RUNNING"
  | "SUCCEEDED"
  | "PARTIAL"
  | "FAILED_RETRYABLE"
  | "FAILED_PERMANENT"
  | "TIMED_OUT";

export interface MailImportConnection {
  connectionId: string;
  forwardingAddress: string;
  status: string;
  defaultAccountId?: string | null;
}
export interface VerificationCheck {
  sessionId: string | null;
  status: ConnectionStatus;
  ready: boolean;
}
export type ConnectionStatus =
  | "ADDRESS_ISSUED"
  | "PENDING_VERIFICATION"
  | "VERIFICATION_READY"
  | "VERIFICATION_OPENED"
  | "SETUP_READY"
  | "ACTIVE"
  | string;
export interface MailImportRun {
  id: string;
  range: MailImportRange;
  status: RunStatus;
  attemptCount: number;
  createdAt: string;
  updatedAt: string;
}
export interface CreateRunResponse {
  runId: string;
  reused: boolean;
}
export interface MailCandidate {
  id: string;
  status: CandidateStatus;
  version: number;
  amount: number;
  transactionDate: string;
  merchant: string;
  accountId: string | null;
  categoryId: string | null;
  note: string | null;
  categorySuggestionSource?: string | null;
  categorySuggestionConfidence?: number | null;
}
export interface BulkConfirmOptions {
  accountId?: string;
  categoryId?: string | null;
}
export interface MailCandidatePage {
  items: MailCandidate[];
  nextCursor: string | null;
  total: number;
}
export interface CandidateReview {
  expectedVersion: number;
  amount: number;
  transactionDate: string;
  merchant: string;
  accountId: string;
  categoryId: string | null;
  note: string | null;
}
export interface CandidateActionResponse {
  candidateId: string;
  status: CandidateStatus;
  version: number;
}
export interface BulkCandidateAction {
  candidateId: string;
  expectedVersion: number;
  accountId?: string;
  categoryId?: string | null;
}
export interface BulkCandidateOutcome {
  candidateId: string;
  status: "SUCCEEDED" | "VERSION_CONFLICT" | "FAILED";
  version: number | null;
}
export interface BulkCandidateResponse {
  outcomes: BulkCandidateOutcome[];
}
export interface SuggestCategoriesResponse {
  suggestedCount: number;
  skippedLowConfidenceCount: number;
  unchangedCount: number;
  candidates: MailCandidate[];
}
