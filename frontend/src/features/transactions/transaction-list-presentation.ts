import type { Transaction, TransactionType } from "./model";

export type VisibleTransactionSummary = {
  currency: string;
  income: number;
  expense: number;
};

export type TransactionFilterState = {
  choice: "all" | "1m" | "3m" | "custom";
  from: string;
  to: string;
  type: "" | TransactionType;
  accountId: string;
  categoryId: string;
  query: string;
};

/**
 * Formats posting status with provided localized labels, preserving unknown values.
 */
export function getPostingStatusLabel(
  status: string | undefined,
  labels: { posted: string; pending: string },
): string | undefined {
  if (!status) return undefined;
  const trimmed = status.trim();
  if (!trimmed) return undefined;
  const upper = trimmed.toUpperCase();
  if (upper === "POSTED") return labels.posted;
  if (upper === "PENDING") return labels.pending;
  return trimmed;
}

/**
 * Groups visible transactions by currency and sums income/expense amounts separately.
 * Transfers are excluded from income and expense calculations.
 * Currencies are preserved in the order they first appear.
 */
export function summarizeVisibleTransactions(
  items: Transaction[],
): VisibleTransactionSummary[] {
  if (!items || items.length === 0) return [];

  const summaryMap = new Map<string, { income: number; expense: number }>();

  for (const txn of items) {
    const currency = txn.currency?.trim() || "VND";
    if (!summaryMap.has(currency)) {
      summaryMap.set(currency, { income: 0, expense: 0 });
    }

    const current = summaryMap.get(currency)!;
    const amount = Math.abs(txn.amount ?? 0);

    if (txn.originKind === "account_deletion_transfer") continue;
    if (txn.type === "income") {
      current.income += amount;
    } else if (txn.type === "expense") {
      current.expense += amount;
    }
    // transfers do not contribute to income or expense totals
  }

  return Array.from(summaryMap.entries()).map(([currency, totals]) => ({
    currency,
    income: totals.income,
    expense: totals.expense,
  }));
}

/**
 * Checks if any user-facing filter or search query is currently active.
 */
export function hasActiveTransactionFilters(state: TransactionFilterState): boolean {
  if (state.choice !== "all") return true;
  if (Boolean(state.from?.trim())) return true;
  if (Boolean(state.to?.trim())) return true;
  if (Boolean(state.type)) return true;
  if (Boolean(state.accountId?.trim())) return true;
  if (Boolean(state.categoryId?.trim() && state.type !== "transfer")) return true;
  if (Boolean(state.query?.trim())) return true;
  return false;
}
