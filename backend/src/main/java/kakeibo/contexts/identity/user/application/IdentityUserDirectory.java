package kakeibo.contexts.identity.user.application;

import java.util.Optional;
import java.util.UUID;

/** Read-only Identity user lookup exposed to callers in other bounded contexts. */
public interface IdentityUserDirectory {

    /**
     * Finds the credential-free user attributes that other bounded contexts are allowed to consume.
     */
    Optional<IdentityUserView> findUserById(UUID userId);

    /** Minimal cross-context user view without credentials or persistence representation. */
    record IdentityUserView(UUID id, String baseCurrency) {}
}
