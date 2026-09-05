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

export const HEX_COLOR_REGEX = /^#[0-9a-fA-F]{6}$/;
export const DEFAULT_ACCOUNT_COLOR = "#3b82f6";

/**
 * Validates and sanitizes an account hex color code, ensuring it satisfies
 * the 6-character hexadecimal format required by backend persistence and charts.
 */
export function sanitizeAccountColor(color?: string | null, fallback = DEFAULT_ACCOUNT_COLOR): string {
  if (color && HEX_COLOR_REGEX.test(color.trim())) {
    return color.trim();
  }
  return fallback;
}

