import { beforeEach, describe, expect, it, vi } from "vitest";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { I18nProvider } from "../components/i18n-provider";
import { ShellHeader } from "../components/shell/ShellHeader";
import { cancelReceipt } from "../features/receipts/api";
import { ReceiptInboxScreen } from "../features/receipts/ReceiptInboxScreen";
import type { ReceiptSummary } from "../features/receipts/model";

vi.mock("../features/receipts/api", async (importOriginal) => ({
  ...(await importOriginal<typeof import("../features/receipts/api")>()),
  cancelReceipt: vi.fn(),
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
    fireEvent.click(screen.getByRole("button", { name: "Remove receipt" }));
    expect(cancelReceipt).not.toHaveBeenCalled();
    fireEvent.click(screen.getByRole("button", { name: "Remove from list" }));
    await waitFor(() => expect(screen.queryByText("Aeon Mall")).not.toBeInTheDocument());
    expect(cancelReceipt).toHaveBeenCalledWith(receipt.id, expect.any(String));
  });

  it("offers the linked transaction for a posted receipt", () => {
    renderReceipts([{ ...receipt, status: "POSTED", transactionId: "tx-1" }]);
    fireEvent.click(screen.getByRole("button", { name: /Posted/ }));
    expect(screen.getByRole("button", { name: "View transaction" })).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Remove receipt" })).not.toBeInTheDocument();
  });
});
