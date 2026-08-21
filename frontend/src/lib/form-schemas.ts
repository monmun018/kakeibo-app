import { z } from "zod";

type TransactionSchemaMessages = {
  accountRequired?: string;
  amountInvalid?: string;
  categoryRequired?: string;
  toAccountRequired?: string;
};

type PasswordSchemaMessages = {
  currentPasswordRequired?: string;
  newPasswordInvalid?: string;
};

export const profileFormSchema = z.object({
  name: z.string().trim().max(100),
});

export function createTransactionFormSchema(messages: TransactionSchemaMessages = {}) {
  return z
    .object({
      type: z.enum(["income", "expense", "transfer"]),
      accountId: z.string(),
      toAccountId: z.string(),
      categoryId: z.string(),
      amount: z.string(),
      txnDate: z.string().regex(/^\d{4}-\d{2}-\d{2}$/),
      note: z.string(),
    })
    .superRefine((value, context) => {
      if (!value.accountId) {
        context.addIssue({
          code: "custom",
          path: ["accountId"],
          message: messages.accountRequired ?? "Account is required",
        });
      }

      const amount = Number(value.amount || 0);
      if (!Number.isFinite(amount) || amount <= 0) {
        context.addIssue({
          code: "custom",
          path: ["amount"],
          message: messages.amountInvalid ?? "Amount must be greater than zero",
        });
      }

      if (value.type === "transfer") {
        if (!value.toAccountId || value.toAccountId === value.accountId) {
          context.addIssue({
            code: "custom",
            path: ["toAccountId"],
            message: messages.toAccountRequired ?? "Destination account is required",
          });
        }
        return;
      }

      if (!value.categoryId) {
        context.addIssue({
          code: "custom",
          path: ["categoryId"],
          message: messages.categoryRequired ?? "Category is required",
        });
      }
    });
}

export const transactionFormSchema = createTransactionFormSchema();

export function createPasswordFormSchema(
  requiresCurrentPassword: boolean,
  messages: PasswordSchemaMessages = {},
) {
  return z.object({
    currentPassword: requiresCurrentPassword
      ? z.string().min(1, messages.currentPasswordRequired ?? "Current password is required")
      : z.string(),
    newPassword: z
      .string()
      .min(6, messages.newPasswordInvalid ?? "Password must contain at least 6 characters"),
  });
}
