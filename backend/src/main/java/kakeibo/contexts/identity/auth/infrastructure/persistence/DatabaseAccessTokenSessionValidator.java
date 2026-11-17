package kakeibo.contexts.identity.auth.infrastructure.persistence;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.Set;
import java.util.UUID;
import kakeibo.platform.security.AccessTokenSessionValidator;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Authoritative PostgreSQL checker enforcing session revocation and expiry on every access JWT. */
@Component
public class DatabaseAccessTokenSessionValidator implements AccessTokenSessionValidator {

    private final RefreshTokenFamilyJpaRepository familyRepository;

    /** Creates the validator backed by {@link RefreshTokenFamilyJpaRepository}. */
    public DatabaseAccessTokenSessionValidator(RefreshTokenFamilyJpaRepository familyRepository) {
        this.familyRepository = familyRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public boolean isSessionActive(UUID userId, UUID familyId, Instant now) {
        if (userId == null || familyId == null || now == null) {
            return false;
        }
        return familyRepository.isFamilyActive(
                userId, familyId, OffsetDateTime.ofInstant(now, ZoneOffset.UTC));
    }

    @Override
    @Transactional(readOnly = true)
    public Set<UUID> findActiveFamilies(Collection<UUID> familyIds, Instant now) {
        if (familyIds == null || familyIds.isEmpty() || now == null) {
            return Set.of();
        }
        return Set.copyOf(
                familyRepository.findActiveFamilyIds(
                        familyIds, OffsetDateTime.ofInstant(now, ZoneOffset.UTC)));
    }
}
