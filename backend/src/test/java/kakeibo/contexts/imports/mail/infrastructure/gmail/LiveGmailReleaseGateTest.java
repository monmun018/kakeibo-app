package kakeibo.contexts.imports.mail.infrastructure.gmail;
import static org.assertj.core.api.Assertions.assertThat;

import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import java.util.List;
import kakeibo.contexts.imports.mail.application.MailConnectionCommandService;
import kakeibo.platform.config.MailImportProperties;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.StandardEnvironment;

/** Separately authorized release gate that fails closed until all external observations pass. */
@Tag("live-gmail")
@SpringBootTest
class LiveGmailReleaseGateTest {
    @Autowired private GmailInboxAdapter inbox;
    @Autowired private MailConnectionCommandService service;
    @Autowired private MailImportProperties properties;
    @Autowired private GmailMimeDecoder decoder;
    @Autowired private MeterRegistry meters;

    @Test
    void recordsRedactedReleaseEvidenceOnlyForTheCompletePassingScenarioSet() {
        Assumptions.assumeTrue(
                LiveGmailScenarioRunnerFactory.isReleaseSelector(
                        System.getenv("MAIL_IMPORT_LIVE_SCENARIO")),
                "release runs require MAIL_IMPORT_LIVE_SCENARIO=all");

        List<RedactedGmailEvidence> evidence =
                LiveGmailScenarioRunnerFactory.create(
                                new StandardEnvironment(),
                                inbox,
                                service,
                                FreshGmailInboxAdapterFactory.configured(properties, decoder, meters),
                                ConfiguredLiveOAuthGrant.refresher(properties, meters),
                                ConfiguredLiveOAuthGrant.tokenInfoInspector(),
                                Clock.systemUTC())
                        .runAllConfiguredScenarios();

        assertThat(evidence)
                .extracting(RedactedGmailEvidence::scenario)
                .containsExactly(
                        "verification",
                        "redirect",
                        "id-authentication",
                        "epoch-query",
                        "refresh-after-restart",
                        "automatic-forwarding");
        assertThat(evidence).allSatisfy(item -> assertThat(item.status()).isEqualTo(GateStatus.PASS));
        assertThat(evidence)
                .allSatisfy(item -> assertThat(item.messageIdHash()).matches("^[0-9a-f]{64}$"));
        assertThat(evidence)
                .allSatisfy(item -> assertThat(item.headerNames()).doesNotContain("authorization"));
        assertThat(
                        evidence.stream()
                                .filter(item -> item.scenario().equals("automatic-forwarding"))
                                .findFirst()
                                .orElseThrow()
                                .subresults())
                .extracting(RedactedGateSubresult::name)
                .containsExactly(
                        "ID_PAYMENT",
                        "MASTERCARD_PAYMENT",
                        "CODE_PAYMENT",
                        "ONLINE_PAYMENT",
                        "MERCARD_AUTHORIZATION",
                        "APPLE_PAY_PAYMENT");
        assertThat(
                        evidence.stream()
                                .filter(item -> item.scenario().equals("automatic-forwarding"))
                                .findFirst()
                                .orElseThrow()
                                .subresults())
                .allSatisfy(item -> assertThat(item.status()).isEqualTo(GateStatus.PASS));
    }
}
