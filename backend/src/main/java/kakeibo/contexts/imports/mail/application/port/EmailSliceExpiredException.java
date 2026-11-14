package kakeibo.contexts.imports.mail.application.port;

/** Stops mailbox I/O when the current slice deadline or lease authority has expired. */
public class EmailSliceExpiredException extends RuntimeException {
    public EmailSliceExpiredException() {
        super("Mail import slice can no longer start a mailbox request");
    }
}
