export type MailImportRange = "2w" | "1m" | "3m";
export type CandidateStatus = "PENDING_REVIEW" | "DEFERRED" | "CONFIRMED" | "DISCARDED";
export type RunStatus = "QUEUED" | "RUNNING" | "PARTIAL" | "COMPLETED" | "FAILED";

export interface MailImportConnection { connectionId: string; forwardingAddress: string; status: string }
export interface VerificationCheck { sessionId: string; status: string; ready: boolean }
export interface VerificationRedirect { redirectPath: string }
export interface MailImportRun { id: string; range: MailImportRange; status: RunStatus; attemptCount: number; createdAt: string; updatedAt: string }
export interface CreateRunResponse { runId: string; reused: boolean }
export interface MailCandidate { id: string; status: CandidateStatus; version: number; amount: number; transactionDate: string; merchant: string; accountId: string; categoryId: string | null; note: string | null }
export interface MailCandidatePage { items: MailCandidate[]; nextCursor: string | null; total: number }
export interface CandidateReview { expectedVersion: number; amount: number; transactionDate: string; merchant: string; accountId: string; categoryId: string | null; note: string | null }
export interface CandidateActionResponse { candidateId: string; status: CandidateStatus; version: number }
export interface BulkCandidateAction { candidateId: string; expectedVersion: number }
export interface BulkCandidateOutcome { candidateId: string; status: "SUCCEEDED" | "VERSION_CONFLICT" | "FAILED"; version: number | null }
export interface BulkCandidateResponse { outcomes: BulkCandidateOutcome[] }
