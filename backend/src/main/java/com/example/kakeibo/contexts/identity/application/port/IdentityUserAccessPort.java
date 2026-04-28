package com.example.kakeibo.contexts.identity.application.port;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;

public interface IdentityUserAccessPort {

    Optional<IdentityUser> findByEmail(String email);

    Optional<IdentityUser> findByGoogleSubject(String googleSubject);

    Optional<IdentityUser> findById(UUID userId);

    IdentityUser save(IdentityUser user);

    long countUsers();

    record IdentityUser(
            UUID id,
            String email,
            String name,
            String passwordHash,
            String googleSubject,
            String role,
            String baseCurrency,
            OffsetDateTime createdAt,
            OffsetDateTime updatedAt) {
    }
}
