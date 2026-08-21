import { describe, expect, it } from "vitest";
import { createPasswordFormSchema, profileFormSchema, transactionFormSchema } from "../lib/form-schemas";

describe("form schemas", () => {
  it("allows a trimmed display name within the profile limit up to 120 characters", () => {
    expect(profileFormSchema.parse({ name: "  Nguyen Van A  " })).toEqual({ name: "Nguyen Van A" });

    const exact120Chars = "a".repeat(120);
    expect(profileFormSchema.parse({ name: `  ${exact120Chars}  ` })).toEqual({ name: exact120Chars });

    const tooLong121Chars = "a".repeat(121);
    expect(profileFormSchema.safeParse({ name: tooLong121Chars }).success).toBe(false);
  });

  it("rejects an invalid transaction selection", () => {
    const result = transactionFormSchema.safeParse({
      type: "transfer",
      accountId: "account-1",
      toAccountId: "account-1",
      categoryId: "",
      amount: "0",
      txnDate: "2026-08-21",
      note: "",
    });

    expect(result.success).toBe(false);
    if (!result.success) {
      const paths = result.error.issues.map((issue) => issue.path.join("."));
      expect(paths).toHaveLength(2);
      expect(paths).toEqual(expect.arrayContaining(["toAccountId", "amount"]));
    }
  });

  it("requires the current password only when changing an existing password", () => {
    const schema = createPasswordFormSchema(true);

    expect(schema.safeParse({ currentPassword: "", newPassword: "new-password" }).success).toBe(false);
    expect(schema.safeParse({ currentPassword: "old-password", newPassword: "new-password" }).success).toBe(
      true,
    );
  });
});
