import { FileText, ScanSearch } from "lucide-react";
import type { Crumb } from "../components/breadcrumb";

type ReceiptOcrBreadcrumbLabels = {
  receiptOcr: string;
  detail: string;
};

export type ImportPdfBreadcrumbLabels = {
  tool: string;
  start: string;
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
    {
      label: labels.tool,
      href: level === "history" ? undefined : "/tools/import-pdf/history",
      icon: FileText,
    },
  ];
  if (level === "start") return [...base, { label: labels.start }];
  if (level === "detail") return [...base, { label: labels.detail }];
  return base;
}

export function receiptOcrBreadcrumb(level: "list" | "detail", labels: ReceiptOcrBreadcrumbLabels): Crumb[] {
  const base: Crumb[] = [
    {
      label: labels.receiptOcr,
      href: level === "detail" ? "/tools/receipt-ocr" : undefined,
      icon: ScanSearch,
    },
  ];
  return level === "list" ? base : [...base, { label: labels.detail }];
}
