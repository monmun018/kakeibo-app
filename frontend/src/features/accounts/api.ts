import { bffRequest } from "../../lib/bff-request";
import {
  type Account,
  type AccountDeletionOperation,
  type AccountDeletionPreview,
  type AccountOption,
  type AccountUpsertInput,
  type DeleteAccountInput,
  sanitizeAccountColor,
} from "./model";

type AccountDto = {
  id: string;
  name: string;
  type: Account["type"];
  currency: string;
  startingBalance?: number;
  startingBalanceAt?: string;
  currentBalance?: number;
  icon?: string;
  color?: string;
  createdAt?: string;
  updatedAt?: string;
  userId?: string;
  providerCode?: number | null;
  archivedAt?: string | null;
};

function mapAccountDto(dto: AccountDto): Account {
  const account: Account = {
    id: dto.id,
    name: dto.name,
    type: dto.type,
    currency: dto.currency,
  };
  if (dto.startingBalance !== undefined) account.startingBalance = dto.startingBalance;
  if (dto.startingBalanceAt !== undefined) account.startingBalanceAt = dto.startingBalanceAt;
  if (dto.currentBalance !== undefined) account.currentBalance = dto.currentBalance;
  if (dto.icon !== undefined) account.icon = dto.icon;
  if (dto.color !== undefined) account.color = dto.color;
  if (dto.createdAt !== undefined) account.createdAt = dto.createdAt;
  if (dto.updatedAt !== undefined) account.updatedAt = dto.updatedAt;
  if (dto.providerCode !== undefined) account.providerCode = dto.providerCode;
  if (dto.archivedAt !== undefined && dto.archivedAt !== null) account.archivedAt = dto.archivedAt;
  return account;
}

export async function listAccounts(status?: "active" | "archived" | "all"): Promise<Account[]> {
  const query = status ? `?status=${encodeURIComponent(status)}` : "";
  const dtos = await bffRequest<AccountDto[]>(`/accounts${query}`);
  return dtos.map(mapAccountDto);
}

export async function listAccountOptions(status: "active" | "archived" | "all" = "active"): Promise<AccountOption[]> {
  const accounts = await listAccounts(status);
  return accounts.map((acc) => {
    const opt: AccountOption = {
      id: acc.id,
      name: acc.name,
      currency: acc.currency,
      icon: acc.icon,
      color: acc.color,
    };
    if (acc.archivedAt !== undefined && acc.archivedAt !== null) {
      opt.archivedAt = acc.archivedAt;
    }
    return opt;
  });
}

export async function createAccount(input: AccountUpsertInput): Promise<Account> {
  const payload: AccountUpsertInput = {
    ...input,
    color: sanitizeAccountColor(input.color),
  };
  const dto = await bffRequest<AccountDto>("/accounts", {
    method: "POST",
    json: payload,
  });
  return mapAccountDto(dto);
}

export async function updateAccount(id: string, input: AccountUpsertInput): Promise<Account> {
  const payload: AccountUpsertInput = {
    ...input,
    color: sanitizeAccountColor(input.color),
  };
  const dto = await bffRequest<AccountDto>(`/accounts/${encodeURIComponent(id)}`, {
    method: "PATCH",
    json: payload,
  });
  return mapAccountDto(dto);
}

export async function archiveAccount(id: string): Promise<Account> {
  const dto = await bffRequest<AccountDto>(`/accounts/${encodeURIComponent(id)}/archive`, {
    method: "POST",
  });
  return mapAccountDto(dto);
}

export async function unarchiveAccount(id: string): Promise<Account> {
  const dto = await bffRequest<AccountDto>(`/accounts/${encodeURIComponent(id)}/unarchive`, {
    method: "POST",
  });
  return mapAccountDto(dto);
}

export async function getAccountDeletionPreview(id: string): Promise<AccountDeletionPreview> {
  return bffRequest<AccountDeletionPreview>(`/accounts/${encodeURIComponent(id)}/deletion-preview`);
}

export async function getAccountDeletionOperation(operationId: string): Promise<AccountDeletionOperation> {
  return bffRequest<AccountDeletionOperation>(`/accounts/deletion-operations/${encodeURIComponent(operationId)}`);
}

export async function deleteAccount(
  id: string,
  payload?: DeleteAccountInput
): Promise<AccountDeletionOperation | void> {
  return bffRequest<AccountDeletionOperation | void>(`/accounts/${encodeURIComponent(id)}/delete`, {
    method: "POST",
    json: payload,
    headers: { "Content-Type": "application/json" },
  });
}
