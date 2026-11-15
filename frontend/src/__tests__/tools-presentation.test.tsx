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
          "navGroups.tools": "Công cụ",
          "nav.importAndOcr": "Công cụ",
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
import { QueryProvider } from "../components/query-provider";
import { ImportHistoryScreen } from "../features/import-pdf/ImportHistoryScreen";
import ToolsLandingPage from "../app/(protected)/tools/page";
import ImportPdfPage from "../app/(protected)/tools/import-pdf/page";

describe("Import and OCR presentation", () => {
  it("shows one page heading and preserves breadcrumb and actions on PDF history", () => {
    vi.stubGlobal(
      "fetch",
      vi.fn().mockResolvedValue(new Response(JSON.stringify({ items: [], total: 0 }), { status: 200 })),
    );
    try {
      render(
        <QueryProvider>
          <AppShell device="desktop">
            <ImportHistoryScreen />
          </AppShell>
        </QueryProvider>,
      );
      expect(screen.getAllByRole("heading", { level: 1 })).toHaveLength(1);
      expect(screen.getByRole("heading", { level: 1 })).toHaveTextContent("Import history");
      expect(screen.getByRole("navigation", { name: "Breadcrumb" })).toHaveTextContent("Import history");
      expect(screen.getAllByRole("link", { name: "Start import" }).length).toBeGreaterThan(0);
      expect(screen.getByRole("link", { name: "Back to overview" })).toHaveAttribute(
        "href",
        "/tools/import-pdf",
      );
    } finally {
      vi.unstubAllGlobals();
    }
  });
  it("presents tools as user-facing data entry methods", () => {
    render(
      <AppShell>
        <ToolsLandingPage />
      </AppShell>,
    );
    expect(screen.getByRole("heading", { name: "Công cụ" })).toBeInTheDocument();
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
    expect(screen.getByRole("link", { name: /Công cụ/ })).toHaveAttribute("href", "/tools");
    expect(screen.getByRole("link", { name: /Import statement/ })).toHaveAttribute(
      "href",
      "/tools/import-pdf",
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

  it("removes secondary history action from Mail Import card only while keeping other tool history actions", () => {
    render(<ToolsLandingPage />);
    const mailImportStartLink = screen.getByRole("link", { name: "mailImport.onboarding.startRun" });
    expect(mailImportStartLink).toHaveAttribute("href", "/tools/mail-import");

    const allLinks = screen.getAllByRole("link");
    const mailHistoryLinks = allLinks.filter(
      (link) => link.getAttribute("href") === "/tools/mail-import/history",
    );
    expect(mailHistoryLinks).toHaveLength(0);

    const pdfHistoryLink = screen.getByRole("link", { name: "Import history" });
    expect(pdfHistoryLink).toHaveAttribute("href", "/tools/import-pdf/history");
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

  it("renders EntryCard icon before the title and description with solid CTA styling and tools", () => {
    render(<ToolsLandingPage />);
    const headings = screen.getAllByRole("heading", { level: 2 });
    expect(headings.length).toBe(7);

    headings.forEach((heading) => {
      const topSection = heading.parentElement?.parentElement;
      expect(topSection).not.toBeNull();
      const iconSpan = topSection?.querySelector("span > svg")?.parentElement;
      expect(iconSpan).not.toBeNull();
      // Icon must precede heading in DOM tree
      const position = iconSpan!.compareDocumentPosition(heading);
      expect(position & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy();
    });

    const source = readFileSync(resolve(process.cwd(), "src/app/(protected)/tools/page.tsx"), "utf8");
    expect(source).not.toContain("linear-gradient");
    expect(source).toContain("bg-[var(--color-primary-800)]");
  });
});
