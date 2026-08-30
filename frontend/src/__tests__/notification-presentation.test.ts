import { describe, expect, it } from "vitest";
import { translate } from "../components/i18n-provider";
import type { Locale } from "../i18n/translations";
import { resolveNotificationAction } from "../features/notifications/action-resolver";
import { resolveNotificationPresentation } from "../features/notifications/presentation";

describe("Notification Action Resolver", () => {
  const validReceiptId = "0d27dca0-64cc-4daa-891f-b38a55290d88";
  const validCandidateId = "1a2b3c4d-5e6f-7a8b-9c0d-1e2f3a4b5c6d";
  const validBudgetId = "a0b1c2d3-e4f5-6789-0123-456789abcdef";
  const validExportJobId = "98765432-10fe-dcba-9876-543210fedcba";

  it("maps REVIEW_RECEIPT to exact internal receipt OCR route when receiptId is valid UUID", () => {
    expect(
      resolveNotificationAction({
        actionType: "REVIEW_RECEIPT",
        actionParams: { receiptId: validReceiptId },
      }),
    ).toBe(`/tools/receipt-ocr/${validReceiptId}`);
  });

  it("returns null for REVIEW_RECEIPT with invalid or missing receiptId", () => {
    expect(
      resolveNotificationAction({
        actionType: "REVIEW_RECEIPT",
        actionParams: { receiptId: "not-a-uuid" },
      }),
    ).toBeNull();

    expect(
      resolveNotificationAction({
        actionType: "REVIEW_RECEIPT",
        actionParams: {},
      }),
    ).toBeNull();
  });

  it("maps REVIEW_MAIL_IMPORT to exact internal mail candidate review route when importCandidateId is valid UUID", () => {
    expect(
      resolveNotificationAction({
        actionType: "REVIEW_MAIL_IMPORT",
        actionParams: { importCandidateId: validCandidateId },
      }),
    ).toBe(`/tools/mail-import/candidates/${validCandidateId}`);
  });

  it("returns null for REVIEW_MAIL_IMPORT with invalid or missing importCandidateId", () => {
    expect(
      resolveNotificationAction({
        actionType: "REVIEW_MAIL_IMPORT",
        actionParams: { importCandidateId: "../invalid/path" },
      }),
    ).toBeNull();

    expect(
      resolveNotificationAction({
        actionType: "REVIEW_MAIL_IMPORT",
        actionParams: null,
      }),
    ).toBeNull();
  });

  it("maps VIEW_BUDGET to /budgets with encoded month query when budgetId and month are valid", () => {
    expect(
      resolveNotificationAction({
        actionType: "VIEW_BUDGET",
        actionParams: { budgetId: validBudgetId, month: "2026-08" },
      }),
    ).toBe("/budgets?month=2026-08");
  });

  it("returns null for VIEW_BUDGET when month format is invalid or budgetId is invalid", () => {
    expect(
      resolveNotificationAction({
        actionType: "VIEW_BUDGET",
        actionParams: { budgetId: validBudgetId, month: "2026-13" },
      }),
    ).toBeNull();

    expect(
      resolveNotificationAction({
        actionType: "VIEW_BUDGET",
        actionParams: { budgetId: validBudgetId, month: "invalid" },
      }),
    ).toBeNull();

    expect(
      resolveNotificationAction({
        actionType: "VIEW_BUDGET",
        actionParams: { budgetId: "invalid-uuid", month: "2026-08" },
      }),
    ).toBeNull();
  });

  it("maps VIEW_EXPORT_JOB with BACKUP to /tools/backup and TRANSACTIONS to /tools/export when valid UUID", () => {
    expect(
      resolveNotificationAction({
        actionType: "VIEW_EXPORT_JOB",
        actionParams: { exportJobId: validExportJobId, exportType: "BACKUP" },
      }),
    ).toBe("/tools/backup");

    expect(
      resolveNotificationAction({
        actionType: "VIEW_EXPORT_JOB",
        actionParams: { exportJobId: validExportJobId, exportType: "TRANSACTIONS" },
      }),
    ).toBe("/tools/export");
  });

  it("returns null for VIEW_EXPORT_JOB when exportType is missing, unknown, or arbitrary", () => {
    expect(
      resolveNotificationAction({
        actionType: "VIEW_EXPORT_JOB",
        actionParams: { exportJobId: validExportJobId },
      }),
    ).toBeNull();

    expect(
      resolveNotificationAction({
        actionType: "VIEW_EXPORT_JOB",
        actionParams: { exportJobId: validExportJobId, exportType: "CUSTOM_EXPORT" },
      }),
    ).toBeNull();

    expect(
      resolveNotificationAction({
        actionType: "VIEW_EXPORT_JOB",
        actionParams: { exportJobId: validExportJobId, exportType: "/arbitrary/route" },
      }),
    ).toBeNull();
  });

  it("returns null for VIEW_EXPORT_JOB when exportJobId is invalid", () => {
    expect(
      resolveNotificationAction({
        actionType: "VIEW_EXPORT_JOB",
        actionParams: { exportJobId: "invalid-id", exportType: "BACKUP" },
      }),
    ).toBeNull();
  });

  it("returns null for unknown action types, arbitrary URLs, and malformed inputs", () => {
    expect(
      resolveNotificationAction({
        actionType: "UNKNOWN",
        actionParams: { url: "https://evil.example" },
      } as never),
    ).toBeNull();

    expect(resolveNotificationAction(null)).toBeNull();
    expect(resolveNotificationAction(undefined)).toBeNull();
    expect(resolveNotificationAction({ actionType: null, actionParams: {} })).toBeNull();
  });
});

describe("Notification Presentation Resolver", () => {
  const locales: Locale[] = ["en", "ja", "vi"];

  it.each(locales)(
    "resolves localized title, message, and CTA for RECEIPT_READY_FOR_REVIEW in %s",
    (locale) => {
      const t = (key: string, params?: Record<string, string | number>) =>
        translate(locale, key, params);

      const presentation = resolveNotificationPresentation(
        {
          type: "RECEIPT_READY_FOR_REVIEW",
          contentParams: { receiptId: "0d27dca0-64cc-4daa-891f-b38a55290d88" },
          actionType: "REVIEW_RECEIPT",
          actionParams: { receiptId: "0d27dca0-64cc-4daa-891f-b38a55290d88" },
        },
        t,
      );

      expect(presentation.title).toBeTruthy();
      expect(presentation.title).not.toContain("notifications.types");
      expect(presentation.message).toBeTruthy();
      expect(presentation.message).not.toContain("notifications.types");
      expect(presentation.actionLabel).toBeTruthy();
      expect(presentation.actionUrl).toBe(
        "/tools/receipt-ocr/0d27dca0-64cc-4daa-891f-b38a55290d88",
      );
    },
  );

  it.each(locales)(
    "resolves localized title, message, and CTA for MAIL_IMPORT_READY_FOR_REVIEW in %s",
    (locale) => {
      const t = (key: string, params?: Record<string, string | number>) =>
        translate(locale, key, params);

      const presentation = resolveNotificationPresentation(
        {
          type: "MAIL_IMPORT_READY_FOR_REVIEW",
          contentParams: { importCandidateId: "1a2b3c4d-5e6f-7a8b-9c0d-1e2f3a4b5c6d" },
          actionType: "REVIEW_MAIL_IMPORT",
          actionParams: { importCandidateId: "1a2b3c4d-5e6f-7a8b-9c0d-1e2f3a4b5c6d" },
        },
        t,
      );

      expect(presentation.title).toBeTruthy();
      expect(presentation.message).toBeTruthy();
      expect(presentation.actionLabel).toBeTruthy();
      expect(presentation.actionUrl).toBe(
        "/tools/mail-import/candidates/1a2b3c4d-5e6f-7a8b-9c0d-1e2f3a4b5c6d",
      );
    },
  );

  it("resolves genuinely localized export type messages and labels in English", () => {
    const t = (key: string, params?: Record<string, string | number>) =>
      translate("en", key, params);

    const completedBackup = resolveNotificationPresentation(
      {
        type: "EXPORT_COMPLETED",
        contentParams: {
          exportJobId: "98765432-10fe-dcba-9876-543210fedcba",
          exportType: "BACKUP",
        },
        actionType: "VIEW_EXPORT_JOB",
        actionParams: {
          exportJobId: "98765432-10fe-dcba-9876-543210fedcba",
          exportType: "BACKUP",
        },
      },
      t,
    );
    expect(completedBackup.title).toBe("Export completed");
    expect(completedBackup.message).toBe("Backup export is ready for download.");
    expect(completedBackup.actionLabel).toBe("View backup");
    expect(completedBackup.actionUrl).toBe("/tools/backup");

    const failedTransactions = resolveNotificationPresentation(
      {
        type: "EXPORT_FAILED",
        contentParams: {
          exportJobId: "98765432-10fe-dcba-9876-543210fedcba",
          exportType: "TRANSACTIONS",
        },
        actionType: "VIEW_EXPORT_JOB",
        actionParams: {
          exportJobId: "98765432-10fe-dcba-9876-543210fedcba",
          exportType: "TRANSACTIONS",
        },
      },
      t,
    );
    expect(failedTransactions.title).toBe("Export failed");
    expect(failedTransactions.message).toBe("Failed to export Transactions.");
    expect(failedTransactions.actionLabel).toBe("View export");
    expect(failedTransactions.actionUrl).toBe("/tools/export");
  });

  it("resolves genuinely localized export type messages and labels in Japanese", () => {
    const t = (key: string, params?: Record<string, string | number>) =>
      translate("ja", key, params);

    const completedBackup = resolveNotificationPresentation(
      {
        type: "EXPORT_COMPLETED",
        contentParams: {
          exportJobId: "98765432-10fe-dcba-9876-543210fedcba",
          exportType: "BACKUP",
        },
        actionType: "VIEW_EXPORT_JOB",
        actionParams: {
          exportJobId: "98765432-10fe-dcba-9876-543210fedcba",
          exportType: "BACKUP",
        },
      },
      t,
    );
    expect(completedBackup.title).toBe("エクスポート完了");
    expect(completedBackup.message).toBe("バックアップのエクスポートが完了しました。");
    expect(completedBackup.actionLabel).toBe("バックアップを表示");
    expect(completedBackup.actionUrl).toBe("/tools/backup");

    const failedTransactions = resolveNotificationPresentation(
      {
        type: "EXPORT_FAILED",
        contentParams: {
          exportJobId: "98765432-10fe-dcba-9876-543210fedcba",
          exportType: "TRANSACTIONS",
        },
        actionType: "VIEW_EXPORT_JOB",
        actionParams: {
          exportJobId: "98765432-10fe-dcba-9876-543210fedcba",
          exportType: "TRANSACTIONS",
        },
      },
      t,
    );
    expect(failedTransactions.title).toBe("エクスポート失敗");
    expect(failedTransactions.message).toBe("取引履歴のエクスポートに失敗しました。");
    expect(failedTransactions.actionLabel).toBe("エクスポートを表示");
    expect(failedTransactions.actionUrl).toBe("/tools/export");
  });

  it("resolves genuinely localized export type messages and labels in Vietnamese", () => {
    const t = (key: string, params?: Record<string, string | number>) =>
      translate("vi", key, params);

    const completedBackup = resolveNotificationPresentation(
      {
        type: "EXPORT_COMPLETED",
        contentParams: {
          exportJobId: "98765432-10fe-dcba-9876-543210fedcba",
          exportType: "BACKUP",
        },
        actionType: "VIEW_EXPORT_JOB",
        actionParams: {
          exportJobId: "98765432-10fe-dcba-9876-543210fedcba",
          exportType: "BACKUP",
        },
      },
      t,
    );
    expect(completedBackup.title).toBe("Xuất dữ liệu hoàn tất");
    expect(completedBackup.message).toBe("Tệp xuất bản sao lưu đã sẵn sàng để tải xuống.");
    expect(completedBackup.actionLabel).toBe("Xem bản sao lưu");
    expect(completedBackup.actionUrl).toBe("/tools/backup");

    const failedTransactions = resolveNotificationPresentation(
      {
        type: "EXPORT_FAILED",
        contentParams: {
          exportJobId: "98765432-10fe-dcba-9876-543210fedcba",
          exportType: "TRANSACTIONS",
        },
        actionType: "VIEW_EXPORT_JOB",
        actionParams: {
          exportJobId: "98765432-10fe-dcba-9876-543210fedcba",
          exportType: "TRANSACTIONS",
        },
      },
      t,
    );
    expect(failedTransactions.title).toBe("Xuất dữ liệu thất bại");
    expect(failedTransactions.message).toBe("Không thể xuất tệp giao dịch.");
    expect(failedTransactions.actionLabel).toBe("Xem tệp xuất");
    expect(failedTransactions.actionUrl).toBe("/tools/export");
  });

  it.each(locales)(
    "resolves 80%% warning and 100%% threshold titles and month/threshold message for BUDGET_THRESHOLD_REACHED in %s",
    (locale) => {
      const t = (key: string, params?: Record<string, string | number>) =>
        translate(locale, key, params);

      const budget80 = resolveNotificationPresentation(
        {
          type: "BUDGET_THRESHOLD_REACHED",
          contentParams: {
            budgetId: "a0b1c2d3-e4f5-6789-0123-456789abcdef",
            month: "2026-08",
            threshold: 80,
          },
          actionType: "VIEW_BUDGET",
          actionParams: {
            budgetId: "a0b1c2d3-e4f5-6789-0123-456789abcdef",
            month: "2026-08",
          },
        },
        t,
      );

      expect(budget80.title).toBeTruthy();
      expect(budget80.message).toContain("2026-08");
      expect(budget80.message).toContain("80");
      expect(budget80.actionUrl).toBe("/budgets?month=2026-08");

      const budget100 = resolveNotificationPresentation(
        {
          type: "BUDGET_THRESHOLD_REACHED",
          contentParams: {
            budgetId: "a0b1c2d3-e4f5-6789-0123-456789abcdef",
            month: "2026-08",
            threshold: 100,
          },
          actionType: "VIEW_BUDGET",
          actionParams: {
            budgetId: "a0b1c2d3-e4f5-6789-0123-456789abcdef",
            month: "2026-08",
          },
        },
        t,
      );

      expect(budget100.title).toBeTruthy();
      expect(budget100.message).toContain("2026-08");
      expect(budget100.message).toContain("100");
    },
  );
});
