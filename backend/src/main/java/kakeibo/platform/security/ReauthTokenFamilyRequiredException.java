package kakeibo.platform.security;

/** Raised when a legacy access JWT without {@code familyId} attempts a sensitive operation during rollout transition. */
public class ReauthTokenFamilyRequiredException extends RuntimeException {

    /** Creates an exception signaling the client/BFF must refresh to obtain a family-bound access JWT. */
    public ReauthTokenFamilyRequiredException() {
        super("Session token refresh required before performing sensitive operation");
    }
}
