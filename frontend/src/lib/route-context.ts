import { FileStack, ScanSearch, Wrench } from "lucide-react";
import type { Crumb } from "../components/breadcrumb";

type ReceiptOcrBreadcrumbLabels = {
  tools: string;
  receiptOcr: string;
  inbox: string;
  detail: string;
  receiptPrefix: string;
};

export type ImportPdfBreadcrumbLabels = {
  tools: string;
  tool: string;
  overview: string;
  start: string;
  history: string;
  detail: string;
};

export function transactionsBreadcrumb(level: "list"): Crumb[] {
  const base: Crumb[] = [{ label: "Transactions", href: "/transactions" }];
  if (level === "list") return [...base, { label: "List" }];
  return base;
}

export function importPdfBreadcrumb(
  level: "overview" | "start" | "history" | "detail",
  labels: ImportPdfBreadcrumbLabels,
): Crumb[] {
  const base: Crumb[] = [
    { label: labels.tools, href: "/tools", icon: Wrench },
    {
      label: labels.tool,
      href: level === "history" ? undefined : "/tools/import-pdf/history",
      icon: FileStack,
    },
  ];
  if (level === "overview") return [...base, { label: labels.overview }];
  if (level === "start") return [...base, { label: labels.start }];
  if (level === "history") return [...base, { label: labels.history }];
  return [...base, { label: labels.history, href: "/tools/import-pdf/history" }, { label: labels.detail }];
}

export function receiptOcrBreadcrumb(
  level: "list" | "detail",
  labels: ReceiptOcrBreadcrumbLabels,
  receiptId?: string,
): Crumb[] {
  const base: Crumb[] = [
    { label: labels.tools, href: "/tools", icon: Wrench },
    { label: labels.receiptOcr, href: "/tools/receipt-ocr", icon: ScanSearch },
  ];
  if (level === "list") return [...base, { label: labels.inbox }];
  return [
    ...base,
    { label: labels.inbox, href: "/tools/receipt-ocr" },
    { label: receiptId ? `${labels.receiptPrefix} ${receiptId.slice(0, 8)}` : labels.detail },
  ];
}
