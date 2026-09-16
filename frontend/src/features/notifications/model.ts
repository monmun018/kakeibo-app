export type NotificationType =
  | "RECEIPT_READY_FOR_REVIEW"
  | "MAIL_IMPORT_READY_FOR_REVIEW"
  | "EXPORT_COMPLETED"
  | "EXPORT_FAILED"
  | "BUDGET_THRESHOLD_REACHED";

export type NotificationActionType =
  | "REVIEW_RECEIPT"
  | "REVIEW_MAIL_IMPORT"
  | "VIEW_EXPORT_JOB"
  | "VIEW_BUDGET";

export type NotificationCategory = "BUDGET" | "RECEIPT" | "MAIL_IMPORT" | "EXPORT";

export type NotificationPriority = "HIGH" | "MEDIUM" | "LOW";

export type NotificationFilter = "ALL" | "UNREAD" | "ALERTS";

export type Notification = {
  id: string;
  type: NotificationType;
  category: NotificationCategory;
  priority: NotificationPriority;
  contentParams: Record<string, unknown>;
  actionType?: NotificationActionType | null;
  actionParams: Record<string, unknown>;
  createdAt: string;
  read: boolean;
};

export type NotificationPage = {
  items: Notification[];
  page: number;
  size: number;
  total: number;
};

export type NotificationListQuery = {
  page?: number;
  size?: number;
  filter?: NotificationFilter;
};

export type UnreadCount = {
  count: number;
};
