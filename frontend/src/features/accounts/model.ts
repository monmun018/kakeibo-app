export type AccountType = "cash" | "bank" | "card" | "ewallet";

export type Account = {
  id: string;
  name: string;
  type: AccountType;
  currency: string;
  startingBalance?: number;
  startingBalanceAt?: string;
  currentBalance?: number;
  icon?: string;
  color?: string;
  createdAt?: string;
  updatedAt?: string;
  providerCode?: number | null;
};

export type AccountOption = Pick<Account, "id" | "name" | "currency" | "icon" | "color">;

export type AccountUpsertInput = {
  name: string;
  type: AccountType;
  currency: string;
  startingBalance: number;
  icon: string;
  color: string;
  providerCode?: number | null;
};
