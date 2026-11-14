package kakeibo.contexts.identity.user.application;

import java.util.UUID;

/**
 * In-transaction application event published immediately after a new user account is created
 * (via local registration or first-time Google login). Downstream bounded contexts subscribe
 * synchronously with {@code @EventListener} so initial user setup commits or rolls back atomically
 * with user creation.
 *
 * @param userId unique identifier of the newly created user
 * @param localeTag preferred locale tag supplied during registration or Google login
 */
public record UserRegisteredEvent(UUID userId, String localeTag) {}
