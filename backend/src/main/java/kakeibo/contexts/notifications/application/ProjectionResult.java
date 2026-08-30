package kakeibo.contexts.notifications.application;

/** Represents the idempotent outcome of a notification projection attempt. */
public enum ProjectionResult {
  CREATED,
  ALREADY_PROJECTED
}
