package kakeibo.contexts.identity.profile.application;

import java.time.OffsetDateTime;
import java.util.UUID;
import kakeibo.contexts.identity.user.domain.IdentityUser;

/** Persistence-neutral profile representation returned by profile commands and queries. */
public record UserProfileResult(
        UUID id,
        String email,
        String name,
        boolean googleLinked,
        boolean hasPassword,
        String baseCurrency,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt) {

    /** Maps the Identity aggregate to profile flags and defaults a missing currency to VND. */
    static UserProfileResult from(IdentityUser user) {
        String baseCurrency = user.baseCurrency();
        if (baseCurrency == null || baseCurrency.isBlank()) {
            baseCurrency = "VND";
        }
        return new UserProfileResult(
                user.id(),
                user.email(),
                user.name(),
                user.googleSubject() != null && !user.googleSubject().isBlank(),
                user.passwordHash() != null && !user.passwordHash().isBlank(),
                baseCurrency,
                user.createdAt(),
                user.updatedAt());
    }
}
