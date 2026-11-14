package kakeibo.contexts.imports.mail.infrastructure.gmail;

import java.util.List;

/** Runs the externally authorized Gmail scenarios without exposing Gmail payload values. */
interface LiveGmailScenarioRunner {
    /** Runs the fixed release scenario set after the caller has selected {@code all}. */
    List<RedactedGmailEvidence> runAllConfiguredScenarios();
}
