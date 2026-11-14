package kakeibo.contexts.imports.mail.application.port;

/** Defines the single raw-message size fence shared by mailbox I/O and durable auditing. */
public final class MailImportMessageLimits {
    public static final long MAX_RAW_SIZE_BYTES = 1024L * 1024L;

    private MailImportMessageLimits() {}
}
