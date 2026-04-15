"use client";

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
  {
    receiptId: "rct_90a2d8c1",
    status: "READY_FOR_REVIEW",
    merchant: "FamilyMart",
    total: "1,280",
    currency: "JPY",
    uploadedAt: "2026-04-13T09:40:00Z",
    previewReady: true,
  },
  {
    receiptId: "rct_51c4b0aa",
    status: "PROCESSING",
    merchant: "Merchant pending",
    uploadedAt: "2026-04-13T09:15:00Z",
    previewReady: false,
    retryable: false,
  },
  {
    receiptId: "rct_11aa9cde",
    status: "CONFIRMED",
    merchant: "7-Eleven",
    total: "95,000",
    currency: "VND",
    uploadedAt: "2026-04-12T12:10:00Z",
    previewReady: true,
  },
];
