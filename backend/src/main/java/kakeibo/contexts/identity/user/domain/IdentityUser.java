package kakeibo.contexts.identity.user.domain;

import java.time.OffsetDateTime;
import java.util.UUID;

/** Identity's shared user aggregate state, independent of persistence representation. */
public record IdentityUser(
    UUID id,
    String email,
    String name,
    String passwordHash,
    String googleSubject,
    String role,
    String baseCurrency,
    OffsetDateTime createdAt,
    OffsetDateTime updatedAt) {}
