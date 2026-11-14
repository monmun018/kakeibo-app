package kakeibo.contexts.imports.mail.application.port;

/**
 * Result of one bounded raw-mail fetch, including a safe outcome when payload size is excessive.
 */
public sealed interface ExternalEmailFetchResult permits ExternalEmail, OversizedExternalEmail {
    /** Identifies the external message whose fetch produced this result. */
    String externalMessageId();
}
