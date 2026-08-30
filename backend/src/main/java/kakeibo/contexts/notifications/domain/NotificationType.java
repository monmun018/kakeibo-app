package kakeibo.contexts.notifications.domain;

/** Closed vocabulary of business notification types known to the notification inbox. */
public enum NotificationType {
  RECEIPT_READY_FOR_REVIEW,
  MAIL_IMPORT_READY_FOR_REVIEW,
  EXPORT_COMPLETED,
  EXPORT_FAILED,
  BUDGET_THRESHOLD_REACHED
}
