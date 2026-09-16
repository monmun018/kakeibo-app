const mockBffRequest = vi.fn();

vi.mock("../lib/bff-request", () => ({
  bffRequest: (...args: unknown[]) => mockBffRequest(...args),
}));

import { beforeEach, describe, expect, it, vi } from "vitest";
import { translations } from "../i18n/translations";
import { bulkAction, candidateAction, mailImportErrorMessage, setDefaultAccount } from "../features/mail-import/api";

describe("Mail import API endpoints and error presentation", () => {
  beforeEach(() => {
    mockBffRequest.mockReset();
  });

  describe("setDefaultAccount", () => {
    it("sends PATCH to /mail-import/connection/default-account with accountId", async () => {
      mockBffRequest.mockResolvedValueOnce({
        connectionId: "conn-1",
        forwardingAddress: "kakeibo+123@example.com",
        status: "ACTIVE",
        defaultAccountId: "acc-1",
      });

      const res = await setDefaultAccount("acc-1");

      expect(mockBffRequest).toHaveBeenCalledWith("/mail-import/connection/default-account", {
        method: "PATCH",
        json: { accountId: "acc-1" },
      });
      expect(res.defaultAccountId).toBe("acc-1");
    });

    it("sends PATCH with accountId null when clearing default account", async () => {
      mockBffRequest.mockResolvedValueOnce({
        connectionId: "conn-1",
        forwardingAddress: "kakeibo+123@example.com",
        status: "ACTIVE",
        defaultAccountId: null,
      });

      const res = await setDefaultAccount(null);

      expect(mockBffRequest).toHaveBeenCalledWith("/mail-import/connection/default-account", {
        method: "PATCH",
        json: { accountId: null },
      });
      expect(res.defaultAccountId).toBeNull();
    });
  });

  describe("candidateAction", () => {
    it("accepts CandidateReview payload when confirming a candidate", async () => {
      mockBffRequest.mockResolvedValueOnce({
        candidateId: "cand-1",
        status: "CONFIRMED",
        version: 4,
      });

      const reviewPayload = {
        expectedVersion: 3,
        amount: 1500,
        transactionDate: "2026-08-20",
        merchant: "Amazon JP",
        accountId: "acc-1",
        categoryId: "cat-1",
        note: "Office supplies",
      };

      const res = await candidateAction("cand-1", "confirm", reviewPayload);

      expect(mockBffRequest).toHaveBeenCalledWith("/mail-import/candidates/cand-1/confirm", {
        method: "POST",
        json: reviewPayload,
      });
      expect(res.status).toBe("CONFIRMED");
      expect(res.version).toBe(4);
    });

    it("accepts numeric expectedVersion when confirming or performing other lifecycle actions", async () => {
      mockBffRequest.mockResolvedValueOnce({
        candidateId: "cand-1",
        status: "DEFERRED",
        version: 4,
      });

      await candidateAction("cand-1", "defer", 3);

      expect(mockBffRequest).toHaveBeenCalledWith("/mail-import/candidates/cand-1/defer", {
        method: "POST",
        json: { expectedVersion: 3 },
      });
    });
  });

  describe("bulkAction", () => {
    it("passes optional accountId and categoryId in bulk confirm request body", async () => {
      mockBffRequest.mockResolvedValueOnce({ outcomes: [] });
      await bulkAction(
        "confirm",
        [{ candidateId: "c1", expectedVersion: 1 }],
        { accountId: "acc-1", categoryId: "cat-1" },
      );
      expect(mockBffRequest).toHaveBeenCalledWith("/mail-import/candidates/bulk-confirm", {
        method: "POST",
        json: {
          actions: [{ candidateId: "c1", expectedVersion: 1 }],
          accountId: "acc-1",
          categoryId: "cat-1",
        },
      });
    });
  });

  describe("error presentation", () => {
    it("uses the shared localized error contract instead of a server message or code", () => {
      const message = mailImportErrorMessage(
        { code: "CONFLICT", message: "Changed elsewhere" },
        (key, params) => {
          const segments = key.split(".");
          let value: unknown = translations.en;
          for (const segment of segments) value = (value as Record<string, unknown>)[segment];
          return typeof value === "string"
            ? value.replace(/\{(\w+)\}/g, (_, name) => String(params?.[name] ?? ""))
            : key;
        },
        "mailImport.errors.candidate",
      );
      expect(message).toContain("The data has changed");
      expect(message).not.toContain("Changed elsewhere");
      expect(message).not.toContain("CONFLICT");
    });
  });
});
