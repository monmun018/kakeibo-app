package com.example.kakeibo.contexts.identity.application.port;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;

public interface IdentityUserAccessPort {

    Optional<IdentityUser> findByEmail(String email);

    Optional<IdentityUser> findById(UUID userId);

    IdentityUser save(IdentityUser user);

    long countUsers();

    record IdentityUser(
            UUID id,
            String email,
            String name,
            String passwordHash,
            String role,
            OffsetDateTime createdAt,
            OffsetDateTime updatedAt) {
    }
}
