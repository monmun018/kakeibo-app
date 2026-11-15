import type {
  MailCandidate,
  MailImportAccount,
  MailImportCategory,
  MailImportRun,
} from "./mail-import-types";

export type MailQueueViewProps = {
  items: MailCandidate[];
  selected: Set<string>;
  busy: boolean;
  accounts: MailImportAccount[];
  categories: MailImportCategory[];
  jpyAccounts: MailImportAccount[];
  onToggleAll: () => void;
  onToggleItem: (id: string) => void;
  onAccountChange: (candidateId: string, accountId: string) => void;
  onCategoryChange: (candidateId: string, categoryId: string | null) => void;
  onReview: (item: MailCandidate) => void;
  onAction: (item: MailCandidate, action: "confirm" | "defer" | "reopen") => void;
  onDiscard: (item: MailCandidate) => void;
};

export function getMailRunStatusTone(
  status: MailImportRun["status"],
): "success" | "warning" | "error" | "info" | "neutral" {
  if (status === "SUCCEEDED") return "success";
  if (status === "PARTIAL") return "warning";
  if (status === "FAILED_PERMANENT" || status === "TIMED_OUT") return "error";
  if (status === "FAILED_RETRYABLE") return "warning";
  if (status === "RUNNING") return "info";
  return "neutral";
}

export function formatMailDateTime(value: string, locale: string): string {
  if (!value) return "—";
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return value;
  return date.toLocaleString(locale);
}
