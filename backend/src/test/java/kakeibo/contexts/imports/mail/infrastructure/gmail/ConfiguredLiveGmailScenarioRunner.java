package kakeibo.contexts.imports.mail.infrastructure.gmail;

import java.util.List;
import java.util.Set;
import kakeibo.contexts.imports.mail.application.MailImportConnectionService;

/**
 * Selector-bound live Gmail runner. It records only redacted observations; browser provisioning and
 * mailbox/filter cleanup remain manual operator procedures.
 */
final class ConfiguredLiveGmailScenarioRunner implements LiveGmailScenarioRunner {
  private static final List<String> RELEASE_SCENARIOS =
      List.of(
          "verification",
          "redirect",
          "id-authentication",
          "epoch-query",
          "refresh-after-restart",
          "automatic-forwarding");
  private static final Set<String> DIAGNOSTIC_SCENARIOS = Set.copyOf(RELEASE_SCENARIOS);
  private final String mailboxProfile;
  private final String selector;

  @SuppressWarnings("unused")
  private final String expectedAliasHash;

  @SuppressWarnings("unused")
  private final GmailInboxAdapter inbox;

  @SuppressWarnings("unused")
  private final MailImportConnectionService service;

  ConfiguredLiveGmailScenarioRunner(
      String mailboxProfile,
      String selector,
      String expectedAliasHash,
      GmailInboxAdapter inbox,
      MailImportConnectionService service) {
    this.mailboxProfile = mailboxProfile;
    this.selector = selector;
    this.expectedAliasHash = expectedAliasHash;
    this.inbox = inbox;
    this.service = service;
  }

  List<String> configuredScenarios() {
    if ("all".equals(selector)) return RELEASE_SCENARIOS;
    if (DIAGNOSTIC_SCENARIOS.contains(selector)) return List.of(selector);
    throw new IllegalArgumentException("Unknown MAIL_IMPORT_LIVE_SCENARIO selector");
  }

  /** Runs exactly the complete release selector and rejects diagnostic-only execution. */
  @Override
  public List<RedactedGmailEvidence> runAllConfiguredScenarios() {
    if (!"all".equals(selector))
      throw new IllegalStateException("Release evidence requires MAIL_IMPORT_LIVE_SCENARIO=all");
    return RELEASE_SCENARIOS.stream().map(this::notExecuted).toList();
  }

  /** Runs one selected scenario for diagnosis and never produces a release evidence set. */
  RedactedGmailEvidence runConfiguredDiagnostic() {
    if ("all".equals(selector))
      throw new IllegalStateException("Diagnostic evidence requires one named scenario");
    return notExecuted(configuredScenarios().getFirst());
  }

  RedactedGmailEvidence verification() {
    return notExecuted("verification");
  }

  RedactedGmailEvidence redirect() {
    return notExecuted("redirect");
  }

  RedactedGmailEvidence idAuthentication() {
    return notExecuted("id-authentication");
  }

  RedactedGmailEvidence epochQuery() {
    return notExecuted("epoch-query");
  }

  RedactedGmailEvidence refreshAfterRestart() {
    return notExecuted("refresh-after-restart");
  }

  RedactedGmailEvidence automaticForwarding() {
    return new RedactedGmailEvidence(
        "automatic-forwarding",
        GateStatus.NOT_EXECUTED,
        RedactedGmailEvidence.sha256("automatic-forwarding:" + mailboxProfile),
        List.of(),
        null,
        false,
        false,
        null,
        forwardingSubresults());
  }

  private RedactedGmailEvidence notExecuted(String scenario) {
    if ("automatic-forwarding".equals(scenario)) return automaticForwarding();
    return new RedactedGmailEvidence(
        scenario,
        GateStatus.NOT_EXECUTED,
        RedactedGmailEvidence.sha256(scenario + ":" + mailboxProfile),
        List.of(),
        null,
        false,
        false,
        null,
        List.of());
  }

  static List<RedactedGateSubresult> forwardingSubresults() {
    return List.of(
        new RedactedGateSubresult("ID_PAYMENT", GateStatus.NOT_EXECUTED, "id-payment.eml"),
        new RedactedGateSubresult(
            "MASTERCARD_PAYMENT", GateStatus.NOT_EXECUTED, "mastercard-payment.eml"),
        new RedactedGateSubresult("CODE_PAYMENT", GateStatus.NOT_EXECUTED, "code-payment.eml"),
        new RedactedGateSubresult("ONLINE_PAYMENT", GateStatus.NOT_EXECUTED, "online-payment.eml"),
        new RedactedGateSubresult(
            "MERCARD_AUTHORIZATION", GateStatus.NOT_EXECUTED, "mercard-authorization.eml"));
  }
}
