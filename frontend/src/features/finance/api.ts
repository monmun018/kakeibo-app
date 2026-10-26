import { bffRequest } from "../../lib/bff-request";

export type FinanceAction =
  | "create_loan"
  | "pay_loan"
  | "archive_loan"
  | "activate_card"
  | "configure_card"
  | "rebase_card"
  | "close_statement"
  | "reopen_statement"
  | "pay_card"
  | "reconcile"
  | "transfer"
  | "convert"
  | "reverse";
export type FinanceCommand = {
  commandKey: string;
  expectedVersion: number;
  targetId?: string;
  accountId?: string;
  toAccountId?: string;
  amount?: number;
  fee?: number;
  feeCategoryId?: string;
  date?: string;
  counterparty?: string;
  direction?: "borrow" | "lend";
  currency?: string;
  dueDate?: string;
  closingDay?: number;
  dueDay?: number;
  note?: string;
  revision?: string;
  transactionId?: string;
  kind?: string;
  openingOnly?: boolean;
};
export type LoanEvent = {
  operationId: string;
  kind: string;
  principal: number;
  transactionId: string;
  date: string;
  reversed: boolean;
};
export type Loan = {
  id: string;
  counterparty: string;
  direction: "borrow" | "lend";
  currency: string;
  openedOn: string;
  dueDate?: string;
  openingPrincipal: number;
  outstanding: number;
  archived: boolean;
  events: LoanEvent[];
};
export type Statement = {
  id: string;
  from: string;
  to: string;
  dueDate: string;
  charges: number;
  paid: number;
  remaining: number;
  open: boolean;
  stale: boolean;
  transactionIds: string[];
};
export type CardPayment = {
  operationId: string;
  amount: number;
  transactionId: string;
  date: string;
  reversed: boolean;
};
export type CreditCard = {
  accountId: string;
  name: string;
  currency: string;
  closingDay: number;
  dueDay: number;
  trackingFrom: string;
  carriedDebt: number;
  postedBalance: number;
  bookBalance: number;
  unallocatedCredit: number;
  baselineStale: boolean;
  statements: Statement[];
  payments: CardPayment[];
};
export type Reconciliation = {
  checkpoint: {
    id: string;
    accountId: string;
    date: string;
    expected: number;
    actual: number;
    delta: number;
    reason?: string;
    reversed: boolean;
  };
  stale: boolean;
};
export type FinanceSummary = {
  version: number;
  loans: Loan[];
  cards: CreditCard[];
  reconciliations: Reconciliation[];
  operations?: {
    id: string;
    action: FinanceAction;
    createdAt: string;
    transactionIds: string[];
    reversible: boolean;
  }[];
  reversedOperations: string[];
};
export type FinancePreview = {
  version: number;
  revision: string;
  accountId?: string;
  expectedBalance: number;
  actualBalance: number;
  delta: number;
  bookBalance: number;
  pendingBalance: number;
  futureBalance: number;
  effects?: {
    kind?: "wallet" | "principal" | "statement" | "credit";
    name: string;
    currency: string;
    beforeBalance: number;
    change: number;
    afterBalance: number;
  }[];
};
export type FinanceReceipt = { id: string; targetId?: string; version: number; transactionIds: string[] };
export const getFinance = () => bffRequest<FinanceSummary>("/finance");
export const previewFinance = (action: FinanceAction, command: FinanceCommand) =>
  bffRequest<FinancePreview>(`/finance/preview/${action}`, { method: "POST", json: command });
export const executeFinance = (action: FinanceAction, command: FinanceCommand) =>
  bffRequest<FinanceReceipt>(`/finance/${action}`, { method: "POST", json: command });
