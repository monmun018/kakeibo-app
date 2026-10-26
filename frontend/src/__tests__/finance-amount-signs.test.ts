import { describe, expect, it } from "vitest";
import { getTransactionAmountPrefix } from "../lib/transaction-type-icon";

describe("financial amount signs", () => {
  it("retains a signed adjustment and incoming/outgoing principal", () => {
    expect(getTransactionAmountPrefix("adjustment", -1000)).toBe("-");
    expect(getTransactionAmountPrefix("adjustment", 1000)).toBe("+");
    expect(getTransactionAmountPrefix("loan_drawdown", 1000)).toBe("+");
    expect(getTransactionAmountPrefix("loan_collection", 1000)).toBe("+");
    expect(getTransactionAmountPrefix("loan_lending", 1000)).toBe("-");
    expect(getTransactionAmountPrefix("loan_repayment", 1000)).toBe("-");
  });
});
