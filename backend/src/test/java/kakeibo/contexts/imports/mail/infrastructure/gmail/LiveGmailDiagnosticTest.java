package kakeibo.contexts.imports.mail.infrastructure.gmail;
import static org.assertj.core.api.Assertions.assertThat;

import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import kakeibo.contexts.imports.mail.application.MailConnectionCommandService;
import kakeibo.platform.config.MailImportProperties;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.StandardEnvironment;

/** Separately authorized, single-scenario diagnostic gate that cannot write release evidence. */
@Tag("live-gmail")
@SpringBootTest
class LiveGmailDiagnosticTest {
    @Autowired private GmailInboxAdapter inbox;
    @Autowired private MailConnectionCommandService service;
    @Autowired private MailImportProperties properties;
    @Autowired private GmailMimeDecoder decoder;
    @Autowired private MeterRegistry meters;

    @Test
    void recordsOnlyTheSelectedDiagnosticScenario() {
        Assumptions.assumeTrue(
                !LiveGmailScenarioRunnerFactory.isReleaseSelector(
                        System.getenv("MAIL_IMPORT_LIVE_SCENARIO")),
                "diagnostic runs require exactly one named MAIL_IMPORT_LIVE_SCENARIO");

        RedactedGmailEvidence evidence =
                LiveGmailScenarioRunnerFactory.create(
                                new StandardEnvironment(),
                                inbox,
                                service,
                                FreshGmailInboxAdapterFactory.configured(properties, decoder, meters),
                                ConfiguredLiveOAuthGrant.refresher(properties, meters),
                                ConfiguredLiveOAuthGrant.tokenInfoInspector(),
                                Clock.systemUTC())
                        .runConfiguredDiagnostic();

        assertThat(evidence.status()).isEqualTo(GateStatus.PASS);
    }
}
