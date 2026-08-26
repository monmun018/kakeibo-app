export type TransactionType = "income" | "expense" | "transfer";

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
};

export type TransactionMutationResult = {
  transactionId: string;
  commandKey: string;
  acceptedAt: string;
};
