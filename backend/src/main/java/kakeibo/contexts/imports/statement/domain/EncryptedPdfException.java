package kakeibo.contexts.imports.statement.domain;

/** Signals that a statement cannot be parsed without a PDF password. */
public class EncryptedPdfException extends RuntimeException {
    /** Creates the stable statement-import failure exposed through the API error contract. */
    public EncryptedPdfException(String message) {
        super(message);
    }
}
