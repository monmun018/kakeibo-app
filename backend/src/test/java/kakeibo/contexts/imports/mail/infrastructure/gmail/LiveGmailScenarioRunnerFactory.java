package kakeibo.contexts.imports.mail.infrastructure.gmail;

import kakeibo.contexts.imports.mail.application.MailImportConnectionService;
import org.junit.jupiter.api.Assumptions;
import org.springframework.core.env.Environment;

/** Creates a live-gate runner only for an explicitly authorized, dedicated mailbox profile. */
final class LiveGmailScenarioRunnerFactory {
  private LiveGmailScenarioRunnerFactory() {}

  /**
   * Skips the tagged test unless its opt-in flag, dedicated mailbox profile, and selector are all
   * supplied by the operator.
   */
  static ConfiguredLiveGmailScenarioRunner create(
      Environment environment, GmailInboxAdapter inbox, MailImportConnectionService service) {
    Assumptions.assumeTrue(
        "true".equals(environment.getProperty("MAIL_IMPORT_LIVE_GATE")),
        "MAIL_IMPORT_LIVE_GATE=true is required for a live Gmail gate");
    String profile = environment.getProperty("MAIL_IMPORT_LIVE_MAILBOX_PROFILE");
    Assumptions.assumeTrue(
        profile != null && !profile.isBlank(),
        "MAIL_IMPORT_LIVE_MAILBOX_PROFILE is required for a live Gmail gate");
    String selector = environment.getProperty("MAIL_IMPORT_LIVE_SCENARIO");
    Assumptions.assumeTrue(
        selector != null && !selector.isBlank(),
        "MAIL_IMPORT_LIVE_SCENARIO is required for a live Gmail gate");
    return new ConfiguredLiveGmailScenarioRunner(
        profile,
        selector,
        environment.getProperty("MAIL_IMPORT_LIVE_EXPECTED_ALIAS_HASH"),
        inbox,
        service);
  }
}
