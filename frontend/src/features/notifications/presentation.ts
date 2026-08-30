import type { Notification } from "./model";
import { resolveNotificationAction } from "./action-resolver";

export type NotificationPresentation = {
  title: string;
  message: string;
  actionUrl: string | null;
  actionLabel?: string;
};

export type TranslateFn = (key: string, params?: Record<string, string | number>) => string;

function getExportTypeLabel(exportType: unknown, t: TranslateFn): string {
  if (typeof exportType === "string" && exportType.trim().length > 0) {
    const key = `notifications.exportTypes.${exportType}`;
    const localized = t(key);
    if (localized && localized !== key) {
      return localized;
    }
  }
  return String(exportType ?? "");
}

/**
 * Resolves localized presentation (title, message, CTA label, and route) for a structured notification.
 * Uses structured params only, rendering text only (no HTML or dangerouslySetInnerHTML).
 */
export function resolveNotificationPresentation(
  notification: Pick<Notification, "type" | "contentParams" | "actionType" | "actionParams">,
  t: TranslateFn,
): NotificationPresentation {
  const { type, contentParams, actionType, actionParams } = notification;

  let title = "";
  let message = "";

  switch (type) {
    case "RECEIPT_READY_FOR_REVIEW": {
      title = t("notifications.types.RECEIPT_READY_FOR_REVIEW.title");
      message = t("notifications.types.RECEIPT_READY_FOR_REVIEW.message");
      break;
    }
    case "MAIL_IMPORT_READY_FOR_REVIEW": {
      title = t("notifications.types.MAIL_IMPORT_READY_FOR_REVIEW.title");
      message = t("notifications.types.MAIL_IMPORT_READY_FOR_REVIEW.message");
      break;
    }
    case "EXPORT_COMPLETED": {
      const exportTypeLabel = getExportTypeLabel(contentParams?.exportType, t);
      title = t("notifications.types.EXPORT_COMPLETED.title");
      message = t("notifications.types.EXPORT_COMPLETED.message", {
        exportType: exportTypeLabel,
      });
      break;
    }
    case "EXPORT_FAILED": {
      const exportTypeLabel = getExportTypeLabel(contentParams?.exportType, t);
      title = t("notifications.types.EXPORT_FAILED.title");
      message = t("notifications.types.EXPORT_FAILED.message", {
        exportType: exportTypeLabel,
      });
      break;
    }
    case "BUDGET_THRESHOLD_REACHED": {
      const threshold = contentParams?.threshold;
      if (threshold === 100 || threshold === "100") {
        title = t("notifications.types.BUDGET_THRESHOLD_REACHED.title100");
      } else if (threshold === 80 || threshold === "80") {
        title = t("notifications.types.BUDGET_THRESHOLD_REACHED.title80");
      } else {
        title = t("notifications.types.BUDGET_THRESHOLD_REACHED.title", {
          threshold: String(threshold ?? ""),
        });
      }
      message = t("notifications.types.BUDGET_THRESHOLD_REACHED.message", {
        month: String(contentParams?.month ?? ""),
        threshold: String(threshold ?? ""),
      });
      break;
    }
    default: {
      title = t(`notifications.types.${type}.title`);
      if (title === `notifications.types.${type}.title`) {
        title = t("notifications.title");
      }
      message = t(`notifications.types.${type}.message`);
      if (message === `notifications.types.${type}.message`) {
        message = "";
      }
      break;
    }
  }

  const actionUrl = resolveNotificationAction({ actionType, actionParams });
  let actionLabel: string | undefined;

  if (actionUrl && actionType) {
    if (actionType === "VIEW_EXPORT_JOB" && actionParams?.exportType === "BACKUP") {
      actionLabel = t("notifications.actions.VIEW_BACKUP");
    } else {
      actionLabel = t(`notifications.actions.${actionType}`);
      if (actionLabel === `notifications.actions.${actionType}`) {
        actionLabel = t("notifications.viewDetails");
      }
    }
  }

  return {
    title,
    message,
    actionUrl,
    actionLabel,
  };
}
