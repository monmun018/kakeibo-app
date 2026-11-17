package kakeibo.platform.mail;

import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class SmtpTransactionalEmailSenderTest {

    @Test
    void rejectsMissingCredentialsWhenAuthenticationIsRequired() {
        var sender =
                new SmtpTransactionalEmailSender(
                        true, "localhost", 1025, "", "", "sender@example.test", true, true);
        assertThrows(
                EmailDeliveryUnavailableException.class,
                () -> sender.send("recipient@example.test", "subject", "message"));
    }
}
