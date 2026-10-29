import React from "react";
import { fireEvent, render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { describe, expect, it, vi } from "vitest";
import { I18nProvider, useI18n } from "../components/i18n-provider";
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
    expect(screen.getAllByText(/-[₫]?50[,.]000(\s*₫)?|-50\.000\s*VND/i).length).toBeGreaterThanOrEqual(2);

    // USD income and expense are formatted with USD (present in summary and transaction row)
    expect(
      screen.getAllByText(/\+\s*(\$|US\$|USD)?\s*500(,00|\.00)?\s*(US\$|\$|USD)?/i).length,
    ).toBeGreaterThanOrEqual(2);
    expect(
      screen.getAllByText(/-\s*(\$|US\$|USD)?\s*20(,00|\.00)?\s*(US\$|\$|USD)?/i).length,
    ).toBeGreaterThanOrEqual(2);

    // Mathematical safety: raw mixed addition (50000 + 20 = 50020 or 50000 - 500 = 49500) must NEVER occur
    expect(screen.queryByText(/50\.020|50,020|49\.500|49,500/)).not.toBeInTheDocument();
  });

  it("shows net only when the collection uses one currency", () => {
    renderSurface({
      transactions: [mockTransactions[0], mockTransactions[1]],
    });

    expect(screen.getByText(/Net/i)).toBeInTheDocument();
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
    const secondRow = screen.getByRole("button", {
      name: /Mở giao dịch Tiền lương tháng 8|Tiền lương tháng 8/i,
    });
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

  it("derives the default locale from useI18n().lang and allows explicit locale override", () => {
    function SurfaceWithLang({ lang, locale }: { lang: "ja" | "en" | "vi"; locale?: string }) {
      const { setLang } = useI18n();
      React.useLayoutEffect(() => {
        setLang(lang);
      }, [lang, setLang]);

      return (
        <TransactionScopedReviewSurface
          isOpen={true}
          onClose={vi.fn()}
          locale={locale}
          transactions={[
            {
              transactionId: "txn-curr-1",
              type: "expense",
              amount: 1234567,
              currency: "USD",
              txnDate: "2026-08-15",
              accountId: "acc-bank",
              note: "Expense Test",
            },
          ]}
        />
      );
    }

    const { rerender } = render(
      <I18nProvider>
        <SurfaceWithLang lang="en" />
      </I18nProvider>,
    );

    // English (en -> en-US): should format USD with commas and decimals "-$1,234,567.00" or "-$1,234,567"
    expect(screen.getAllByText(/-\$1,234,567(\.00)?/i).length).toBeGreaterThan(0);

    // Override with explicit locale="vi-VN"
    rerender(
      <I18nProvider>
        <SurfaceWithLang lang="en" locale="vi-VN" />
      </I18nProvider>,
    );

    // vi-VN format uses dots: "-1.234.567,00 US$" or "-1.234.567 US$" or "-1.234.567\s*\$"
    expect(screen.getAllByText(/-1\.234\.567/i).length).toBeGreaterThan(0);
  });

  it("clears internal selection and returns to collection when controlled selectedTransactionId changes from an ID to null", () => {
    const onEdit = vi.fn();
    const { rerender } = render(
      <I18nProvider>
        <TransactionScopedReviewSurface
          isOpen={true}
          onClose={vi.fn()}
          onEdit={onEdit}
          transactions={mockTransactions}
          selectedTransactionId="txn-1"
        />
      </I18nProvider>,
    );

    // Initially in detail view for txn-1
    expect(screen.getByRole("button", { name: /sửa|edit/i })).toBeInTheDocument();
    expect(screen.queryByText("Tiền lương tháng 8")).not.toBeInTheDocument();

    // Rerender with selectedTransactionId={null}
    rerender(
      <I18nProvider>
        <TransactionScopedReviewSurface
          isOpen={true}
          onClose={vi.fn()}
          onEdit={onEdit}
          transactions={mockTransactions}
          selectedTransactionId={null}
        />
      </I18nProvider>,
    );

    // Should clear selection and return to collection
    expect(screen.getByText("Tiền lương tháng 8")).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /sửa|edit/i })).not.toBeInTheDocument();
  });

  it("localizes collection row aria-label with title and signed formatted amount", () => {
    function SurfaceWithLang({ lang }: { lang: "en" | "vi" | "ja" }) {
      const { setLang } = useI18n();
      React.useLayoutEffect(() => {
        setLang(lang);
      }, [lang, setLang]);

      return (
        <TransactionScopedReviewSurface
          isOpen={true}
          onClose={vi.fn()}
          transactions={[mockTransactions[0]]} // Cà phê sáng, 50000 VND expense
        />
      );
    }

    const { rerender } = render(
      <I18nProvider>
        <SurfaceWithLang lang="en" />
      </I18nProvider>,
    );

    // English: ariaLabel should use localized template including title and formatted signed amount
    expect(
      screen.getByRole("button", {
        name: /Open transaction Cà phê sáng, -[₫]?50[,.]000(\s*₫)?/i,
      }),
    ).toBeInTheDocument();

    // Vietnamese: ariaLabel should use localized template including title and formatted signed amount
    rerender(
      <I18nProvider>
        <SurfaceWithLang lang="vi" />
      </I18nProvider>,
    );

    expect(
      screen.getByRole("button", {
        name: /Mở giao dịch Cà phê sáng, -50\.000\s*₫/i,
      }),
    ).toBeInTheDocument();
  });

  it("renders loading state when isLoading is true without showing stale transactions", () => {
    renderSurface({
      isLoading: true,
      transactions: mockTransactions,
    });

    // Loading indicator is present
    expect(screen.getByRole("status")).toBeInTheDocument();
    // Stale transactions should not be rendered in the body while loading
    expect(screen.queryByText("Cà phê sáng")).not.toBeInTheDocument();
  });

  it("renders recoverable error state with retry button when isError is true and triggers onRetry", async () => {
    const user = userEvent.setup();
    const onRetry = vi.fn();

    renderSurface({
      isError: true,
      errorMessage: "Lỗi kết nối mạng",
      onRetry,
      transactions: [],
    });

    expect(screen.getByText("Lỗi kết nối mạng")).toBeInTheDocument();
    const retryBtn = screen.getByRole("button", { name: /thử lại|retry/i });
    expect(retryBtn).toBeInTheDocument();

    await user.click(retryBtn);
    expect(onRetry).toHaveBeenCalledTimes(1);
  });

  it("displays partial result indication when totalCount exceeds transactions length", () => {
    renderSurface({
      transactions: mockTransactions, // 3 transactions
      totalCount: 15,
      isPartialResult: true,
    });

    // Should indicate partial count, e.g. "Hiển thị 3 / 15 giao dịch" or 3 of 15
    expect(screen.getByText(/3\s*\/\s*15|3\s*trong\s*số\s*15|3 of 15/i)).toBeInTheDocument();
  });

  it("renders view all link when viewAllHref is provided in collection view", () => {
    renderSurface({
      transactions: mockTransactions,
      viewAllHref: "/transactions?from=2026-08-15&to=2026-08-15",
    });

    const viewAllLink = screen.getByRole("link", { name: /xem tất cả|view all|mở toàn bộ/i });
    expect(viewAllLink).toBeInTheDocument();
    expect(viewAllLink).toHaveAttribute("href", "/transactions?from=2026-08-15&to=2026-08-15");
  });

  it("renders view all button when onViewAll callback is provided and invokes it on click", async () => {
    const user = userEvent.setup();
    const onViewAll = vi.fn();
    renderSurface({
      transactions: mockTransactions,
      onViewAll,
    });

    const viewAllBtn = screen.getByRole("button", { name: /xem tất cả|view all|mở toàn bộ/i });
    expect(viewAllBtn).toBeInTheDocument();

    await user.click(viewAllBtn);
    expect(onViewAll).toHaveBeenCalledTimes(1);
  });
});
