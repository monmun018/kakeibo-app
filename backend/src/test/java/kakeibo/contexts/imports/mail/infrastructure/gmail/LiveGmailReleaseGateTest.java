package kakeibo.contexts.imports.mail.infrastructure.gmail;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.core.env.StandardEnvironment;

/** Separately authorized release gate that fails closed until all external observations pass. */
@Tag("live-gmail")
class LiveGmailReleaseGateTest {

  @Test
  void recordsRedactedReleaseEvidenceOnlyForTheCompletePassingScenarioSet() {
    List<RedactedGmailEvidence> evidence =
        LiveGmailScenarioRunnerFactory.create(new StandardEnvironment(), null, null)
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
            "MERCARD_AUTHORIZATION");
    assertThat(
            evidence.stream()
                .filter(item -> item.scenario().equals("automatic-forwarding"))
                .findFirst()
                .orElseThrow()
                .subresults())
        .allSatisfy(item -> assertThat(item.status()).isEqualTo(GateStatus.PASS));
  }
}
