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
  archivedAt?: string | null;
};

export type AccountOption = Pick<Account, "id" | "name" | "currency" | "icon" | "color"> & {
  archivedAt?: string | null;
};

export type AccountUpsertInput = {
  name: string;
  type: AccountType;
  currency: string;
  startingBalance: number;
  icon: string;
  color: string;
  providerCode?: number | null;
};

export type AccountTransferPolicy = "PRESERVE_COUNTERPART" | "DELETE_RELATED" | "NONE";

export type AffectedWallet = {
  counterpartAccountId: string;
  counterpartAccountName: string;
  currency: string;
  currentBalance: number;
  outgoingTransfersCount: number;
  incomingTransfersCount: number;
  preserveCounterpartSimulatedBalance: number;
  deleteRelatedSimulatedBalance: number;
  isArchived: boolean;
};

export type AccountDeletionPreview = {
  accountId: string;
  accountName: string;
  currency: string;
  currentBalance: number;
  activeTransactionsCount: number;
  softDeletedTransactionsCount: number;
  directTransactionsCount: number;
  transfersCount: number;
  bankImportRulesCount: number;
  csvImportSessionsCount: number;
  affectedWallets: AffectedWallet[];
  previewRevision: string;
  eligiblePolicies: AccountTransferPolicy[];
  blockers: string[];
};

export type DeleteAccountInput = {
  operationId?: string;
  transferPolicy?: AccountTransferPolicy;
  previewRevision?: string;
  confirmationAccountName?: string;
  idempotencyKey?: string;
  backupJobId?: string | null;
  backupAcknowledged?: boolean;
  backupSkipped?: boolean;
};

export type AccountDeletionOperation = {
  operationId: string;
  accountId: string;
  transferPolicy: AccountTransferPolicy;
  convertedTransfersCount: number;
  deletedTransfersCount: number;
  purgedTransactionsCount: number;
  affectedCounterpartAccountIds: string[];
  completedAt: string;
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

