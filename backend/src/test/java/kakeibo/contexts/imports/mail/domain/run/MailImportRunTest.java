package kakeibo.contexts.imports.mail.domain.run;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.OffsetDateTime;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class MailImportRunTest {

    @Test
    void rangeUsesFixedRequestStartWindow() {
        var started = OffsetDateTime.parse("2026-08-09T12:00:00Z");

        assertThat(MailImportRange.TWO_WEEKS.windowAt(started))
                .isEqualTo(new ImportWindow(started.minusDays(14), started));
    }

    @Test
    void rejectsUnknownRangeWireValue() {
        assertThatThrownBy(() -> MailImportRange.fromWire("2m"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> MailImportRange.fromWire("4m"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void runRejectsInvalidTerminalTransition() {
        var run = MailImportRun.queued(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());

        assertThatThrownBy(() -> run.transitionTo(RunStatus.SUCCEEDED))
                .isInstanceOf(IllegalStateException.class);
    }
}
