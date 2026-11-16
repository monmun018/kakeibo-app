package kakeibo.platform.mail;

/** Raised when transactional email delivery is disabled, unconfigured, or fails upstream. */
public class EmailDeliveryUnavailableException extends RuntimeException {

    /** Creates an email delivery unavailable error without leaking credentials or message content. */
    public EmailDeliveryUnavailableException(String message) {
        super(message);
    }

    /** Creates an email delivery unavailable error wrapping a transport failure. */
    public EmailDeliveryUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
