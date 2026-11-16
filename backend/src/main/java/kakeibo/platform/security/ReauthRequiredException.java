package kakeibo.platform.security;

import java.util.List;

/** Raised before any side effect when a sensitive operation lacks a valid step-up re-authentication proof. */
public class ReauthRequiredException extends RuntimeException {

    private final ReauthAction action;
    private final String target;
    private final List<String> allowedMethods;
    private final String emailHint;
    private final String reason;

    /** Creates a {@code REAUTH_REQUIRED} failure carrying the step-up prompt metadata. */
    public ReauthRequiredException(
            ReauthAction action,
            String target,
            List<String> allowedMethods,
            String emailHint,
            String reason) {
        super("Re-authentication required for " + action.name());
        this.action = action;
        this.target = target;
        this.allowedMethods = List.copyOf(allowedMethods);
        this.emailHint = emailHint;
        this.reason = reason;
    }

    public ReauthAction action() {
        return action;
    }

    public String target() {
        return target;
    }

    public List<String> allowedMethods() {
        return allowedMethods;
    }

    public String emailHint() {
        return emailHint;
    }

    public String reason() {
        return reason;
    }
}
