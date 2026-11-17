package kakeibo.platform.mail;

/** Sends short-lived transactional security emails such as step-up verification codes. */
public interface TransactionalEmailSender {

    /**
     * Delivers a plain-text transactional email to {@code recipientEmail}, throwing {@link
     * EmailDeliveryUnavailableException} when email transport is unconfigured or fails.
     */
    void send(String recipientEmail, String subject, String body);
}
