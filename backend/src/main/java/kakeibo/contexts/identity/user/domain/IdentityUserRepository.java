package kakeibo.contexts.identity.user.domain;

import java.util.Optional;
import java.util.UUID;

/** Internal aggregate repository used by Identity write workflows. */
public interface IdentityUserRepository {

    /** Finds the Identity aggregate whose normalized email exactly matches the supplied value. */
    Optional<IdentityUser> findByEmail(String email);

    /** Finds the Identity aggregate linked to the supplied Google subject. */
    Optional<IdentityUser> findByGoogleSubject(String googleSubject);

    /** Finds the Identity aggregate by its stable user identifier. */
    Optional<IdentityUser> findById(UUID userId);

    /** Locks the Identity user row by ID to serialize credential updates and session issuance. */
    default Optional<IdentityUser> lockById(UUID userId) {
        return findById(userId);
    }

    /** Locks the Identity user row by normalized email to serialize login against credential changes. */
    default Optional<IdentityUser> lockByEmail(String email) {
        return findByEmail(email);
    }

    /**
     * Persists the complete aggregate state and returns the stored representation, including any
     * generated identifier. A unique-email conflict is reported as {@link
     * DuplicateIdentityEmailException}.
     */
    IdentityUser save(IdentityUser user);

    /** Counts persisted Identity users for the database-backed health probe. */
    long countUsers();
}
