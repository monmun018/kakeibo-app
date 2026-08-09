package kakeibo.contexts.imports.mail.infrastructure.gmail;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.opentest4j.TestAbortedException;
import org.springframework.mock.env.MockEnvironment;

class LiveGmailScenarioRunnerFactoryTest {

  @Test
  void skipsWhenTheOperatorHasNotExplicitlyEnabledTheGate() {
    MockEnvironment environment =
        new MockEnvironment()
            .withProperty("MAIL_IMPORT_LIVE_MAILBOX_PROFILE", "dedicated-test-mailbox")
            .withProperty("MAIL_IMPORT_LIVE_SCENARIO", "all");

    assertThatThrownBy(() -> LiveGmailScenarioRunnerFactory.create(environment, null, null))
        .isInstanceOf(TestAbortedException.class);
  }

  @Test
  void skipsWhenTheDedicatedMailboxProfileIsMissing() {
    MockEnvironment environment =
        enabledEnvironment().withProperty("MAIL_IMPORT_LIVE_SCENARIO", "all");

    assertThatThrownBy(() -> LiveGmailScenarioRunnerFactory.create(environment, null, null))
        .isInstanceOf(TestAbortedException.class);
  }

  @Test
  void mapsTheReleaseSelectorToTheSixRequiredScenariosInOrder() {
    ConfiguredLiveGmailScenarioRunner runner =
        LiveGmailScenarioRunnerFactory.create(
            enabledEnvironment()
                .withProperty("MAIL_IMPORT_LIVE_MAILBOX_PROFILE", "dedicated-test-mailbox")
                .withProperty("MAIL_IMPORT_LIVE_SCENARIO", "all"),
            null,
            null);

    assertThat(runner.configuredScenarios())
        .containsExactly(
            "verification",
            "redirect",
            "id-authentication",
            "epoch-query",
            "refresh-after-restart",
            "automatic-forwarding");
  }

  @Test
  void mapsAutomaticForwardingToAllFiveNamedFixtures() {
    assertThat(ConfiguredLiveGmailScenarioRunner.forwardingSubresults())
        .extracting(RedactedGateSubresult::name, RedactedGateSubresult::fixture)
        .containsExactly(
            org.assertj.core.groups.Tuple.tuple("ID_PAYMENT", "id-payment.eml"),
            org.assertj.core.groups.Tuple.tuple("MASTERCARD_PAYMENT", "mastercard-payment.eml"),
            org.assertj.core.groups.Tuple.tuple("CODE_PAYMENT", "code-payment.eml"),
            org.assertj.core.groups.Tuple.tuple("ONLINE_PAYMENT", "online-payment.eml"),
            org.assertj.core.groups.Tuple.tuple(
                "MERCARD_AUTHORIZATION", "mercard-authorization.eml"));
  }

  @Test
  void releaseEvidenceCannotTreatAnUnexecutedScenarioAsPassed() {
    ConfiguredLiveGmailScenarioRunner runner =
        LiveGmailScenarioRunnerFactory.create(
            enabledEnvironment()
                .withProperty("MAIL_IMPORT_LIVE_MAILBOX_PROFILE", "dedicated-test-mailbox")
                .withProperty("MAIL_IMPORT_LIVE_SCENARIO", "all"),
            null,
            null);

    assertThat(runner.runAllConfiguredScenarios())
        .extracting(RedactedGmailEvidence::status)
        .containsOnly(GateStatus.NOT_EXECUTED)
        .doesNotContain(GateStatus.PASS);
  }

  @Test
  void rejectsReleaseExecutionForASelectedDiagnosticScenario() {
    ConfiguredLiveGmailScenarioRunner runner =
        LiveGmailScenarioRunnerFactory.create(
            enabledEnvironment()
                .withProperty("MAIL_IMPORT_LIVE_MAILBOX_PROFILE", "dedicated-test-mailbox")
                .withProperty("MAIL_IMPORT_LIVE_SCENARIO", "verification"),
            null,
            null);

    assertThatThrownBy(runner::runAllConfiguredScenarios)
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("MAIL_IMPORT_LIVE_SCENARIO=all");
  }

  private MockEnvironment enabledEnvironment() {
    return new MockEnvironment().withProperty("MAIL_IMPORT_LIVE_GATE", "true");
  }
}
