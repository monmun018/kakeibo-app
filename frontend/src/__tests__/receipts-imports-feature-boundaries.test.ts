import { readFileSync } from "node:fs";
import { resolve } from "node:path";
import { describe, expect, it } from "vitest";

const routeWrappers = [
  {
    path: "src/app/(protected)/tools/receipt-ocr/page.tsx",
    featureImport: "ReceiptInboxScreen",
    featureModule: "features/receipts",
    componentName: "ReceiptInboxScreen",
  },
  {
    path: "src/app/(protected)/tools/receipt-ocr/[receiptId]/page.tsx",
    featureImport: "ReceiptDetailScreen",
    featureModule: "features/receipts",
    componentName: "ReceiptDetailScreen",
  },
  {
    path: "src/app/(protected)/tools/import-pdf/start/page.tsx",
    featureImport: "PdfImportFlow",
    featureModule: "features/import-pdf",
    componentName: "PdfImportFlow",
  },
  {
    path: "src/app/(protected)/tools/import-pdf/history/page.tsx",
    featureImport: "ImportHistoryScreen",
    featureModule: "features/import-pdf",
    componentName: "ImportHistoryScreen",
  },
  {
    path: "src/app/(protected)/tools/import-pdf/history/[fileId]/page.tsx",
    featureImport: "ImportHistoryDetailScreen",
    featureModule: "features/import-pdf",
    componentName: "ImportHistoryDetailScreen",
  },
];

describe("receipts and imports feature boundaries", () => {
  it.each(routeWrappers)(
    "routes $path through a thin server route wrapper rendering $componentName",
    ({ path, featureImport, componentName }) => {
      const source = readFileSync(resolve(process.cwd(), path), "utf8");
      expect(source).not.toContain('"use client"');
      expect(source).not.toContain("'use client'");
      expect(source).not.toContain("localizedBffFetch");
      expect(source).not.toContain("bffFetch");
      expect(source).not.toContain("bffRequest");
      expect(source).not.toContain("/api/bff");
      expect(source).toMatch(new RegExp(`import\\s+.*\\b${featureImport}\\b.*\\s+from\\s+["'][^"']+["']`));
      expect(source).toMatch(new RegExp(`<${componentName}\\s*\\/>`));
    },
  );

  it("ensures receipt OCR API resides in features/receipts/api.ts", () => {
    const featureApiSource = readFileSync(resolve(process.cwd(), "src/features/receipts/api.ts"), "utf8");
    expect(featureApiSource).toMatch(/import\s+.*bffRequest.*from\s+["'][^"']+\/bff-request["']/);
  });

  it("ensures PDF import API resides in features/import-pdf/api.ts", () => {
    const featureApiSource = readFileSync(resolve(process.cwd(), "src/features/import-pdf/api.ts"), "utf8");
    expect(featureApiSource).toMatch(/import\s+.*bffRequest.*from\s+["'][^"']+\/bff-request["']/);
  });
});
