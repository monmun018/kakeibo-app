package kakeibo.contexts.imports.mail.domain.connection;

/** Lifecycle states for a user's mail forwarding connection. */
public enum ConnectionStatus {
  ADDRESS_ISSUED,
  VERIFICATION_READY,
  VERIFICATION_OPENED,
  SETUP_READY,
  ACTIVE,
  DISABLED,
  ROTATED
}
