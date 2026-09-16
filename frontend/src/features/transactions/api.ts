import { bffRequest } from "../../lib/bff-request";
import type {
  Transaction,
  TransactionListQuery,
  TransactionMutationInput,
  TransactionMutationResult,
  TransactionPage,
} from "./model";

type TransactionDto = {
  transactionId: string;
  type: Transaction["type"];
  amount: number;
  currency?: string | null;
  txnDate: string;
  accountId: string;
  toAccountId?: string | null;
  categoryId?: string | null;
  counterpartyName?: string | null;
  note?: string | null;
  postingStatus?: string | null;
  userId?: string;
  source?: {
    providerCode?: number | null;
    providerKey?: string | null;
    mode?: "STRICT" | "FLEXIBLE" | null;
    resetAvailable?: boolean | null;
  } | null;
  originKind?: string | null;
  originAccountId?: string | null;
  originAccountName?: string | null;
  originTransferDirection?: string | null;
  originConvertedAt?: string | null;
};

type TransactionPageDto = {
  items: TransactionDto[];
  page: number;
  size: number;
  total: number;
};

type TransactionMutationDto = {
  transactionId: string;
  commandKey: string;
  acceptedAt: string;
};

function mapTransactionDto(dto: TransactionDto): Transaction {
  const transaction: Transaction = {
    transactionId: dto.transactionId,
    type: dto.type,
    amount: dto.amount,
    currency: dto.currency ?? undefined,
    txnDate: dto.txnDate,
    accountId: dto.accountId,
    toAccountId: dto.toAccountId ?? undefined,
    categoryId: dto.categoryId ?? undefined,
    counterpartyName: dto.counterpartyName ?? undefined,
    note: dto.note ?? undefined,
    postingStatus: dto.postingStatus ?? undefined,
    source: dto.source ?? undefined,
  };
  if (dto.originKind !== undefined && dto.originKind !== null) {
    transaction.originKind = dto.originKind;
  }
  if (dto.originAccountId !== undefined && dto.originAccountId !== null) {
    transaction.originAccountId = dto.originAccountId;
  }
  if (dto.originAccountName !== undefined && dto.originAccountName !== null) {
    transaction.originAccountName = dto.originAccountName;
  }
  if (dto.originTransferDirection !== undefined && dto.originTransferDirection !== null) {
    transaction.originTransferDirection = dto.originTransferDirection;
  }
  if (dto.originConvertedAt !== undefined && dto.originConvertedAt !== null) {
    transaction.originConvertedAt = dto.originConvertedAt;
  }
  return transaction;
}

function mapTransactionPageDto(dto: TransactionPageDto): TransactionPage {
  return {
    items: dto.items.map(mapTransactionDto),
    page: dto.page,
    size: dto.size,
    total: dto.total,
  };
}

function mapTransactionMutationDto(dto: TransactionMutationDto): TransactionMutationResult {
  return {
    transactionId: dto.transactionId,
    commandKey: dto.commandKey,
    acceptedAt: dto.acceptedAt,
  };
}

export async function listTransactions(query: TransactionListQuery): Promise<TransactionPage> {
  const params = new URLSearchParams();
  params.set("page", String(query.page));
  params.set("size", String(query.size));
  if (query.from) params.set("from", query.from);
  if (query.to) params.set("to", query.to);
  if (query.accountId) params.set("accountId", query.accountId);
  if (query.categoryId && query.type !== "transfer") params.set("categoryId", query.categoryId);
  if (query.type) params.set("type", query.type);
  if (query.query) params.set("query", query.query);

  const dto = await bffRequest<TransactionPageDto>(`/transactions?${params.toString()}`);
  return mapTransactionPageDto(dto);
}

export async function getTransaction(transactionId: string): Promise<Transaction> {
  const dto = await bffRequest<TransactionDto>(`/transactions/${encodeURIComponent(transactionId)}`);
  return mapTransactionDto(dto);
}

export async function createTransaction(input: TransactionMutationInput): Promise<TransactionMutationResult> {
  const dto = await bffRequest<TransactionMutationDto>("/transactions", {
    method: "POST",
    json: input,
  });
  return mapTransactionMutationDto(dto);
}

export async function updateTransaction(
  transactionId: string,
  input: TransactionMutationInput,
): Promise<TransactionMutationResult> {
  const dto = await bffRequest<TransactionMutationDto>(`/transactions/${encodeURIComponent(transactionId)}`, {
    method: "PATCH",
    json: input,
  });
  return mapTransactionMutationDto(dto);
}

export async function deleteTransaction(transactionId: string, commandKey: string): Promise<void> {
  await bffRequest<void>(`/transactions/${encodeURIComponent(transactionId)}/delete`, {
    method: "POST",
    json: { commandKey },
  });
}

export async function resetTransactionFromSource(transactionId: string): Promise<Transaction> {
  const dto = await bffRequest<TransactionDto>(`/transactions/${encodeURIComponent(transactionId)}/reset-from-source`, {
    method: "POST",
  });
  return mapTransactionDto(dto);
}
