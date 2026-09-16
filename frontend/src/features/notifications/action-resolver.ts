const UUID_REGEX = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
const MONTH_REGEX = /^\d{4}-(0[1-9]|1[0-2])$/;

export function isValidUuid(value: unknown): value is string {
  return typeof value === "string" && UUID_REGEX.test(value);
}

export function isValidMonth(value: unknown): value is string {
  return typeof value === "string" && MONTH_REGEX.test(value);
}

export type NotificationActionInput =
  | {
      actionType?: string | null;
      actionParams?: Record<string, unknown> | null;
    }
  | null
  | undefined;

/**
 * Maps structured action types and parameters to exact internal application routes.
 * Returns null for unknown action types, invalid UUIDs, invalid month formats, missing parameters,
 * or arbitrary/external URLs.
 */
export function resolveNotificationAction(action: NotificationActionInput): string | null {
  if (!action || !action.actionType || !action.actionParams) {
    return null;
  }

  const { actionType, actionParams } = action;

  switch (actionType) {
    case "REVIEW_RECEIPT": {
      const { receiptId } = actionParams;
      if (!isValidUuid(receiptId)) {
        return null;
      }
      return `/tools/receipt-ocr/${encodeURIComponent(receiptId)}`;
    }
    case "REVIEW_MAIL_IMPORT": {
      const { importCandidateId } = actionParams;
      if (!isValidUuid(importCandidateId)) {
        return null;
      }
      return `/tools/mail-import/candidates/${encodeURIComponent(importCandidateId)}`;
    }
    case "VIEW_BUDGET": {
      const { budgetId, month } = actionParams;
      if (!isValidUuid(budgetId) || !isValidMonth(month)) {
        return null;
      }
      return `/budgets?month=${encodeURIComponent(month)}`;
    }
    case "VIEW_EXPORT_JOB": {
      const { exportJobId, exportType } = actionParams;
      if (!isValidUuid(exportJobId)) {
        return null;
      }
      if (exportType === "BACKUP") {
        return "/tools/backup";
      }
      if (exportType === "TRANSACTIONS") {
        return "/tools/export";
      }
      return null;
    }
    default:
      return null;
  }
}
