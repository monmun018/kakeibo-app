import { readFileSync } from "node:fs";
import { resolve } from "node:path";
import { describe, expect, it, vi } from "vitest";
import { render, screen } from "@testing-library/react";

vi.mock("next/navigation", () => ({
  usePathname: () => "/tools",
  useRouter: () => ({
    replace: vi.fn(),
    refresh: vi.fn(),
  }),
}));

vi.mock("../components/protected-shell", () => ({
  ProtectedShell: ({ children }: { children: React.ReactNode }) => <>{children}</>,
}));
vi.mock("../components/i18n-provider", () => ({
  useI18n: () => ({
    t: (key: string) =>
      (
        ({
          "navGroups.tools": "Import & OCR",
          "nav.importAndOcr": "Import & OCR",
          "nav.tools": "Tools",
          "nav.importStatement": "Import statement",
          "nav.scanReceipt": "Scan receipt",
          "toolsPage.title": "Add financial data",
          "toolsPage.description": "Choose how you want to add records.",
          "toolsPage.importDescription": "Upload a statement and review every row before importing.",
          "toolsPage.scanDescription": "Scan a receipt and confirm the extracted details.",
          "toolsPage.startImport": "Start import",
          "toolsPage.importHistory": "Import history",
          "toolsPage.openScanner": "Open scanner",
        }) as Record<string, string>
      )[key] || key,
  }),
}));

import { AppShell } from "../components/app-shell";
import ToolsLandingPage from "../app/(protected)/tools/page";
import ImportPdfPage from "../app/(protected)/tools/import-pdf/page";

describe("Import and OCR presentation", () => {
  it("presents tools as user-facing data entry methods", () => {
    render(
      <AppShell>
        <ToolsLandingPage />
      </AppShell>,
    );
    expect(screen.getByRole("heading", { name: "Import & OCR" })).toBeInTheDocument();
    expect(screen.getByRole("heading", { name: "Import statement" })).toBeInTheDocument();
    expect(screen.getByRole("heading", { name: "Scan receipt" })).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Start import" })).toHaveAttribute(
      "href",
      "/tools/import-pdf/start",
    );
    expect(screen.getByRole("link", { name: "Open scanner" })).toHaveAttribute("href", "/tools/receipt-ocr");
  });

  it("keeps import start and history as the overview actions", () => {
    render(<ImportPdfPage />);
    expect(screen.getByRole("link", { name: "Start import" })).toHaveAttribute(
      "href",
      "/tools/import-pdf/start",
    );
    expect(screen.getByRole("link", { name: "Import history" })).toHaveAttribute(
      "href",
      "/tools/import-pdf/history",
    );
  });

  it("keeps email import under Tools without adding a high-level navigation item", () => {
    render(<ToolsLandingPage />);
    expect(screen.getByRole("link", { name: "mailImport.onboarding.startRun" })).toHaveAttribute(
      "href",
      "/tools/mail-import",
    );
    const navigationSource = readFileSync(resolve(process.cwd(), "src/lib/navigation.ts"), "utf8");
    expect(navigationSource).not.toContain('href: "/tools/mail-import"');
  });

  it("uses shared async states and semantic tokens in the OCR inbox", () => {
    const source = readFileSync(
      resolve(process.cwd(), "src/features/receipts/ReceiptInboxScreen.tsx"),
      "utf8",
    );
    expect(source).toMatch(/ErrorState/);
    expect(source).toMatch(/LoadingState/);
    expect(source).toMatch(/EmptyState/);
    expect(source).not.toMatch(/border-(slate|rose)-|bg-(slate|blue|rose)-|text-(slate|sky|rose)-/);
  });
});
