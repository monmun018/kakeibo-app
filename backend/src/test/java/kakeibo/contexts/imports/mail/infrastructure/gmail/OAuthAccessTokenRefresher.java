package kakeibo.contexts.imports.mail.infrastructure.gmail;

/**
 * Refreshes a configured OAuth credential and returns its short-lived access token for inspection.
 */
@FunctionalInterface
interface OAuthAccessTokenRefresher {

    /** Returns a newly refreshed token that callers must not retain, log, or include in evidence. */
    String refreshAccessToken();
}
