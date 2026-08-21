import type { Crumb } from "../components/breadcrumb";

type ReceiptOcrBreadcrumbLabels = {
  tools: string;
  receiptOcr: string;
  inbox: string;
  detail: string;
  receiptPrefix: string;
};

export function transactionsBreadcrumb(level: "list"): Crumb[] {
  const base: Crumb[] = [{ label: "Transactions", href: "/transactions" }];
  if (level === "list") return [...base, { label: "List" }];
  return base;
}

export function importPdfBreadcrumb(level: "overview" | "start" | "history" | "detail"): Crumb[] {
  const base: Crumb[] = [
    { label: "Tools", href: "/tools" },
    { label: "Import PDF", href: "/tools/import-pdf" },
  ];
  if (level === "overview") return [...base, { label: "Overview" }];
  if (level === "start") return [...base, { label: "Start" }];
  if (level === "history") return [...base, { label: "History" }];
  return [...base, { label: "History", href: "/tools/import-pdf/history" }, { label: "File Detail" }];
}

export function receiptOcrBreadcrumb(
  level: "list" | "detail",
  labels: ReceiptOcrBreadcrumbLabels,
  receiptId?: string,
): Crumb[] {
  const base: Crumb[] = [
    { label: labels.tools, href: "/tools/receipt-ocr" },
    { label: labels.receiptOcr, href: "/tools/receipt-ocr" },
  ];
  if (level === "list") return [...base, { label: labels.inbox }];
  return [
    ...base,
    { label: labels.inbox, href: "/tools/receipt-ocr" },
    { label: receiptId ? `${labels.receiptPrefix} ${receiptId.slice(0, 8)}` : labels.detail },
  ];
}
