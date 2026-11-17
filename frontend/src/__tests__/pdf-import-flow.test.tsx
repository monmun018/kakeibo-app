import { beforeEach, describe, expect, it, vi } from "vitest";
import { fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";

const { notification } = vi.hoisted(() => ({
  notification: { success: vi.fn(), error: vi.fn(), info: vi.fn() },
}));

vi.mock("../components/i18n-provider", async (importOriginal) => {
  const actual = await importOriginal<typeof import("../components/i18n-provider")>();
  return {
    ...actual,
    useI18n: () => ({
      t: (key: string, params?: Record<string, string | number>) => actual.translate("en", key, params),
      lang: "en",
    }),
  };
});
vi.mock("../components/notification-provider", () => ({
  useNotification: () => notification,
}));

import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { translate } from "../components/i18n-provider";
import { DeviceProvider } from "../components/device-provider";
import { PdfImportFlow } from "../features/import-pdf/PdfImportFlow";

const accounts = [{ id: "acct-1", name: "Cash", currency: "JPY" }];
const categories = [{ id: "cat-1", name: "Transport", type: "expense" }];

function json(value: unknown, status = 200) {
  return new Response(JSON.stringify(value), { status, headers: { "Content-Type": "application/json" } });
}

describe("PdfImportFlow", () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  it("explains how to create an account before importing", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn(async () => json([])),
    );
    const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
    render(
      <QueryClientProvider client={client}>
        <PdfImportFlow />
      </QueryClientProvider>,
    );
    expect(await screen.findByText(/No accounts available/)).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Create account" })).toHaveAttribute("href", "/accounts");
    expect(screen.getByRole("combobox", { name: /Destination account/ })).toBeDisabled();
    expect(screen.getByRole("button", { name: "Create preview" })).toBeDisabled();
  });

  it("keeps the reference loading error visible after a file is chosen", async () => {
    const user = userEvent.setup();
    vi.stubGlobal("fetch", vi.fn().mockRejectedValue(new Error("offline")));
    const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
    render(
      <QueryClientProvider client={client}>
        <PdfImportFlow />
      </QueryClientProvider>,
    );
    await screen.findByText("Could not load import options.");
    await user.upload(
      screen.getByLabelText("Choose PDF statement"),
      new File(["pdf"], "statement.pdf", { type: "application/pdf" }),
    );
    expect(screen.getByText("Could not load import options.")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Try again" })).toBeInTheDocument();
  });

  it("does not allow changing the file or account while preview is being created", async () => {
    const user = userEvent.setup();
    let finishPreview: (response: Response) => void = () => {};
    const pending = new Promise<Response>((resolve) => {
      finishPreview = resolve;
    });
    vi.stubGlobal(
      "fetch",
      vi.fn(async (input: RequestInfo | URL) => {
        const url = String(input);
        if (url.endsWith("/accounts")) return json(accounts);
        if (url.endsWith("/categories")) return json(categories);
        return pending;
      }),
    );
    const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
    render(
      <QueryClientProvider client={client}>
        <PdfImportFlow />
      </QueryClientProvider>,
    );
    await screen.findByRole("option", { name: "Cash (JPY)" });
    const picker = screen.getByLabelText("Choose PDF statement");
    await user.upload(picker, new File(["pdf"], "first.pdf", { type: "application/pdf" }));
    await user.click(screen.getByRole("button", { name: "Create preview" }));
    expect(picker).toBeDisabled();
    expect(screen.getByLabelText("Destination account")).toBeDisabled();
    fireEvent.drop(picker.closest("label")!, {
      dataTransfer: { files: [new File(["pdf"], "second.pdf", { type: "application/pdf" })] },
    });
    expect(screen.getByText("first.pdf")).toBeInTheDocument();
    finishPreview(json({ previewId: "pending", parserVersion: "1", items: [], warnings: [] }));
    await screen.findByText("Review transactions");
  });

  it("provides translated labels for all supported languages", () => {
    expect(translate("vi", "pdfImport.advancedOptions")).toBe("Tùy chọn nâng cao");
    expect(translate("ja", "pdfImport.advancedOptions")).toBe("詳細設定");
    expect(translate("en", "pdfImport.advancedOptions")).toBe("Advanced options");
  });

  it("keeps optional settings collapsed and lets users configure them before preview", async () => {
    const user = userEvent.setup();
    vi.stubGlobal(
      "fetch",
      vi.fn(async (input: RequestInfo | URL) =>
        String(input).endsWith("/accounts") ? json(accounts) : json(categories),
      ),
    );
    render(<PdfImportFlow />);
    await screen.findByRole("option", { name: "Cash (JPY)" });
    expect(screen.getByText("Advanced options").closest("details")).not.toHaveAttribute("open");
    await user.click(screen.getByText("Advanced options"));
    expect(screen.getByLabelText("Duplicate handling")).toBeVisible();
    expect(screen.getByLabelText("Duplicate handling")).toHaveValue("SKIP");
  });

  it("preserves preview and commit contracts across the four-step responsive flow", async () => {
    const user = userEvent.setup();
    const fetchMock = vi.fn(async (input: RequestInfo | URL, _init?: RequestInit) => {
      const url = String(input);
      if (url === "/api/bff/accounts") return json(accounts);
      if (url === "/api/bff/categories") return json(categories);
      if (url.endsWith("/preview")) {
        return json({
          previewId: "preview-1",
          parserVersion: "1",
          items: [
            {
              id: "row-0",
              txnDate: "2026-07-01",
              description: "Train",
              amountSigned: -180,
              currency: "JPY",
              type: "EXPENSE",
            },
            {
              id: "row-1",
              txnDate: "2026-07-02",
              description: "Duplicate",
              amountSigned: -200,
              currency: "JPY",
              type: "EXPENSE",
            },
          ],
          warnings: [{ code: "DUPLICATE", message: "Possible duplicate", rowIndex: 1 }],
        });
      }
      if (url.endsWith("/commit")) return json({ created: 1, skipped: 0, warnings: 1, skippedReasons: [] });
      return json({}, 404);
    });
    vi.stubGlobal("fetch", fetchMock);

    const { container } = render(<PdfImportFlow />);
    await screen.findByRole("option", { name: "Cash (JPY)" });
    expect(screen.getByText("Choose file")).toHaveAttribute("aria-current", "step");
    await user.click(screen.getByText("Advanced options"));
    await user.selectOptions(screen.getByLabelText("Default category"), "cat-1");
    await user.selectOptions(screen.getByLabelText("Parser profile"), "SUICA");
    await user.selectOptions(screen.getByLabelText("Duplicate handling"), "ABORT");
    await user.clear(screen.getByLabelText("Note template"));
    await user.type(screen.getByLabelText("Note template"), "Imported statement");

    const file = new File(["pdf"], "history.pdf", { type: "application/pdf" });
    await user.upload(screen.getByLabelText("Choose PDF statement"), file);
    await user.click(screen.getByRole("button", { name: "Create preview" }));

    await waitFor(() =>
      expect(fetchMock).toHaveBeenCalledWith(
        "/api/bff/transactions/import/pdf/preview",
        expect.objectContaining({ method: "POST" }),
      ),
    );
    const previewCall = fetchMock.mock.calls.find(([url]) => String(url).endsWith("/preview"))!;
    const previewBody = (previewCall[1] as RequestInit).body as FormData;
    expect(previewBody.get("file")).toBe(file);
    expect(previewBody.get("profileHint")).toBe("SUICA");
    expect(previewBody.get("defaultCurrency")).toBe("JPY");
    expect(new Headers((previewCall[1] as RequestInit).headers).has("Content-Type")).toBe(false);

    expect(screen.getByText("Review")).toHaveAttribute("aria-current", "step");
    expect(container.querySelector('[data-layout="import-desktop-table"]')).toBeInTheDocument();
    expect(container.querySelector('[data-layout="import-desktop-table"]')).not.toHaveClass("hidden");
    expect(container.querySelector('[data-layout="import-mobile-cards"]')).not.toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "Continue to issues" }));

    expect(
      within(screen.getByRole("list", { name: "Import progress" })).getByText("Check issues"),
    ).toHaveAttribute("aria-current", "step");
    const warning = screen.getByText("Possible duplicate").closest("article")!;
    await user.click(within(warning).getByRole("button", { name: "Exclude Duplicate" }));
    await user.click(screen.getByRole("button", { name: "Continue to confirm" }));

    expect(
      within(screen.getByRole("list", { name: "Import progress" })).getByText("Confirm"),
    ).toHaveAttribute("aria-current", "step");
    expect(screen.getByText("1 transaction selected")).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "Import 1 transaction" }));

    await waitFor(() =>
      expect(fetchMock).toHaveBeenCalledWith(
        "/api/bff/transactions/import/pdf/commit",
        expect.objectContaining({ method: "POST" }),
      ),
    );
    const commitCall = fetchMock.mock.calls.find(([url]) => String(url).endsWith("/commit"))!;
    expect(JSON.parse(String((commitCall[1] as RequestInit).body))).toEqual({
      previewId: "preview-1",
      accountId: "acct-1",
      categoryId: "cat-1",
      noteTemplate: "Imported statement",
      dedupeStrategy: "ABORT",
      selectedRowIds: ["row-0"],
    });
    expect(await screen.findByText("Import complete")).toBeInTheDocument();
    expect(screen.getByText("1 created")).toBeInTheDocument();
  });

  it("renders only mobile preview cards when mounted inside a locked mobile DeviceProvider", async () => {
    const user = userEvent.setup();
    const fetchMock = vi.fn(async (input: RequestInfo | URL) => {
      const url = String(input);
      if (url === "/api/bff/accounts") return json(accounts);
      if (url === "/api/bff/categories") return json(categories);
      if (url.endsWith("/preview")) {
        return json({
          previewId: "preview-mobile",
          parserVersion: "1",
          items: [
            {
              id: "row-0",
              txnDate: "2026-08-01",
              description: "Lawson",
              amountSigned: -650,
              currency: "JPY",
              type: "EXPENSE",
            },
          ],
          warnings: [],
        });
      }
      return json({ error: { code: "NOT_FOUND" } }, 404);
    });
    vi.stubGlobal("fetch", fetchMock);

    const { container } = render(
      <DeviceProvider device="mobile" locked>
        <PdfImportFlow />
      </DeviceProvider>,
    );
    await screen.findByRole("option", { name: "Cash (JPY)" });

    const file = new File(["%PDF-1.4"], "statement.pdf", { type: "application/pdf" });
    await user.upload(screen.getByLabelText("Choose PDF statement"), file);
    await user.click(screen.getByRole("button", { name: "Create preview" }));

    expect(await screen.findByText("Review transactions")).toBeInTheDocument();
    expect(container.querySelector('[data-layout="import-mobile-cards"]')).toBeInTheDocument();
    expect(container.querySelector('[data-layout="import-mobile-cards"]')).not.toHaveClass("md:hidden");
    expect(container.querySelector('[data-layout="import-desktop-table"]')).not.toBeInTheDocument();
  });
});
