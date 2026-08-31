export type BankSourceMode = "STRICT" | "FLEXIBLE";

export type RuleConditionNode = {
  op: "ALL" | "ANY" | "NOT" | "equals" | "equalsAny" | "contains" | "containsAny" | "startsWith" | "endsWith";
  field?: "details" | "summary" | "amount" | "direction" | "runningBalance";
  value?: string;
  values?: string[];
  conditions?: RuleConditionNode[];
};

export type BankImportRule = {
  id: string;
  userId: string;
  providerCode: number;
  sourceAccountId?: string | null;
  name: string;
  enabled: boolean;
  priority: number;
  condition: RuleConditionNode;
  actionKind: "suggest_category" | "transfer_target" | "ignore";
  suggestedCategoryId?: string | null;
  suggestedTargetAccountId?: string | null;
  suggestedTargetProviderCode?: number | null;
  applicationMode: "auto" | "ask" | "disabled";
  createdAt: string;
  updatedAt: string;
};

export type BankImportRuleTemplate = {
  key: string;
  providerCode: number;
  name: string;
  description: string;
  condition: RuleConditionNode;
  actionKind: "suggest_category" | "transfer_target" | "ignore";
  suggestedCategoryId?: string | null;
  suggestedTargetAccountId?: string | null;
  suggestedTargetProviderCode?: number | null;
  applicationMode: "auto" | "ask" | "disabled";
  priority: number;
};

export type AccountResponse = {
  id: string;
  name: string;
  type: string;
  currency: string;
  currentBalance: number;
  active: boolean;
  providerCode?: number | null;
};

export type MufgSetupResponse = {
  eligibleAccounts: AccountResponse[];
  availableRules: BankImportRule[];
  availableTemplates: BankImportRuleTemplate[];
  ready: boolean;
};

export type MufgBankFields = {
  txnDate: string;
  summary: string;
  details?: string | null;
  counterpartyName?: string | null;
  amount: number;
  direction: string;
  runningBalance?: number | null;
};

export type MufgProposal = {
  type: "expense" | "income" | "transfer";
  categoryId?: string | null;
  targetAccountId?: string | null;
};

export type MufgCsvPreviewItem = {
  rowId: string;
  sourceRowHash: string;
  sourceMode: BankSourceMode;
  bankFields: MufgBankFields;
  proposal: MufgProposal;
  matchedRules: string[];
  duplicateStatus: "NEW" | "COMMITTED" | "RESERVED" | "FAILED";
  warnings: string[];
};

export type MufgPreviewResponse = {
  previewId: string;
  previewToken: string;
  accountId: string;
  sourceMode: BankSourceMode;
  totalRows: number;
  newRowsCount: number;
  duplicateRowsCount: number;
  items: MufgCsvPreviewItem[];
  fileWarnings: string[];
};

export type MufgCommitItemDto = {
  rowId: string;
  sourceRowHash: string;
  type: string;
  categoryId?: string | null;
  targetAccountId?: string | null;
  notes?: string | null;
  bankFields: MufgBankFields;
};

export type MufgCommitRequest = {
  previewToken: string;
  accountId: string;
  sourceMode: BankSourceMode;
  items: MufgCommitItemDto[];
  dedupeStrategy?: "SKIP" | "ABORT";
};

export type MufgCommitResponse = {
  committedCount: number;
  skippedDuplicateCount: number;
  sourceRecoveryPending: boolean;
  transactionIds: string[];
};
