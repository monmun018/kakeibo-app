import { readFileSync } from "node:fs";
import { resolve } from "node:path";
import { describe, expect, it, vi } from "vitest";
import { render, screen, waitFor } from "@testing-library/react";

vi.mock("next/navigation", () => ({
  redirect: vi.fn(),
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
          "pdfImport.startImport": "Start import",
          "pdfImport.previous": "Prev",
          "pdfImport.next": "Next",
          "pdfImport.openDetail": "Open detail",
          "pdfImport.historyEmpty": "No import history yet",
          "pdfImport.historyEmptyDescription": "After importing a statement, you can review it here.",
          "toolsPage.startImport": "Start import",
          "toolsPage.importHistory": "Import history",
          "toolsPage.openScanner": "Open scanner",
        }) as Record<string, string>
      )[key] || key,
  }),
}));

import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { AppShell } from "../components/app-shell";
import { QueryProvider } from "../components/query-provider";
import { ImportHistoryScreen } from "../features/import-pdf/ImportHistoryScreen";
import ToolsLandingPage from "../app/(protected)/tools/page";
import ImportPdfPage from "../app/(protected)/tools/import-pdf/page";
import { redirect } from "next/navigation";

describe("Import and OCR presentation", () => {
  it("shows one page heading and preserves breadcrumb and actions on PDF history", async () => {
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
      await waitFor(() =>
        expect(
          screen.getByRole("link", { name: "Start import" }).closest('[data-ui="empty-state"]'),
        ).not.toBeNull(),
      );
      expect(screen.queryByRole("button", { name: "Prev" })).not.toBeInTheDocument();
      expect(screen.getByRole("link", { name: "Start import" })).toHaveAttribute(
        "href",
        "/tools/import-pdf/start",
      );
      expect(screen.queryByRole("link", { name: "Back to overview" })).not.toBeInTheDocument();
      expect(screen.queryByRole("link", { name: "Overview" })).not.toBeInTheDocument();
    } finally {
      vi.unstubAllGlobals();
    }
  });
  it("shows the start action and pagination when history spans multiple pages", async () => {
    const history = {
      items: [
        {
          id: "sample",
          title: "statement.pdf",
          parserVersion: "1",
          warningsCount: 0,
          parsedRows: 2,
          createdAt: "2026-11-15T00:00:00Z",
        },
      ],
      page: 0,
      size: 20,
      total: 21,
    };
    vi.stubGlobal(
      "fetch",
      vi
        .fn()
        .mockResolvedValue(
          new Response(JSON.stringify(history), {
            status: 200,
            headers: { "Content-Type": "application/json" },
          }),
        ),
    );
    const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
    try {
      render(
        <QueryClientProvider client={client}>
          <AppShell device="desktop">
            <ImportHistoryScreen />
          </AppShell>
        </QueryClientProvider>,
      );
      expect(await screen.findByText("statement.pdf")).toBeInTheDocument();
      expect(screen.getByRole("link", { name: "Start import" })).toHaveAttribute(
        "href",
        "/tools/import-pdf/start",
      );
      expect(screen.getByRole("link", { name: "Open detail" })).toHaveAttribute(
        "href",
        "/tools/import-pdf/history/sample",
      );
      expect(screen.getByRole("button", { name: "Next" })).toBeEnabled();
    } finally {
      vi.unstubAllGlobals();
    }
  });
  it("redirects the former overview URL to import history", () => {
    ImportPdfPage();
    expect(redirect).toHaveBeenCalledWith("/tools/import-pdf/history");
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
