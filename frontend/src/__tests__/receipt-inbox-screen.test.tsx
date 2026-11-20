import { beforeEach, describe, expect, it, vi } from "vitest";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { I18nProvider } from "../components/i18n-provider";
import { ShellHeader } from "../components/shell/ShellHeader";
import { cancelReceipt, fetchReceipts } from "../features/receipts/api";
import { ReceiptInboxScreen } from "../features/receipts/ReceiptInboxScreen";
import type { ReceiptSummary } from "../features/receipts/model";

vi.mock("../features/receipts/api", async (importOriginal) => ({
  ...(await importOriginal<typeof import("../features/receipts/api")>()),
  cancelReceipt: vi.fn(),
  fetchReceipts: vi.fn(),
  fetchReceiptCapabilities: vi.fn(async () => null),
}));

const receipt: ReceiptSummary = {
  id: "rcpt-1",
  status: "REVIEW_READY",
  version: 1,
  fileName: "receipt.jpg",
  merchantName: "Aeon Mall",
  totalAmount: "4500.00",
  currency: "JPY",
  transactionDate: "2026-09-06",
  thumbnailUrl: "/thumb1.jpg",
  transactionId: null,
  availableActions: [],
  createdAt: "2026-09-06T10:00:00Z",
  updatedAt: "2026-09-06T10:00:00Z",
};

function renderReceipts(receipts = [receipt]) {
  return render(
    <I18nProvider>
      <ShellHeader variant="desktop" />
      <ReceiptInboxScreen initialReceipts={receipts} onOpenReceipt={vi.fn()} />
    </I18nProvider>,
  );
}

beforeEach(() => {
  localStorage.setItem("lang", "en");
  vi.clearAllMocks();
});

describe("ReceiptInboxScreen", () => {
  it("renders non-ISO OCR currency labels without crashing", () => {
    renderReceipts([{ ...receipt, currency: "円" }]);
    expect(screen.getByText("Aeon Mall")).toBeInTheDocument();
    expect(screen.getByText(/4,500.*円/)).toBeInTheDocument();
  });

  it("localizes the status filter and receipt action in Japanese", () => {
    localStorage.setItem("lang", "ja");
    renderReceipts();
    expect(screen.getByRole("button", { name: /要確認/ })).toBeInTheDocument();
    expect(screen.getByText("Aeon Mall")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "確認する" })).toBeInTheDocument();
  });

  it("removes an unposted receipt only after confirmation", async () => {
    vi.mocked(cancelReceipt).mockResolvedValueOnce({ ...receipt, status: "CANCELLED" });
    renderReceipts();
    fireEvent.click(screen.getByRole("checkbox", { name: "Select Aeon Mall" }));
    fireEvent.click(screen.getByRole("button", { name: "Remove selected" }));
    expect(cancelReceipt).not.toHaveBeenCalled();
    fireEvent.click(screen.getByRole("button", { name: "Remove from list" }));
    await waitFor(() => expect(screen.queryByText("Aeon Mall")).not.toBeInTheDocument());
    expect(cancelReceipt).toHaveBeenCalledWith(receipt.id, expect.any(String));
  });

  it("selects eligible receipts across unloaded pages", async () => {
    const pageOne = Object.assign(
      Array.from({ length: 20 }, (_, i) => ({ ...receipt, id: `page-one-${i}` })),
      { nextCursor: "next" },
    );
    const pageTwo = Object.assign([{ ...receipt, id: "rcpt-2", merchantName: "Second" }], {
      nextCursor: null,
    });
    vi.mocked(fetchReceipts)
      .mockResolvedValueOnce(pageOne)
      .mockResolvedValueOnce(pageOne)
      .mockResolvedValueOnce(pageTwo);
    render(
      <I18nProvider>
        <ShellHeader variant="desktop" />
        <ReceiptInboxScreen />
      </I18nProvider>,
    );
    await screen.findAllByText("Aeon Mall");
    fireEvent.click(screen.getByRole("button", { name: "Select all" }));
    await screen.findByText("21 selected");
    expect(fetchReceipts).toHaveBeenCalledWith("REVIEW_READY", "next", 100);
    expect(screen.getAllByRole("checkbox", { name: "Select Aeon Mall" })[0]).toBeChecked();
  });

  it("keeps failed receipts selected after a partial removal", async () => {
    const second = { ...receipt, id: "rcpt-2", merchantName: "Another shop" };
    vi.mocked(cancelReceipt)
      .mockResolvedValueOnce({ ...receipt, status: "CANCELLED" })
      .mockRejectedValueOnce(new Error("offline"));
    renderReceipts([receipt, second]);
    fireEvent.click(screen.getByRole("button", { name: "Select all" }));
    await screen.findByText("2 selected");
    fireEvent.click(screen.getByRole("button", { name: "Remove selected" }));
    fireEvent.click(screen.getByRole("button", { name: "Remove from list" }));
    await waitFor(() => expect(screen.queryByText("Aeon Mall")).not.toBeInTheDocument());
    expect(screen.getByRole("checkbox", { name: "Select Another shop" })).toBeChecked();
    expect(screen.getByText("1 selected")).toBeInTheDocument();
  });

  it("excludes posted receipts from select all", async () => {
    renderReceipts([receipt, { ...receipt, id: "posted", status: "POSTED", merchantName: "Posted" }]);
    fireEvent.click(screen.getByRole("button", { name: /^All/ }));
    fireEvent.click(screen.getByRole("button", { name: "Select all" }));
    await screen.findByText("1 selected");
    expect(screen.getByRole("checkbox", { name: "Select Posted" })).toBeDisabled();
  });

  it("offers the linked transaction for a posted receipt", () => {
    renderReceipts([{ ...receipt, status: "POSTED", transactionId: "tx-1" }]);
    fireEvent.click(screen.getByRole("button", { name: /Posted/ }));
    expect(screen.getByRole("button", { name: "View transaction" })).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Remove receipt" })).not.toBeInTheDocument();
  });
});
