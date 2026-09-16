import type { TransactionMutationInput, TransactionMutationResult } from "./model";

type UpdateTransaction = (input: TransactionMutationInput) => Promise<TransactionMutationResult>;
type ConfirmSourceUnlock = (message: string) => boolean;

const SOURCE_UNLOCK_CONFIRMATION =
  "銀行明細から取り込んだ項目を編集します。元の明細との自動同期を解除します。続行しますか？";

function errorMessage(error: unknown): string {
  if (error instanceof Error) return error.message;
  if (typeof error === "object" && error !== null && "message" in error) {
    const message = (error as { message?: unknown }).message;
    return typeof message === "string" ? message : "";
  }
  return "";
}

/** Returns whether the API rejected an edit because a strict source must be unlocked first. */
export function isSourceUnlockRequired(error: unknown): boolean {
  return errorMessage(error).includes("SOURCE_FIELD_LOCKED");
}

/** Retries a locked source edit only after the user explicitly confirms the provenance change. */
export async function updateTransactionWithSourceUnlock(
  update: UpdateTransaction,
  input: TransactionMutationInput,
  confirm: ConfirmSourceUnlock,
): Promise<TransactionMutationResult> {
  try {
    return await update(input);
  } catch (error) {
    if (input.confirmSourceUnlock || !isSourceUnlockRequired(error)) {
      throw error;
    }
    if (!confirm(SOURCE_UNLOCK_CONFIRMATION)) {
      throw error;
    }
    return update({ ...input, confirmSourceUnlock: true });
  }
}
