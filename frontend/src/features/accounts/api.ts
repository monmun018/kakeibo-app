import { bffRequest } from "../../lib/bff-request";
import {
  type Account,
  type AccountOption,
  type AccountUpsertInput,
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
};

function mapAccountDto(dto: AccountDto): Account {
  return {
    id: dto.id,
    name: dto.name,
    type: dto.type,
    currency: dto.currency,
    startingBalance: dto.startingBalance,
    startingBalanceAt: dto.startingBalanceAt,
    currentBalance: dto.currentBalance,
    icon: dto.icon,
    color: dto.color,
    createdAt: dto.createdAt,
    updatedAt: dto.updatedAt,
    providerCode: dto.providerCode,
  };
}

export async function listAccounts(): Promise<Account[]> {
  const dtos = await bffRequest<AccountDto[]>("/accounts");
  return dtos.map(mapAccountDto);
}

export async function listAccountOptions(): Promise<AccountOption[]> {
  const accounts = await listAccounts();
  return accounts.map((acc) => ({
    id: acc.id,
    name: acc.name,
    currency: acc.currency,
    icon: acc.icon,
    color: acc.color,
  }));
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

export async function deleteAccount(id: string): Promise<void> {
  await bffRequest<void>(`/accounts/${encodeURIComponent(id)}/delete`, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
  });
}
