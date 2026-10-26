import React from "react";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { FinanceScreen } from "../features/finance/FinanceScreen";
import * as api from "../features/finance/api";

vi.mock("../features/finance/api", () => ({
  getFinance: vi.fn(),
  previewFinance: vi.fn(),
  executeFinance: vi.fn(),
}));
vi.mock("../components/i18n-provider", () => ({ useI18n: () => ({ lang: "vi", t: (s: string) => s }) }));
vi.mock("../components/notification-provider", () => ({ useNotification: () => ({ success: vi.fn() }) }));
vi.mock("../hooks/use-page-header", () => ({ usePageHeader: vi.fn() }));
vi.mock("../features/accounts/api", () => ({
  listAccounts: vi
    .fn()
    .mockResolvedValue([{ id: "bank", name: "MUFG", type: "bank", currency: "JPY", currentBalance: 10000 }]),
}));
vi.mock("../features/categories/api", () => ({ listCategories: vi.fn().mockResolvedValue([]) }));
vi.mock("../features/transactions/api", () => ({
  listTransactions: vi.fn().mockResolvedValue({ items: [], total: 0, page: 0, size: 25 }),
}));

describe("finance workflows", () => {
  beforeEach(() => {
    vi.mocked(api.getFinance).mockResolvedValue({
      version: 0,
      loans: [],
      cards: [],
      reconciliations: [],
      reversedOperations: [],
    });
    vi.mocked(api.previewFinance).mockResolvedValue({
      version: 0,
      revision: "revision",
      accountId: "bank",
      expectedBalance: 10000,
      actualBalance: 9000,
      delta: -1000,
      bookBalance: 10000,
      pendingBalance: 0,
      futureBalance: 0,
    });
    vi.mocked(api.executeFinance).mockResolvedValue({
      id: "operation",
      targetId: "loan",
      version: 1,
      transactionIds: [],
    });
    vi.clearAllMocks();
  });
  it("previews a new loan and only moves money after confirmation", async () => {
    render(<FinanceScreen />);
    fireEvent.click(await screen.findByRole("button", { name: "Thêm khoản vay / cho vay" }));
    fireEvent.change(screen.getByLabelText("Người đối ứng"), { target: { value: "Bạn A" } });
    fireEvent.change(screen.getByLabelText("Số tiền gốc"), { target: { value: "1000" } });
    fireEvent.change(screen.getByLabelText("Tài khoản tiền"), { target: { value: "bank" } });
    fireEvent.click(screen.getByRole("button", { name: "Xem trước" }));
    await screen.findByRole("button", { name: "Xác nhận" });
    expect(api.executeFinance).not.toHaveBeenCalled();
    fireEvent.click(screen.getByRole("button", { name: "Xác nhận" }));
    await waitFor(() =>
      expect(api.executeFinance).toHaveBeenCalledWith(
        "create_loan",
        expect.objectContaining({
          counterparty: "Bạn A",
          amount: 1000,
          accountId: "bank",
          direction: "borrow",
          revision: "revision",
        }),
      ),
    );
  });
  it("retries an uncertain commit with the exact same key and payload", async () => {
    vi.mocked(api.executeFinance).mockRejectedValueOnce(new Error("network"));
    render(<FinanceScreen />);
    fireEvent.click(await screen.findByRole("button", { name: "Đối soát số dư" }));
    fireEvent.change(screen.getByLabelText("Tài khoản tiền"), { target: { value: "bank" } });
    fireEvent.change(screen.getByLabelText("Số dư thực tế"), { target: { value: "9000" } });
    fireEvent.change(screen.getByLabelText("Ghi chú / lý do"), { target: { value: "Đếm tiền" } });
    fireEvent.click(screen.getByRole("button", { name: "Xem trước" }));
    fireEvent.click(await screen.findByRole("button", { name: "Xác nhận" }));
    await screen.findByRole("alert");
    fireEvent.click(screen.getByRole("button", { name: "Xác nhận" }));
    await waitFor(() => expect(api.executeFinance).toHaveBeenCalledTimes(2));
    expect(vi.mocked(api.executeFinance).mock.calls[1]).toEqual(vi.mocked(api.executeFinance).mock.calls[0]);
  });
  it("recovers an expired preview without discarding entered form values", async () => {
    vi.mocked(api.executeFinance).mockRejectedValueOnce(new Error("FINANCE_VERSION_CONFLICT"));
    render(<FinanceScreen />);
    fireEvent.click(await screen.findByRole("button", { name: "Đối soát số dư" }));
    fireEvent.change(screen.getByLabelText("Tài khoản tiền"), { target: { value: "bank" } });
    fireEvent.change(screen.getByLabelText("Số dư thực tế"), { target: { value: "9000" } });
    fireEvent.change(screen.getByLabelText("Ghi chú / lý do"), { target: { value: "Đếm tiền" } });
    fireEvent.click(screen.getByRole("button", { name: "Xem trước" }));
    fireEvent.click(await screen.findByRole("button", { name: "Xác nhận" }));
    await screen.findByRole("alert");
    await waitFor(() => expect(screen.getByRole("button", { name: "Xem trước" })).toBeEnabled());
    expect(screen.getByLabelText("Số dư thực tế")).toHaveValue(9000);
    expect(screen.getByLabelText("Ghi chú / lý do")).toHaveValue("Đếm tiền");
  });
  it("refreshes a stale version during preview while retaining the draft", async () => {
    vi.mocked(api.previewFinance).mockRejectedValueOnce(new Error("FINANCE_VERSION_CONFLICT"));
    render(<FinanceScreen />);
    fireEvent.click(await screen.findByRole("button", { name: "Đối soát số dư" }));
    fireEvent.change(screen.getByLabelText("Tài khoản tiền"), { target: { value: "bank" } });
    fireEvent.change(screen.getByLabelText("Số dư thực tế"), { target: { value: "9000" } });
    fireEvent.change(screen.getByLabelText("Ghi chú / lý do"), { target: { value: "Đếm tiền" } });
    vi.mocked(api.getFinance).mockResolvedValueOnce({
      version: 1,
      loans: [],
      cards: [],
      reconciliations: [],
      reversedOperations: [],
    });
    fireEvent.click(screen.getByRole("button", { name: "Xem trước" }));
    await screen.findByRole("alert");
    await waitFor(() => expect(screen.getByRole("button", { name: "Xem trước" })).toBeEnabled());
    fireEvent.click(screen.getByRole("button", { name: "Xem trước" }));
    await screen.findByRole("button", { name: "Xác nhận" });
    expect(api.previewFinance).toHaveBeenLastCalledWith(
      "reconcile",
      expect.objectContaining({ expectedVersion: 1, amount: 9000, accountId: "bank", note: "Đếm tiền" }),
    );
  });
  it("opens and previews a draft on LAN HTTP without crypto.randomUUID", async () => {
    const original = globalThis.crypto;
    try {
      vi.stubGlobal("crypto", { getRandomValues: original.getRandomValues.bind(original) });
      render(<FinanceScreen />);
      fireEvent.click(await screen.findByRole("button", { name: "Thêm khoản vay / cho vay" }));
      await screen.findByRole("dialog");
      fireEvent.change(screen.getByLabelText("Người đối ứng"), { target: { value: "Bạn A" } });
      fireEvent.change(screen.getByLabelText("Số tiền gốc"), { target: { value: "1000" } });
      fireEvent.click(screen.getByRole("checkbox"));
      fireEvent.click(screen.getByRole("button", { name: "Xem trước" }));
      await screen.findByRole("button", { name: "Xác nhận" });
      expect(api.previewFinance).toHaveBeenCalledWith(
        "create_loan",
        expect.objectContaining({
          commandKey: expect.stringMatching(/^[0-9a-f-]{36}$/),
          openingOnly: true,
          amount: 1000,
        }),
      );
    } finally {
      vi.stubGlobal("crypto", original);
    }
  });
  it("canceling a preview does not commit money", async () => {
    render(<FinanceScreen />);
    fireEvent.click(await screen.findByRole("button", { name: "Đối soát số dư" }));
    fireEvent.change(screen.getByLabelText("Tài khoản tiền"), { target: { value: "bank" } });
    fireEvent.change(screen.getByLabelText("Số dư thực tế"), { target: { value: "9000" } });
    fireEvent.change(screen.getByLabelText("Ghi chú / lý do"), { target: { value: "Đếm tiền" } });
    fireEvent.click(screen.getByRole("button", { name: "Xem trước" }));
    await screen.findByRole("button", { name: "Xác nhận" });
    fireEvent.click(screen.getByRole("button", { name: "Hủy" }));
    expect(api.executeFinance).not.toHaveBeenCalled();
    expect(screen.queryByRole("dialog")).not.toBeInTheDocument();
  });
});
