package kakeibo.contexts.imports.mail.infrastructure.gmail;

import static org.assertj.core.api.Assertions.assertThat;

import kakeibo.contexts.imports.mail.application.MailImportConnectionService;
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
  @Autowired private MailImportConnectionService service;

  @Test
  void recordsOnlyTheSelectedDiagnosticScenario() {
    Assumptions.assumeTrue(
        !"all".equals(System.getenv("MAIL_IMPORT_LIVE_SCENARIO")),
        "diagnostic runs require exactly one named MAIL_IMPORT_LIVE_SCENARIO");

    RedactedGmailEvidence evidence =
        LiveGmailScenarioRunnerFactory.create(
                new StandardEnvironment(), inbox, service, java.time.Clock.systemUTC())
            .runConfiguredDiagnostic();

    assertThat(evidence.status()).isEqualTo(GateStatus.PASS);
  }
}
