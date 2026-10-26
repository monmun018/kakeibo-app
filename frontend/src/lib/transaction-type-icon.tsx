"use client";

import { ArrowDownLeft, ArrowLeftRight, ArrowUpRight, LucideIcon } from "lucide-react";

export type TransactionType =
  | "income"
  | "expense"
  | "transfer"
  | "opening_balance"
  | "adjustment"
  | "loan_drawdown"
  | "loan_lending"
  | "loan_repayment"
  | "loan_collection";

export const TRANSACTION_TYPE_ICON: Record<TransactionType, LucideIcon> = {
  income: ArrowUpRight,
  expense: ArrowDownLeft,
  transfer: ArrowLeftRight,
  opening_balance: ArrowUpRight,
  adjustment: ArrowLeftRight,
  loan_drawdown: ArrowUpRight,
  loan_lending: ArrowDownLeft,
  loan_repayment: ArrowDownLeft,
  loan_collection: ArrowUpRight,
};

export function getTransactionTypeIcon(type: TransactionType): LucideIcon {
  return TRANSACTION_TYPE_ICON[type];
}

export function getTransactionAmountPrefix(type: TransactionType, amount = 0): string {
  if (type === "adjustment") return amount < 0 ? "-" : "+";
  if (["income", "opening_balance", "loan_drawdown", "loan_collection"].includes(type)) return "+";
  if (["expense", "loan_lending", "loan_repayment"].includes(type)) return "-";
  return "";
}

export function getTransactionTone(type: TransactionType): "income" | "expense" | "transfer" {
  return type === "income" || type === "expense" ? type : "transfer";
}
