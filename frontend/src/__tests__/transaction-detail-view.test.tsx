import React from "react";
import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { describe, expect, it, vi } from "vitest";
import { I18nProvider } from "../components/i18n-provider";
import * as dateUtils from "../lib/date-utils";
import { TransactionDetailView } from "../features/transactions/components/TransactionDetailView";
import type { Transaction } from "../features/transactions/model";

function renderWithI18n(ui: React.ReactElement) {
  return render(<I18nProvider>{ui}</I18nProvider>);
}

const expenseTxn: Transaction = {
  transactionId: "txn-expense-1",
  type: "expense",
  amount: 45000,
  currency: "VND",
  txnDate: "2026-08-15",
  accountId: "acc-cash",
  categoryId: "cat-coffee",
  note: "Cà phê Highland",
  counterpartyName: "Highland Coffee",
  postingStatus: "POSTED",
};

const incomeTxn: Transaction = {
  transactionId: "txn-income-1",
  type: "income",
  amount: 15000000,
  currency: "VND",
  txnDate: "2026-08-01",
  accountId: "acc-bank",
  categoryId: "cat-salary",
  note: "Lương tháng 8",
};

const transferTxn: Transaction = {
  transactionId: "txn-transfer-1",
  type: "transfer",
  amount: 2000000,
  currency: "VND",
  txnDate: "2026-08-10",
  accountId: "acc-bank",
  toAccountId: "acc-cash",
  note: "Rút tiền mặt ATM",
};

const accountMap: Record<string, string> = {
  "acc-cash": "Ví tiền mặt",
  "acc-bank": "Techcombank",
};

const categoryMap: Record<string, string> = {
  "cat-coffee": "Ăn uống / Cà phê",
  "cat-salary": "Tiền lương",
};

const getAccountName = (id?: string) => (id ? accountMap[id] || id : "—");
const getCategoryName = (id?: string) => (id ? categoryMap[id] || id : "—");

describe("TransactionDetailView", () => {
  it("renders read-only fields for an expense transaction with counterparty and status", () => {
    const onEdit = vi.fn();
    const onDelete = vi.fn();

    renderWithI18n(
      <TransactionDetailView
        transaction={expenseTxn}
        accountName={getAccountName}
        categoryName={getCategoryName}
        onEdit={onEdit}
        onDelete={onDelete}
      />,
    );

    // Primary note / title
    expect(screen.getAllByText("Cà phê Highland").length).toBeGreaterThan(0);

    // Formatted signed amount
    expect(screen.getByText(/-[₫]?45[,.]000(\s*₫)?|-45\.000\s*VND/i)).toBeInTheDocument();

    // Account & Category
    expect(screen.getByText("Ví tiền mặt")).toBeInTheDocument();
    expect(screen.getByText("Ăn uống / Cà phê")).toBeInTheDocument();

    // Counterparty & Status
    expect(screen.getByText("Highland Coffee")).toBeInTheDocument();
    expect(screen.getByText(/POSTED|Đã ghi sổ|Posted/i)).toBeInTheDocument();

    // Explicit Action buttons
    expect(screen.getByRole("button", { name: /sửa|edit/i })).toBeInTheDocument();
    expect(screen.getByRole("button", { name: /xóa|delete/i })).toBeInTheDocument();
  });

  it("routes principal corrections through finance and preserves negative adjustment signs", () => {
    renderWithI18n(
      <TransactionDetailView
        transaction={{ ...expenseTxn, type: "adjustment", amount: -1000 }}
        onEdit={vi.fn()}
        onDelete={vi.fn()}
      />,
    );
    expect(screen.getByText(/-.*1[.,]000/)).toBeInTheDocument();
    expect(screen.getByRole("link", { name: /tiền và nghĩa vụ|money|finance/i })).toHaveAttribute(
      "href",
      "/finance",
    );
    expect(screen.queryByRole("button", { name: /sửa|edit/i })).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /xóa|delete/i })).not.toBeInTheDocument();
  });

  it("renders transfer transactions with source and destination accounts and without category", () => {
    renderWithI18n(
      <TransactionDetailView
        transaction={transferTxn}
        accountName={getAccountName}
        categoryName={getCategoryName}
        onEdit={vi.fn()}
        onDelete={vi.fn()}
      />,
    );

    expect(screen.getAllByText("Rút tiền mặt ATM").length).toBeGreaterThan(0);
    expect(screen.getByText("Techcombank")).toBeInTheDocument();
    expect(screen.getByText("Ví tiền mặt")).toBeInTheDocument();

    // Category should not be rendered for transfers
    expect(screen.queryByText("Danh mục")).not.toBeInTheDocument();
    expect(screen.queryByText("Category")).not.toBeInTheDocument();
  });

  it("invokes onEdit and onDelete callbacks when buttons are clicked", async () => {
    const user = userEvent.setup();
    const onEdit = vi.fn();
    const onDelete = vi.fn();

    renderWithI18n(
      <TransactionDetailView
        transaction={incomeTxn}
        accountName={getAccountName}
        categoryName={getCategoryName}
        onEdit={onEdit}
        onDelete={onDelete}
      />,
    );

    const editBtn = screen.getByRole("button", { name: /sửa|edit/i });
    await user.click(editBtn);
    expect(onEdit).toHaveBeenCalledTimes(1);
    expect(onEdit).toHaveBeenCalledWith(incomeTxn);

    const deleteBtn = screen.getByRole("button", { name: /xóa|delete/i });
    await user.click(deleteBtn);
    expect(onDelete).toHaveBeenCalledTimes(1);
    expect(onDelete).toHaveBeenCalledWith(incomeTxn);
  });

  it("renders back button and triggers onBack when provided", async () => {
    const user = userEvent.setup();
    const onBack = vi.fn();

    renderWithI18n(
      <TransactionDetailView
        transaction={expenseTxn}
        accountName={getAccountName}
        categoryName={getCategoryName}
        onBack={onBack}
        onEdit={vi.fn()}
        onDelete={vi.fn()}
      />,
    );

    const backBtn = screen.getByRole("button", { name: /quay lại danh sách|back to transactions/i });
    expect(backBtn).toBeInTheDocument();
    await user.click(backBtn);
    expect(onBack).toHaveBeenCalledTimes(1);
  });

  it("supports custom backLabel override", async () => {
    const user = userEvent.setup();
    const onBack = vi.fn();

    renderWithI18n(
      <TransactionDetailView
        transaction={expenseTxn}
        accountName={getAccountName}
        categoryName={getCategoryName}
        onBack={onBack}
        backLabel="Quay lại ngày 15/08"
        onEdit={vi.fn()}
        onDelete={vi.fn()}
      />,
    );

    const backBtn = screen.getByRole("button", { name: "Quay lại ngày 15/08" });
    expect(backBtn).toBeInTheDocument();
    await user.click(backBtn);
    expect(onBack).toHaveBeenCalledTimes(1);
  });

  it("parses date-only YYYY-MM-DD using parseDateKey to prevent day shifting in west-of-UTC timezones", () => {
    const parseDateKeySpy = vi.spyOn(dateUtils, "parseDateKey");

    renderWithI18n(
      <TransactionDetailView
        transaction={{
          ...expenseTxn,
          txnDate: "2026-08-15",
        }}
        accountName={getAccountName}
        categoryName={getCategoryName}
        locale="en-US"
      />,
    );

    expect(parseDateKeySpy).toHaveBeenCalledWith("2026-08-15");
    expect(screen.getByText(/August 15, 2026/i)).toBeInTheDocument();

    parseDateKeySpy.mockRestore();
  });

  it("falls back gracefully when txnDate is not a standard date key", () => {
    renderWithI18n(
      <TransactionDetailView
        transaction={{
          ...expenseTxn,
          txnDate: "not-a-date",
        }}
        accountName={getAccountName}
        categoryName={getCategoryName}
      />,
    );

    expect(screen.getByText("not-a-date")).toBeInTheDocument();
  });
});
