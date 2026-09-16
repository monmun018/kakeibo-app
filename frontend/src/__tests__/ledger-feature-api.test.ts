import fs from "node:fs";
import path from "node:path";
import { beforeEach, describe, expect, it, vi } from "vitest";

const mockBffRequest = vi.fn();

vi.mock("../lib/bff-request", () => ({
  bffRequest: (...args: unknown[]) => mockBffRequest(...args),
}));

import {
  createAccount,
  deleteAccount,
  listAccountOptions,
  listAccounts,
  updateAccount,
} from "../features/accounts";
import {
  createCategory,
  deleteCategory,
  listCategoryOptions,
  listCategories,
  updateCategory,
} from "../features/categories";
import {
  createTransaction,
  deleteTransaction,
  listTransactions,
  updateTransaction,
} from "../features/transactions";

describe("ledger feature API boundaries & mapping", () => {
  beforeEach(() => {
    mockBffRequest.mockReset();
  });

  describe("accounts API", () => {
    it("listAccounts maps canonical array DTO and explicitly strips userId", async () => {
      mockBffRequest.mockResolvedValueOnce([
        {
          id: "acc-1",
          name: "Checking",
          type: "bank",
          currency: "VND",
          startingBalance: 1000,
          currentBalance: 5000,
          icon: "bank",
          color: "#000",
          userId: "user-secret-123",
        },
      ]);

      const result = await listAccounts();

      expect(mockBffRequest).toHaveBeenCalledWith("/accounts");
      expect(result).toEqual([
        {
          id: "acc-1",
          name: "Checking",
          type: "bank",
          currency: "VND",
          startingBalance: 1000,
          currentBalance: 5000,
          icon: "bank",
          color: "#000",
        },
      ]);
      expect((result[0] as { userId?: string }).userId).toBeUndefined();
    });

    it("listAccountOptions narrows models to id, name, currency, icon, color", async () => {
      mockBffRequest.mockResolvedValueOnce([
        {
          id: "acc-1",
          name: "Checking",
          type: "bank",
          currency: "VND",
          startingBalance: 1000,
          currentBalance: 5000,
          icon: "bank",
          color: "#000",
          createdAt: "2026-01-01",
          userId: "user-secret-123",
        },
      ]);

      const options = await listAccountOptions();

      expect(options).toEqual([
        {
          id: "acc-1",
          name: "Checking",
          currency: "VND",
          icon: "bank",
          color: "#000",
        },
      ]);
    });

    it("createAccount sends json body and maps result", async () => {
      const input = {
        name: "Cash Wallet",
        type: "cash" as const,
        currency: "USD",
        startingBalance: 100,
        icon: "wallet",
        color: "#123456",
      };

      mockBffRequest.mockResolvedValueOnce({
        id: "acc-2",
        ...input,
        currentBalance: 100,
        userId: "user-secret-123",
      });

      const result = await createAccount(input);

      expect(mockBffRequest).toHaveBeenCalledWith("/accounts", {
        method: "POST",
        json: input,
      });
      expect(result).toEqual({
        id: "acc-2",
        ...input,
        currentBalance: 100,
      });
      expect((result as { userId?: string }).userId).toBeUndefined();
    });

    it("createAccount sanitizes invalid CSS variable color to default hex color", async () => {
      const input = {
        name: "Bank Account",
        type: "bank" as const,
        currency: "JPY",
        startingBalance: 0,
        icon: "landmark",
        color: "var(--color-primary-800)",
      };

      mockBffRequest.mockResolvedValueOnce({
        id: "acc-bank",
        ...input,
        color: "#3b82f6",
        currentBalance: 0,
      });

      await createAccount(input);

      expect(mockBffRequest).toHaveBeenCalledWith("/accounts", {
        method: "POST",
        json: {
          ...input,
          color: "#3b82f6",
        },
      });
    });

    it("updateAccount encodes id safely with space and sends PATCH with json payload", async () => {
      const input = {
        name: "Updated Wallet",
        type: "cash" as const,
        currency: "USD",
        startingBalance: 150,
        icon: "wallet",
        color: "#654321",
      };

      mockBffRequest.mockResolvedValueOnce({
        id: "acc 1",
        ...input,
        currentBalance: 150,
        userId: "user-secret-123",
      });

      const result = await updateAccount("acc 1", input);

      expect(mockBffRequest).toHaveBeenCalledWith("/accounts/acc%201", {
        method: "PATCH",
        json: input,
      });
      expect(result.name).toBe("Updated Wallet");
      expect((result as { userId?: string }).userId).toBeUndefined();
    });

    it("deleteAccount encodes id safely with space and calls POST /accounts/{id}/delete", async () => {
      mockBffRequest.mockResolvedValueOnce(undefined);

      await deleteAccount("acc 1");

      expect(mockBffRequest).toHaveBeenCalledWith("/accounts/acc%201/delete", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
      });
    });
  });

  describe("categories API", () => {
    it("listCategories maps canonical array DTO and explicitly strips userId", async () => {
      mockBffRequest.mockResolvedValueOnce([
        {
          id: "cat-1",
          name: "Food",
          type: "expense",
          parentId: null,
          sortOrder: 0,
          icon: "utensils",
          color: "#ff0000",
          userId: "user-secret-123",
        },
      ]);

      const result = await listCategories();

      expect(mockBffRequest).toHaveBeenCalledWith("/categories");
      expect(result).toEqual([
        {
          id: "cat-1",
          name: "Food",
          type: "expense",
          parentId: undefined,
          sortOrder: 0,
          icon: "utensils",
          color: "#ff0000",
        },
      ]);
      expect((result[0] as { userId?: string }).userId).toBeUndefined();
    });

    it("listCategoryOptions narrows models to id, name, type, icon, color", async () => {
      mockBffRequest.mockResolvedValueOnce([
        {
          id: "cat-1",
          name: "Food",
          type: "expense",
          parentId: "cat-0",
          sortOrder: 1,
          icon: "utensils",
          color: "#ff0000",
          userId: "user-secret-123",
        },
      ]);

      const options = await listCategoryOptions();

      expect(options).toEqual([
        {
          id: "cat-1",
          name: "Food",
          type: "expense",
          icon: "utensils",
          color: "#ff0000",
        },
      ]);
    });

    it("createCategory sends json body and maps result", async () => {
      const input = {
        name: "Salary",
        type: "income" as const,
        parentId: null,
        icon: "dollar",
        color: "#00ff00",
      };

      mockBffRequest.mockResolvedValueOnce({
        id: "cat-2",
        ...input,
        sortOrder: 0,
        userId: "user-secret-123",
      });

      const result = await createCategory(input);

      expect(mockBffRequest).toHaveBeenCalledWith("/categories", {
        method: "POST",
        json: input,
      });
      expect(result).toEqual({
        id: "cat-2",
        name: "Salary",
        type: "income",
        parentId: undefined,
        sortOrder: 0,
        icon: "dollar",
        color: "#00ff00",
      });
      expect((result as { userId?: string }).userId).toBeUndefined();
    });

    it("updateCategory encodes id safely with space and sends PATCH with json payload", async () => {
      const input = {
        name: "Updated Category",
        sortOrder: 5,
      };

      mockBffRequest.mockResolvedValueOnce({
        id: "cat 1",
        name: "Updated Category",
        type: "expense",
        sortOrder: 5,
        icon: "dots",
        color: "#000",
        userId: "user-secret-123",
      });

      const result = await updateCategory("cat 1", input);

      expect(mockBffRequest).toHaveBeenCalledWith("/categories/cat%201", {
        method: "PATCH",
        json: input,
      });
      expect(result.name).toBe("Updated Category");
      expect((result as { userId?: string }).userId).toBeUndefined();
    });

    it("deleteCategory encodes id safely with space and calls POST /categories/{id}/delete", async () => {
      mockBffRequest.mockResolvedValueOnce(undefined);

      await deleteCategory("cat 1");

      expect(mockBffRequest).toHaveBeenCalledWith("/categories/cat%201/delete", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
      });
    });
  });

  describe("transactions API", () => {
    it("listTransactions builds query string in exact order page, size, from, to, accountId, categoryId, type", async () => {
      mockBffRequest.mockResolvedValueOnce({
        items: [
          {
            transactionId: "tx-1",
            type: "expense",
            amount: 50,
            currency: null,
            txnDate: "2026-08-10",
            accountId: "acc-1",
            toAccountId: null,
            categoryId: "cat-1",
            counterpartyName: null,
            note: null,
            postingStatus: null,
            userId: "user-secret-123",
          },
        ],
        page: 0,
        size: 10,
        total: 1,
      });

      const query = {
        page: 0,
        size: 10,
        from: "2026-08-01",
        to: "2026-08-14",
        accountId: "acc-1",
        categoryId: "cat-1",
        type: "expense" as const,
      };

      const result = await listTransactions(query);

      expect(mockBffRequest).toHaveBeenCalledWith(
        "/transactions?page=0&size=10&from=2026-08-01&to=2026-08-14&accountId=acc-1&categoryId=cat-1&type=expense",
      );
      expect(result).toEqual({
        items: [
          {
            transactionId: "tx-1",
            type: "expense",
            amount: 50,
            currency: undefined,
            txnDate: "2026-08-10",
            accountId: "acc-1",
            toAccountId: undefined,
            categoryId: "cat-1",
            counterpartyName: undefined,
            note: undefined,
            postingStatus: undefined,
          },
        ],
        page: 0,
        size: 10,
        total: 1,
      });
      expect((result.items[0] as { userId?: string }).userId).toBeUndefined();
    });

    it("listTransactions builds minimal query when optional filters are omitted", async () => {
      mockBffRequest.mockResolvedValueOnce({
        items: [],
        page: 2,
        size: 25,
        total: 0,
      });

      const result = await listTransactions({ page: 2, size: 25 });

      expect(mockBffRequest).toHaveBeenCalledWith("/transactions?page=2&size=25");
      expect(result).toEqual({
        items: [],
        page: 2,
        size: 25,
        total: 0,
      });
    });

    it("createTransaction sends json payload and maps result", async () => {
      const input = {
        commandKey: "record-123",
        type: "expense" as const,
        accountId: "acc-1",
        toAccountId: null,
        categoryId: "cat-1",
        amount: 150000,
        currency: "VND",
        txnDate: "2026-08-14",
        note: "Lunch",
      };

      mockBffRequest.mockResolvedValueOnce({
        transactionId: "tx-2",
        commandKey: "record-123",
        acceptedAt: "2026-08-14T10:00:00Z",
      });

      const result = await createTransaction(input);

      expect(mockBffRequest).toHaveBeenCalledWith("/transactions", {
        method: "POST",
        json: input,
      });
      expect(result).toEqual({
        transactionId: "tx-2",
        commandKey: "record-123",
        acceptedAt: "2026-08-14T10:00:00Z",
      });
    });

    it("updateTransaction encodes id safely with space and sends PATCH with json payload", async () => {
      const input = {
        commandKey: "update-123",
        type: "expense" as const,
        accountId: "acc-1",
        categoryId: "cat-1",
        amount: 200000,
        txnDate: "2026-08-14",
        note: "Dinner",
      };

      mockBffRequest.mockResolvedValueOnce({
        transactionId: "txn 1",
        commandKey: "update-123",
        acceptedAt: "2026-08-14T10:05:00Z",
      });

      const result = await updateTransaction("txn 1", input);

      expect(mockBffRequest).toHaveBeenCalledWith("/transactions/txn%201", {
        method: "PATCH",
        json: input,
      });
      expect(result).toEqual({
        transactionId: "txn 1",
        commandKey: "update-123",
        acceptedAt: "2026-08-14T10:05:00Z",
      });
    });

    it("deleteTransaction encodes id safely with space and sends POST /transactions/{id}/delete with json commandKey", async () => {
      mockBffRequest.mockResolvedValueOnce(undefined);

      await deleteTransaction("txn 1", "cmd-delete-123");

      expect(mockBffRequest).toHaveBeenCalledWith("/transactions/txn%201/delete", {
        method: "POST",
        json: { commandKey: "cmd-delete-123" },
      });
    });
  });

  describe("source code boundary & contract rules", () => {
    const featuresDir = path.resolve(__dirname, "../features");

    it("requires all three api.ts modules to import bff-request", () => {
      const accountsApi = fs.readFileSync(path.join(featuresDir, "accounts/api.ts"), "utf8");
      const categoriesApi = fs.readFileSync(path.join(featuresDir, "categories/api.ts"), "utf8");
      const transactionsApi = fs.readFileSync(path.join(featuresDir, "transactions/api.ts"), "utf8");

      expect(accountsApi).toMatch(/bff-request/);
      expect(categoriesApi).toMatch(/bff-request/);
      expect(transactionsApi).toMatch(/bff-request/);
    });

    it("forbids localizedBffFetch in feature api modules", () => {
      const accountsApi = fs.readFileSync(path.join(featuresDir, "accounts/api.ts"), "utf8");
      const categoriesApi = fs.readFileSync(path.join(featuresDir, "categories/api.ts"), "utf8");
      const transactionsApi = fs.readFileSync(path.join(featuresDir, "transactions/api.ts"), "utf8");

      expect(accountsApi).not.toMatch(/localizedBffFetch/);
      expect(categoriesApi).not.toMatch(/localizedBffFetch/);
      expect(transactionsApi).not.toMatch(/localizedBffFetch/);
    });

    it("forbids legacy array/data/optional-item fallbacks in accounts and categories API modules", () => {
      const accountsApi = fs.readFileSync(path.join(featuresDir, "accounts/api.ts"), "utf8");
      const categoriesApi = fs.readFileSync(path.join(featuresDir, "categories/api.ts"), "utf8");

      for (const source of [accountsApi, categoriesApi]) {
        expect(source).not.toMatch(/Array\.isArray/);
        expect(source).not.toMatch(/\.data\b/);
        expect(source).not.toMatch(/\.items\s*\|\|/);
      }
    });

    it("forbids legacy array/data/occurredAt/optional-page fallbacks in transactions API module", () => {
      const transactionsApi = fs.readFileSync(path.join(featuresDir, "transactions/api.ts"), "utf8");

      expect(transactionsApi).not.toMatch(/Array\.isArray/);
      expect(transactionsApi).not.toMatch(/\.data\b/);
      expect(transactionsApi).not.toMatch(/occurredAt/);
      expect(transactionsApi).not.toMatch(/\.items\s*\|\|/);
    });
  });
});
