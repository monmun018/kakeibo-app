import { describe, expect, it } from "vitest";
import { importPdfBreadcrumb, receiptOcrBreadcrumb } from "../lib/route-context";

describe("route context breadcrumbs", () => {
  it("uses the labels supplied by the active locale for IC PDF import without a Tools root", () => {
    const labels = {
      tool: "IC PDF",
      start: "Import IC PDF",
      detail: "File detail",
    };

    expect(importPdfBreadcrumb("history", labels)).toEqual([
      expect.objectContaining({ label: "IC PDF", href: undefined }),
    ]);
    expect(importPdfBreadcrumb("start", labels).map((crumb) => crumb.label)).toEqual([
      "IC PDF",
      "Import IC PDF",
    ]);
    expect(importPdfBreadcrumb("start", labels)[0].href).toBe("/tools/import-pdf/history");
    expect(importPdfBreadcrumb("detail", labels).map((crumb) => crumb.label)).toEqual([
      "IC PDF",
      "File detail",
    ]);
  });

  it("roots receipt breadcrumbs at Receipts without a Tools root", () => {
    const labels = {
      receiptOcr: "Receipts",
      detail: "Receipt detail",
    };

    expect(receiptOcrBreadcrumb("list", labels)).toEqual([
      expect.objectContaining({ label: "Receipts", href: undefined }),
    ]);
    expect(receiptOcrBreadcrumb("detail", labels).map((crumb) => crumb.label)).toEqual([
      "Receipts",
      "Receipt detail",
    ]);
    expect(receiptOcrBreadcrumb("detail", labels)[0].href).toBe("/tools/receipt-ocr");
  });
});
