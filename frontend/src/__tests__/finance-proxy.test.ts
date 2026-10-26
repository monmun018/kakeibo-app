import { describe, expect, it } from "vitest";
import { isAllowed, mutationContentType } from "../app/api/bff/proxy-policy";
describe("financial workflow proxy boundary", () => {
  it("exposes only the owned summary and named JSON commands/previews", () => {
    expect(isAllowed("GET", ["finance"])).toBe(true);
    for (const action of [
      "create_loan",
      "pay_loan",
      "archive_loan",
      "activate_card",
      "configure_card",
      "rebase_card",
      "close_statement",
      "reopen_statement",
      "pay_card",
      "reconcile",
      "transfer",
      "convert",
      "reverse",
    ]) {
      expect(isAllowed("POST", ["finance", action])).toBe(true);
      expect(isAllowed("POST", ["finance", "preview", action])).toBe(true);
      expect(mutationContentType(["finance", action])).toBe("json");
    }
    expect(isAllowed("GET", ["finance", "pay_card"])).toBe(false);
    expect(isAllowed("POST", ["finance", "arbitrary_admin_action"])).toBe(false);
    expect(isAllowed("POST", ["finance", "preview", "anything"])).toBe(false);
  });
});
