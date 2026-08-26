import React from "react";
import { fireEvent, render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { describe, expect, it, vi } from "vitest";
import { I18nProvider } from "../components/i18n-provider";
import { TransactionScopedReviewSurface } from "../features/transactions/components/TransactionScopedReviewSurface";
import type { Transaction } from "../features/transactions/model";

const mockTransactions: Transaction[] = [
  {
    transactionId: "txn-1",
    type: "expense",
    amount: 50000,
    currency: "VND",
    txnDate: "2026-08-15",
    accountId: "acc-cash",
    categoryId: "cat-coffee",
    note: "Cà phê sáng",
  },
  {
    transactionId: "txn-2",
    type: "income",
    amount: 10000000,
    currency: "VND",
    txnDate: "2026-08-14",
    accountId: "acc-bank",
    categoryId: "cat-salary",
    note: "Tiền lương tháng 8",
  },
  {
    transactionId: "txn-3",
    type: "transfer",
    amount: 500000,
    currency: "VND",
    txnDate: "2026-08-13",
    accountId: "acc-bank",
    toAccountId: "acc-cash",
    note: "Rút tiền ATM",
  },
];

const accountMap: Record<string, string> = {
  "acc-cash": "Ví tiền mặt",
  "acc-bank": "Tài khoản VCB",
};

const categoryMap: Record<string, string> = {
  "cat-coffee": "Ăn uống",
  "cat-salary": "Lương",
};

const accountName = (id?: string) => (id ? accountMap[id] || id : "—");
const categoryName = (id?: string) => (id ? categoryMap[id] || id : "—");

function renderSurface(props: Partial<React.ComponentProps<typeof TransactionScopedReviewSurface>> = {}) {
  const defaultProps: React.ComponentProps<typeof TransactionScopedReviewSurface> = {
    isOpen: true,
    onClose: vi.fn(),
    onEdit: vi.fn(),
    onDelete: vi.fn(),
    title: "15 tháng 8, 2026",
    description: "3 giao dịch",
    transactions: mockTransactions,
    accountName,
    categoryName,
    ...props,
  };

  return {
    ...render(
      <I18nProvider>
        <TransactionScopedReviewSurface {...defaultProps} />
      </I18nProvider>,
    ),
    props: defaultProps,
  };
}

describe("TransactionScopedReviewSurface", () => {
  it("renders collection view with transactions in a single dialog boundary", () => {
    renderSurface();

    // Dialog is present
    const dialogs = screen.getAllByRole("dialog");
    expect(dialogs).toHaveLength(1);

    // Header title and description
    expect(screen.getByText("15 tháng 8, 2026")).toBeInTheDocument();
    expect(screen.getByText("3 giao dịch")).toBeInTheDocument();

    // Transactions list items
    expect(screen.getByText("Cà phê sáng")).toBeInTheDocument();
    expect(screen.getByText("Tiền lương tháng 8")).toBeInTheDocument();
    expect(screen.getByText("Rút tiền ATM")).toBeInTheDocument();
  });

  it("navigates from collection view to detail view and back to collection without nesting dialogs", async () => {
    const user = userEvent.setup();
    renderSurface();

    // Click first transaction to navigate to detail view
    const firstRow = screen.getByRole("button", { name: /Mở giao dịch Cà phê sáng|Cà phê sáng/i });
    await user.click(firstRow);

    // Still exactly 1 dialog boundary (no nested dialogs)
    expect(screen.getAllByRole("dialog")).toHaveLength(1);

    // Detail view is shown
    expect(screen.getByRole("button", { name: /sửa|edit/i })).toBeInTheDocument();
    expect(screen.getByRole("button", { name: /xóa|delete/i })).toBeInTheDocument();

    // Click back button to return to collection view
    const backBtn = screen.getByRole("button", { name: /quay lại|back/i });
    await user.click(backBtn);

    // Back to collection
    expect(screen.getByText("Tiền lương tháng 8")).toBeInTheDocument();
    expect(screen.getAllByRole("dialog")).toHaveLength(1);
  });

  it("renders detail view directly when selectedTransaction is provided", () => {
    renderSurface({ selectedTransaction: mockTransactions[1] });

    // Directly in detail view
    expect(screen.getAllByText("Tiền lương tháng 8").length).toBeGreaterThan(0);
    expect(screen.getByRole("button", { name: /sửa|edit/i })).toBeInTheDocument();
    expect(screen.getByRole("button", { name: /xóa|delete/i })).toBeInTheDocument();
    expect(screen.getAllByRole("dialog")).toHaveLength(1);
  });

  it("triggers onEdit and onDelete callbacks from detail view", async () => {
    const user = userEvent.setup();
    const onEdit = vi.fn();
    const onDelete = vi.fn();

    renderSurface({
      selectedTransaction: mockTransactions[0],
      onEdit,
      onDelete,
    });

    const editBtn = screen.getByRole("button", { name: /sửa|edit/i });
    await user.click(editBtn);
    expect(onEdit).toHaveBeenCalledWith(mockTransactions[0]);

    const deleteBtn = screen.getByRole("button", { name: /xóa|delete/i });
    await user.click(deleteBtn);
    expect(onDelete).toHaveBeenCalledWith(mockTransactions[0]);
  });

  it("invokes onClose when close button is clicked", async () => {
    const user = userEvent.setup();
    const onClose = vi.fn();

    renderSurface({ onClose });

    const closeBtn = screen.getByRole("button", { name: /close|đóng/i });
    await user.click(closeBtn);
    expect(onClose).toHaveBeenCalledTimes(1);
  });

  it("renders empty state when transactions list is empty and no selection", () => {
    renderSurface({ transactions: [] });

    expect(screen.getByText(/chưa có giao dịch|no transactions/i)).toBeInTheDocument();
  });
});
