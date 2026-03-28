import type { Crumb } from "../components/breadcrumb";

export function transactionsBreadcrumb(level: "list"): Crumb[] {
  const base: Crumb[] = [{ label: "Transactions", href: "/transactions" }];
  if (level === "list") return [...base, { label: "List" }];
  return base;
}

export function importPdfBreadcrumb(level: "overview" | "start" | "history" | "detail"): Crumb[] {
  const base: Crumb[] = [{ label: "Tools", href: "/tools/import-pdf" }, { label: "Import PDF", href: "/tools/import-pdf" }];
  if (level === "overview") return [...base, { label: "Overview" }];
  if (level === "start") return [...base, { label: "Start" }];
  if (level === "history") return [...base, { label: "History" }];
  return [...base, { label: "History", href: "/tools/import-pdf/history" }, { label: "File Detail" }];
}

export function receiptOcrBreadcrumb(level: "list" | "detail", receiptId?: string): Crumb[] {
  const base: Crumb[] = [{ label: "Tools", href: "/tools/receipt-ocr" }, { label: "Receipt OCR", href: "/tools/receipt-ocr" }];
  if (level === "list") return [...base, { label: "Inbox" }];
  return [...base, { label: "Inbox", href: "/tools/receipt-ocr" }, { label: receiptId ? `Receipt ${receiptId.slice(0, 8)}` : "Detail" }];
}
