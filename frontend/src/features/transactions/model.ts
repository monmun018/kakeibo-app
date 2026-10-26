import type { TransactionType as LedgerTransactionType } from "../../lib/transaction-type-icon";
export type TransactionType = LedgerTransactionType;

export type TransactionSourceSummary = {
  providerCode?: number | null;
  providerKey?: string | null;
  mode?: "STRICT" | "FLEXIBLE" | null;
  resetAvailable?: boolean | null;
};

export type Transaction = {
  transactionId: string;
  type: TransactionType;
  amount: number;
  currency?: string;
  txnDate: string;
  accountId: string;
  toAccountId?: string;
  categoryId?: string;
  counterpartyName?: string;
  note?: string;
  postingStatus?: string;
  source?: TransactionSourceSummary | null;
  originKind?: string | null;
  originAccountId?: string | null;
  originAccountName?: string | null;
  originTransferDirection?: string | null;
  originConvertedAt?: string | null;
};

export type TransactionPage = {
  items: Transaction[];
  page: number;
  size: number;
  total: number;
};

export type TransactionListQuery = {
  page: number;
  size: number;
  from?: string;
  to?: string;
  accountId?: string;
  categoryId?: string;
  type?: TransactionType;
  query?: string;
};

export type TransactionMutationInput = {
  commandKey: string;
  type: TransactionType;
  accountId: string;
  toAccountId?: string | null;
  categoryId?: string | null;
  amount: number;
  currency?: string | null;
  txnDate?: string | null;
  note?: string | null;
  confirmSourceUnlock?: boolean;
};

export type TransactionMutationResult = {
  transactionId: string;
  commandKey: string;
  acceptedAt: string;
};
