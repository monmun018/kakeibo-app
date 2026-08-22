import { FileStack, ScanSearch, Wrench } from "lucide-react";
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
    { label: "Công cụ", href: "/tools", icon: Wrench },
    { label: "Nhập sao kê", href: "/tools/import-pdf", icon: FileStack },
  ];
  if (level === "overview") return [...base, { label: "Tổng quan" }];
  if (level === "start") return [...base, { label: "Bắt đầu nhập" }];
  if (level === "history") return [...base, { label: "Lịch sử nhập" }];
  return [
    ...base,
    { label: "Lịch sử nhập", href: "/tools/import-pdf/history" },
    { label: "Chi tiết tệp" },
  ];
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
