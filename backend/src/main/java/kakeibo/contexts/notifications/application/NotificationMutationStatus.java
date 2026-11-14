package kakeibo.contexts.notifications.application;

/** Outcome of an idempotent single-item notification state mutation in persistent storage. */
public enum NotificationMutationStatus {
    /** Notification did not exist or was not accessible to the caller. */
    NOT_FOUND,
    /** Notification existed in a matching valid state and needed no column modification. */
    UNCHANGED,
    /** Notification row transitioned state and was updated in the database. */
    CHANGED
}
