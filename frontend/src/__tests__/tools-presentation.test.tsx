import { readFileSync } from "node:fs";
import { resolve } from "node:path";
import { describe, expect, it, vi } from "vitest";
import { render, screen, waitFor, within } from "@testing-library/react";

vi.mock("next/navigation", () => ({
  redirect: vi.fn(),
  usePathname: () => "/tools/import-pdf/history",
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
          "nav.intake": "Inbox",
          "nav.importIcPdf": "Import IC PDF",
          "intake.sourcesNav": "Intake sources",
          "intake.tabs.receipts": "Receipts",
          "intake.tabs.email": "Email",
          "intake.tabs.icPdf": "IC PDF",
          "pdfImport.previous": "Prev",
          "pdfImport.next": "Next",
          "pdfImport.openDetail": "Open detail",
          "pdfImport.historyEmpty": "No import history yet",
          "pdfImport.historyEmptyDescription": "IC PDF previews appear here for later review.",
        }) as Record<string, string>
      )[key] || key,
  }),
}));

import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { AppShell } from "../components/app-shell";
import { IntakeSourceTabs } from "../components/intake-source-tabs";
import { QueryProvider } from "../components/query-provider";
import { ImportHistoryScreen } from "../features/import-pdf/ImportHistoryScreen";
import ToolsLandingPage from "../app/(protected)/tools/page";
import ImportPdfPage from "../app/(protected)/tools/import-pdf/page";
import { redirect } from "next/navigation";

describe("Import and OCR presentation", () => {
  it("shows one page heading and unified intake source tabs on IC PDF history", async () => {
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
      expect(screen.getByRole("heading", { level: 1 })).toHaveTextContent("Inbox");

      const tabs = screen.getByRole("navigation", { name: "Intake sources" });
      expect(within(tabs).getByRole("link", { name: "Receipts" })).toHaveAttribute(
        "href",
        "/tools/receipt-ocr",
      );
      expect(within(tabs).getByRole("link", { name: "Email" })).toHaveAttribute("href", "/tools/mail-import");
      expect(within(tabs).getByRole("link", { name: "IC PDF" })).toHaveAttribute("aria-current", "page");

      await waitFor(() =>
        expect(
          screen.getByRole("link", { name: "Import IC PDF" }).closest('[data-ui="empty-state"]'),
        ).not.toBeNull(),
      );
      expect(screen.queryByRole("button", { name: "Prev" })).not.toBeInTheDocument();
      expect(screen.getByRole("link", { name: "Import IC PDF" })).toHaveAttribute(
        "href",
        "/tools/import-pdf/start",
      );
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
      vi.fn().mockResolvedValue(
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
      expect(screen.getByRole("link", { name: "Import IC PDF" })).toHaveAttribute(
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

  it("redirects the legacy /tools route to the receipts intake tab", () => {
    ToolsLandingPage();
    expect(redirect).toHaveBeenCalledWith("/tools/receipt-ocr");
  });

  it("redirects the former overview URL to import history", () => {
    ImportPdfPage();
    expect(redirect).toHaveBeenCalledWith("/tools/import-pdf/history");
  });

  it("highlights the active intake source tab cleanly", () => {
    render(<IntakeSourceTabs active="email" />);
    const tabs = screen.getByRole("navigation", { name: "Intake sources" });
    expect(within(tabs).getByRole("link", { name: "Receipts" })).not.toHaveAttribute("aria-current");
    expect(within(tabs).getByRole("link", { name: "Email" })).toHaveAttribute("aria-current", "page");
    expect(within(tabs).getByRole("link", { name: "IC PDF" })).not.toHaveAttribute("aria-current");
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
