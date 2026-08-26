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

  it("handles mixed currencies safely by grouping totals per currency without adding raw amounts across currencies", () => {
    const mixedTransactions: Transaction[] = [
      {
        transactionId: "txn-vnd-expense",
        type: "expense",
        amount: 50000,
        currency: "VND",
        txnDate: "2026-08-15",
        accountId: "acc-cash",
        categoryId: "cat-coffee",
        note: "VND Expense",
      },
      {
        transactionId: "txn-usd-expense",
        type: "expense",
        amount: 20,
        currency: "USD",
        txnDate: "2026-08-15",
        accountId: "acc-bank",
        categoryId: "cat-coffee",
        note: "USD Expense",
      },
      {
        transactionId: "txn-usd-income",
        type: "income",
        amount: 500,
        currency: "USD",
        txnDate: "2026-08-14",
        accountId: "acc-bank",
        categoryId: "cat-salary",
        note: "USD Income",
      },
    ];

    renderSurface({ transactions: mixedTransactions });

    // Count is displayed
    expect(screen.getByText("3 giao dịch")).toBeInTheDocument();

    // VND expense is formatted with VND (present in summary and transaction row)
    expect(screen.getAllByText(/-50\.000\s*₫|-50,000\s*₫|-50\.000\s*VND/i).length).toBeGreaterThanOrEqual(2);

    // USD income and expense are formatted with USD (present in summary and transaction row)
    expect(screen.getAllByText(/\+500(,00|\.00)?\s*(US\$|\$|USD)/i).length).toBeGreaterThanOrEqual(2);
    expect(screen.getAllByText(/-20(,00|\.00)?\s*(US\$|\$|USD)/i).length).toBeGreaterThanOrEqual(2);

    // Mathematical safety: raw mixed addition (50000 + 20 = 50020 or 50000 - 500 = 49500) must NEVER occur
    expect(screen.queryByText(/50\.020|50,020|49\.500|49,500/)).not.toBeInTheDocument();
  });

  it("reliably navigates back from detail to collection when selectedTransaction is supplied in uncontrolled mode without parent callback", async () => {
    const user = userEvent.setup();

    // Render with initial selectedTransaction but NO onSelectTransaction callback
    renderSurface({
      selectedTransaction: mockTransactions[0],
      onSelectTransaction: undefined,
    });

    // Detail view is initially rendered for txn-1
    expect(screen.getByRole("button", { name: /sửa|edit/i })).toBeInTheDocument();
    expect(screen.queryByText("Tiền lương tháng 8")).not.toBeInTheDocument();

    // Click back button (localized as "Quay lại danh sách" / "Back to transactions")
    const backBtn = screen.getByRole("button", { name: /quay lại|back/i });
    await user.click(backBtn);

    // Should successfully return to collection feed showing other transactions
    expect(screen.getByText("Tiền lương tháng 8")).toBeInTheDocument();
    expect(screen.getByText("Rút tiền ATM")).toBeInTheDocument();

    // Clicking another transaction in the collection view navigates to its detail view
    const secondRow = screen.getByRole("button", { name: /Mở giao dịch Tiền lương tháng 8|Tiền lương tháng 8/i });
    await user.click(secondRow);

    expect(screen.getByRole("button", { name: /sửa|edit/i })).toBeInTheDocument();
    expect(screen.queryByText("Rút tiền ATM")).not.toBeInTheDocument();

    // Clicking back returns to collection again
    const secondBackBtn = screen.getByRole("button", { name: /quay lại|back/i });
    await user.click(secondBackBtn);
    expect(screen.getByText("Rút tiền ATM")).toBeInTheDocument();
  });

  it("uses counterpartyName before category in collection item title fallback when note is absent", () => {
    const fallbackTransactions: Transaction[] = [
      {
        transactionId: "txn-with-note",
        type: "expense",
        amount: 30000,
        currency: "VND",
        txnDate: "2026-08-15",
        accountId: "acc-cash",
        categoryId: "cat-coffee",
        note: "Note overrides counterparty",
        counterpartyName: "Highland Coffee",
      },
      {
        transactionId: "txn-with-counterparty-only",
        type: "expense",
        amount: 45000,
        currency: "VND",
        txnDate: "2026-08-15",
        accountId: "acc-cash",
        categoryId: "cat-coffee",
        note: "",
        counterpartyName: "Starbucks Reserve",
      },
      {
        transactionId: "txn-category-fallback",
        type: "expense",
        amount: 60000,
        currency: "VND",
        txnDate: "2026-08-15",
        accountId: "acc-cash",
        categoryId: "cat-coffee",
        note: "",
        counterpartyName: "",
      },
    ];

    renderSurface({ transactions: fallbackTransactions });

    // Item 1 uses note
    expect(screen.getByText("Note overrides counterparty")).toBeInTheDocument();

    // Item 2 uses counterpartyName (before category)
    expect(screen.getByText("Starbucks Reserve")).toBeInTheDocument();

    // Item 3 falls back to categoryName
    expect(screen.getByText("Ăn uống")).toBeInTheDocument();
  });
});
