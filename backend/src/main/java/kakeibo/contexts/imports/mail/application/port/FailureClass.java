package kakeibo.contexts.imports.mail.application.port;

/** Classification used to choose retry or terminal behavior after Gmail processing failures. */
public enum FailureClass {
  NONE,
  GMAIL_TRANSIENT,
  GMAIL_PERMANENT
}
