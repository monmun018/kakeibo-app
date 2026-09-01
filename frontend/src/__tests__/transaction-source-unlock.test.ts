import { describe, expect, it, vi } from "vitest";
import { updateTransactionWithSourceUnlock } from "../features/transactions";
import type { TransactionMutationInput, TransactionMutationResult } from "../features/transactions/model";

const input: TransactionMutationInput = {
  commandKey: "update-1",
  type: "expense",
  accountId: "account-1",
  amount: 1000,
  currency: "JPY",
  txnDate: "2026-09-01",
  note: "edited",
};

const result: TransactionMutationResult = {
  transactionId: "transaction-1",
  commandKey: input.commandKey,
  acceptedAt: "2026-09-01T00:00:00Z",
};

describe("source-controlled transaction unlock", () => {
  it("retries with confirmation after a strict source lock response", async () => {
    const update = vi
      .fn<(data: TransactionMutationInput) => Promise<TransactionMutationResult>>()
      .mockRejectedValueOnce(new Error("SOURCE_FIELD_LOCKED: confirm unlock"))
      .mockResolvedValueOnce(result);
    const confirm = vi.fn().mockReturnValue(true);

    await expect(updateTransactionWithSourceUnlock(update, input, confirm)).resolves.toEqual(result);

    expect(confirm).toHaveBeenCalledWith(expect.stringContaining("銀行明細"));
    expect(update).toHaveBeenNthCalledWith(2, { ...input, confirmSourceUnlock: true });
  });

  it("does not retry when the user declines the unlock confirmation", async () => {
    const error = new Error("SOURCE_FIELD_LOCKED: confirm unlock");
    const update = vi.fn<(data: TransactionMutationInput) => Promise<TransactionMutationResult>>();
    update.mockRejectedValue(error);
    const confirm = vi.fn().mockReturnValue(false);

    await expect(updateTransactionWithSourceUnlock(update, input, confirm)).rejects.toBe(error);
    expect(update).toHaveBeenCalledTimes(1);
  });
});
