"use client";

import { ArrowDownLeft, ArrowLeftRight, ArrowUpRight, LucideIcon } from "lucide-react";

export type TransactionType = "income" | "expense" | "transfer";

export const TRANSACTION_TYPE_ICON: Record<TransactionType, LucideIcon> = {
  income: ArrowUpRight,
  expense: ArrowDownLeft,
  transfer: ArrowLeftRight,
};

export function getTransactionTypeIcon(type: TransactionType): LucideIcon {
  return TRANSACTION_TYPE_ICON[type];
}

export function getTransactionAmountPrefix(type: TransactionType): string {
  if (type === "income") return "+";
  if (type === "expense") return "-";
  return "";
}
