package kakeibo.contexts.imports.mail.infrastructure.gmail;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.core.env.StandardEnvironment;

/** Separately authorized, single-scenario diagnostic gate that cannot write release evidence. */
@Tag("live-gmail")
class LiveGmailDiagnosticTest {

  @Test
  void recordsOnlyTheSelectedDiagnosticScenario() {
    Assumptions.assumeTrue(
        !"all".equals(System.getenv("MAIL_IMPORT_LIVE_SCENARIO")),
        "diagnostic runs require exactly one named MAIL_IMPORT_LIVE_SCENARIO");

    RedactedGmailEvidence evidence =
        LiveGmailScenarioRunnerFactory.create(new StandardEnvironment(), null, null)
            .runConfiguredDiagnostic();

    assertThat(evidence.status()).isEqualTo(GateStatus.PASS);
  }
}
