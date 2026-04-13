"use client";

export type DemoTransactionType = "expense" | "income" | "transfer";

export type DemoTransaction = {
  id: string;
  type: DemoTransactionType;
  title: string;
  subtitle: string;
  amount: number;
  currency: "VND";
  dateKey: string; // YYYY-MM-DD
  timeLabel: string; // e.g. 13:04
};

export const demoTransactions: DemoTransaction[] = [
  {
    id: "t1",
    type: "expense",
    title: "Phở bò sáng",
    subtitle: "Ăn uống  •  Ví tiền mặt",
    amount: 65000,
    currency: "VND",
    dateKey: "2026-04-13",
    timeLabel: "13:04",
  },
  {
    id: "t2",
    type: "expense",
    title: "Grab đi làm",
    subtitle: "Di chuyển  •  Ví tiền mặt",
    amount: 45000,
    currency: "VND",
    dateKey: "2026-04-13",
    timeLabel: "13:04",
  },
  {
    id: "t3",
    type: "expense",
    title: "Cà phê buổi chiều",
    subtitle: "Ăn uống  •  Ví tiền mặt",
    amount: 32000,
    currency: "VND",
    dateKey: "2026-04-13",
    timeLabel: "13:04",
  },
  {
    id: "t4",
    type: "expense",
    title: "Tạp hóa cuối tuần",
    subtitle: "Ăn uống  •  Ví tiền mặt",
    amount: 320000,
    currency: "VND",
    dateKey: "2026-04-12",
    timeLabel: "12:04",
  },
  {
    id: "t5",
    type: "expense",
    title: "Xăng xe máy",
    subtitle: "Di chuyển  •  Ví tiền mặt",
    amount: 85000,
    currency: "VND",
    dateKey: "2026-04-12",
    timeLabel: "13:04",
  },
  {
    id: "t6",
    type: "income",
    title: "Lương tháng 4",
    subtitle: "Thu nhập  •  Tài khoản ngân hàng",
    amount: 12000000,
    currency: "VND",
    dateKey: "2026-04-10",
    timeLabel: "09:10",
  },
];

export type DemoAccount = {
  id: string;
  name: string;
  type: "cash" | "bank" | "card" | "ewallet";
  currency: string;
  currentBalance: number;
  icon?: string;
  color?: string;
};

export const demoAccounts: DemoAccount[] = [
  { id: "a1", name: "Ví tiền mặt", type: "cash", currency: "VND", currentBalance: 2860000, icon: "wallet", color: "#2cb896" },
  { id: "a2", name: "Tài khoản ngân hàng", type: "bank", currency: "VND", currentBalance: 12800000, icon: "bank", color: "#2a75d8" },
  { id: "a3", name: "Thẻ tín dụng", type: "card", currency: "VND", currentBalance: -450000, icon: "credit-card", color: "#ddbf42" },
];

export type DemoCategory = {
  id: string;
  name: string;
  type: "income" | "expense";
  icon?: string;
  color?: string;
  parentId?: string;
};

export const demoCategories: DemoCategory[] = [
  { id: "c1", name: "Ăn uống", type: "expense", icon: "receipt", color: "#d92e2e" },
  { id: "c2", name: "Di chuyển", type: "expense", icon: "car", color: "#2062ba" },
  { id: "c3", name: "Thu nhập", type: "income", icon: "banknote", color: "#20803c" },
];

export type DemoBudgetRow = {
  categoryId: string;
  categoryName: string;
  amount: number;
  spent: number;
};

export const demoBudgets: DemoBudgetRow[] = [
  { categoryId: "c1", categoryName: "Ăn uống", amount: 3500000, spent: 890000 },
  { categoryId: "c2", categoryName: "Di chuyển", amount: 1200000, spent: 310000 },
];

export type DemoImportSession = {
  id: string;
  title: string;
  parserVersion: string;
  parsedRows: number;
  warningsCount: number;
  createdAt: string;
  profile?: string;
  currency?: string;
};

export const demoImportSessions: DemoImportSession[] = [
  {
    id: "imp_7c1a9f20d3",
    title: "Suica balance-history (Apr)",
    parserVersion: "1.9.2",
    parsedRows: 42,
    warningsCount: 3,
    createdAt: "2026-04-13T10:14:00Z",
    profile: "SUICA",
    currency: "JPY",
  },
  {
    id: "imp_1d3b0a91f2",
    title: "Bank statement (Mar)",
    parserVersion: "1.9.1",
    parsedRows: 18,
    warningsCount: 0,
    createdAt: "2026-04-06T08:02:00Z",
    profile: "AUTO",
    currency: "VND",
  },
];

export type DemoReceiptSession = {
  receiptId: string;
  status: "PROCESSING" | "READY_FOR_REVIEW" | "CONFIRMED" | "FAILED";
  merchant?: string;
  total?: string;
  currency?: string;
  uploadedAt?: string;
  previewReady?: boolean;
  retryable?: boolean;
};

export const demoReceiptSessions: DemoReceiptSession[] = [
  { receiptId: "rct_90a2d8c1", status: "READY_FOR_REVIEW", merchant: "FamilyMart", total: "1,280", currency: "JPY", uploadedAt: "2026-04-13T09:40:00Z", previewReady: true },
  { receiptId: "rct_51c4b0aa", status: "PROCESSING", merchant: "Merchant pending", uploadedAt: "2026-04-13T09:15:00Z", previewReady: false, retryable: false },
  { receiptId: "rct_11aa9cde", status: "CONFIRMED", merchant: "7-Eleven", total: "95,000", currency: "VND", uploadedAt: "2026-04-12T12:10:00Z", previewReady: true },
];

export type DemoProfile = {
  name: string;
  email: string;
  createdAt: string;
  updatedAt: string;
};

export const demoProfile: DemoProfile = {
  name: "Quy",
  email: "quymao@example.com",
  createdAt: "2026-03-01T08:00:00Z",
  updatedAt: "2026-04-10T15:32:00Z",
};

export function groupDemoTransactions(items: DemoTransaction[]) {
  const grouped = new Map<string, DemoTransaction[]>();
  for (const tx of items) {
    if (!grouped.has(tx.dateKey)) grouped.set(tx.dateKey, []);
    grouped.get(tx.dateKey)!.push(tx);
  }
  return Array.from(grouped.entries()).sort((a, b) => b[0].localeCompare(a[0]));
}

export function formatVnd(value: number) {
  try {
    return new Intl.NumberFormat("vi-VN").format(Math.round(value));
  } catch {
    return String(Math.round(value));
  }
}

