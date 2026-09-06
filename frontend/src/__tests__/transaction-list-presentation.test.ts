import { describe, expect, it } from "vitest";
import {
  getPostingStatusLabel,
  hasActiveTransactionFilters,
  summarizeVisibleTransactions,
} from "../features/transactions/transaction-list-presentation";
import type { Transaction } from "../features/transactions/model";

describe("transaction list presentation helpers", () => {
  describe("getPostingStatusLabel", () => {
    const labels = { posted: "Đã ghi sổ", pending: "Đang xử lý" };

    it("normalizes POSTED and posted status", () => {
      expect(getPostingStatusLabel("POSTED", labels)).toBe("Đã ghi sổ");
      expect(getPostingStatusLabel("posted", labels)).toBe("Đã ghi sổ");
      expect(getPostingStatusLabel("Posted", labels)).toBe("Đã ghi sổ");
    });

    it("normalizes PENDING and pending status", () => {
      expect(getPostingStatusLabel("PENDING", labels)).toBe("Đang xử lý");
      expect(getPostingStatusLabel("pending", labels)).toBe("Đang xử lý");
    });

    it("returns undefined for empty, whitespace, or undefined status", () => {
      expect(getPostingStatusLabel(undefined, labels)).toBeUndefined();
      expect(getPostingStatusLabel("", labels)).toBeUndefined();
      expect(getPostingStatusLabel("   ", labels)).toBeUndefined();
    });

    it("preserves unknown status without losing information", () => {
      expect(getPostingStatusLabel("RECONCILED", labels)).toBe("RECONCILED");
      expect(getPostingStatusLabel("FAILED", labels)).toBe("FAILED");
    });
  });

  describe("summarizeVisibleTransactions", () => {
    it("excludes preserved transfers from ordinary income and expense totals", () => {
      const base = { accountId: "remaining", currency: "JPY", txnDate: "2026-09-05" };
      expect(summarizeVisibleTransactions([
        {...base, transactionId: "converted", type: "income", amount: 1000, originKind: "account_deletion_transfer"},
        {...base, transactionId: "ordinary", type: "income", amount: 200},
      ])).toEqual([{currency: "JPY", income: 200, expense: 0}]);
    });

    it("returns empty array for empty items", () => {
      expect(summarizeVisibleTransactions([])).toEqual([]);
    });

    it("summarizes single-currency transactions and excludes transfers from income/expense", () => {
      const items: Transaction[] = [
        {
          transactionId: "t1",
          type: "income",
          accountId: "account",
          amount: 5000000,
          currency: "VND",
          txnDate: "2026-08-01",
        },
        {
          transactionId: "t2",
          type: "expense",
          accountId: "account",
          amount: 150000,
          currency: "VND",
          txnDate: "2026-08-02",
        },
        {
          transactionId: "t3",
          type: "expense",
          accountId: "account",
          amount: 50000,
          currency: "VND",
          txnDate: "2026-08-03",
        },
        {
          transactionId: "t4",
          type: "transfer",
          accountId: "account",
          amount: 1000000,
          currency: "VND",
          txnDate: "2026-08-04",
        },
      ];

      const result = summarizeVisibleTransactions(items);
      expect(result).toEqual([
        {
          currency: "VND",
          income: 5000000,
          expense: 200000,
        },
      ]);
    });

    it("groups summaries by currency in order of appearance without cross-currency addition", () => {
      const items: Transaction[] = [
        {
          transactionId: "t1",
          type: "expense",
          accountId: "account",
          amount: 2400,
          currency: "JPY",
          txnDate: "2026-08-01",
        },
        {
          transactionId: "t2",
          type: "income",
          accountId: "account",
          amount: 1000000,
          currency: "VND",
          txnDate: "2026-08-02",
        },
        {
          transactionId: "t3",
          type: "expense",
          accountId: "account",
          amount: 300000,
          currency: "VND",
          txnDate: "2026-08-03",
        },
        {
          transactionId: "t4",
          type: "income",
          accountId: "account",
          amount: 50000,
          currency: "JPY",
          txnDate: "2026-08-04",
        },
      ];

      const result = summarizeVisibleTransactions(items);
      expect(result).toEqual([
        {
          currency: "JPY",
          income: 50000,
          expense: 2400,
        },
        {
          currency: "VND",
          income: 1000000,
          expense: 300000,
        },
      ]);
    });

    it("falls back to VND when transaction currency is missing or blank", () => {
      const items: Transaction[] = [
        {
          transactionId: "t1",
          type: "expense",
          accountId: "account",
          amount: 75000,
          txnDate: "2026-08-01",
        },
      ];

      const result = summarizeVisibleTransactions(items);
      expect(result).toEqual([
        {
          currency: "VND",
          income: 0,
          expense: 75000,
        },
      ]);
    });
  });

  describe("hasActiveTransactionFilters", () => {
    it("returns false for default empty filter state", () => {
      expect(
        hasActiveTransactionFilters({
          choice: "all",
          from: "",
          to: "",
          type: "",
          accountId: "",
          categoryId: "",
          query: "",
        }),
      ).toBe(false);
    });

    it("returns true when query is provided", () => {
      expect(
        hasActiveTransactionFilters({
          choice: "all",
          from: "",
          to: "",
          type: "",
          accountId: "",
          categoryId: "",
          query: "coffee",
        }),
      ).toBe(true);
    });

    it("returns false when query contains only whitespace", () => {
      expect(
        hasActiveTransactionFilters({
          choice: "all",
          from: "",
          to: "",
          type: "",
          accountId: "",
          categoryId: "",
          query: "   ",
        }),
      ).toBe(false);
    });

    it("returns true when date range choice is not 'all'", () => {
      expect(
        hasActiveTransactionFilters({
          choice: "1m",
          from: "",
          to: "",
          type: "",
          accountId: "",
          categoryId: "",
          query: "",
        }),
      ).toBe(true);
    });

    it("returns true when custom from or to is set", () => {
      expect(
        hasActiveTransactionFilters({
          choice: "all",
          from: "2026-08-01",
          to: "",
          type: "",
          accountId: "",
          categoryId: "",
          query: "",
        }),
      ).toBe(true);
    });

    it("returns true when type is set", () => {
      expect(
        hasActiveTransactionFilters({
          choice: "all",
          from: "",
          to: "",
          type: "expense",
          accountId: "",
          categoryId: "",
          query: "",
        }),
      ).toBe(true);
    });

    it("returns true when accountId is set", () => {
      expect(
        hasActiveTransactionFilters({
          choice: "all",
          from: "",
          to: "",
          type: "",
          accountId: "acc-123",
          categoryId: "",
          query: "",
        }),
      ).toBe(true);
    });

    it("returns true when categoryId is set and type is not transfer", () => {
      expect(
        hasActiveTransactionFilters({
          choice: "all",
          from: "",
          to: "",
          type: "",
          accountId: "",
          categoryId: "cat-123",
          query: "",
        }),
      ).toBe(true);
    });

    it("ignores categoryId when type is transfer", () => {
      expect(
        hasActiveTransactionFilters({
          choice: "all",
          from: "",
          to: "",
          type: "transfer",
          accountId: "",
          categoryId: "cat-123",
          query: "",
        }),
      ).toBe(true);

      expect(
        hasActiveTransactionFilters({
          choice: "all",
          from: "",
          to: "",
          type: "transfer",
          accountId: "",
          categoryId: "",
          query: "",
        }),
      ).toBe(true);
    });
  });
});
