import { notificationKeys } from "./queries";
import type { RealtimeFeatureAdapter } from "../realtime";

export const NOTIFICATION_CHANGED_SIGNAL = "notification.changed";

/**
 * Notifications inbox realtime plugin (Option 1 Pure Thin Signal -> Query Invalidation).
 * Invalidates unread count immediately when active and marks list queries stale so closed drawers
 * incur zero background list fetches while open drawers refresh immediately.
 */
export const notificationsRealtimeAdapter: RealtimeFeatureAdapter = {
  id: "notifications",
  eventTypes: [NOTIFICATION_CHANGED_SIGNAL],
  supportedSchemaVersions: [1],
  getInvalidateQueryKeys: () => [notificationKeys.unreadCount(), notificationKeys.lists()],
  getRecoveryQueryKeys: () => [notificationKeys.unreadCount(), notificationKeys.lists()],
};
