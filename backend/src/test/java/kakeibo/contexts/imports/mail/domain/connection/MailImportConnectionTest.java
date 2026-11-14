package kakeibo.contexts.imports.mail.domain.connection;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;
import org.junit.jupiter.api.Test;

class MailImportConnectionTest {

    @Test
    void advancesThroughOnlyTheApprovedVerificationLifecycle() {
        var connection =
                MailImportConnection.addressIssued(
                        UUID.randomUUID(), UUID.randomUUID(), "inbox@example.com");

        connection.markVerificationReady();
        connection.markVerificationOpened();
        connection.markSetupReady();
        connection.activate();

        assertThat(connection.status()).isEqualTo(ConnectionStatus.ACTIVE);
        assertThat(connection.version()).isEqualTo(4);
    }

    @Test
    void rejectsSkippingVerificationSteps() {
        var connection =
                MailImportConnection.addressIssued(
                        UUID.randomUUID(), UUID.randomUUID(), "inbox@example.com");

        assertThatThrownBy(connection::activate).isInstanceOf(IllegalStateException.class);
    }
}
