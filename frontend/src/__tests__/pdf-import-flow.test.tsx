import { beforeEach, describe, expect, it, vi } from "vitest";
import { render, screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";

const { notification } = vi.hoisted(() => ({
  notification: { success: vi.fn(), error: vi.fn(), info: vi.fn() },
}));

vi.mock("../components/i18n-provider", () => ({
  useI18n: () => ({ t: (key: string) => key, lang: "en" }),
}));
vi.mock("../components/notification-provider", () => ({
  useNotification: () => notification,
}));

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
    expect(screen.getByText("Upload")).toHaveAttribute("aria-current", "step");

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
    expect(previewBody.get("profileHint")).toBe("AUTO");
    expect(previewBody.get("defaultCurrency")).toBe("JPY");
    expect(new Headers((previewCall[1] as RequestInit).headers).has("Content-Type")).toBe(false);

    expect(screen.getByText("Review")).toHaveAttribute("aria-current", "step");
    expect(container.querySelector('[data-layout="import-desktop-table"]')).toBeInTheDocument();
    expect(container.querySelector('[data-layout="import-desktop-table"]')).not.toHaveClass("hidden");
    expect(container.querySelector('[data-layout="import-mobile-cards"]')).not.toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "Continue to issues" }));

    expect(
      within(screen.getByRole("list", { name: "Import progress" })).getByText("Resolve issues"),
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
      categoryId: null,
      noteTemplate: "{description}",
      dedupeStrategy: "SKIP",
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
