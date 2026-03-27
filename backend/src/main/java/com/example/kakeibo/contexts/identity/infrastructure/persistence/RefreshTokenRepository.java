package com.example.kakeibo.contexts.identity.infrastructure.persistence;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RefreshTokenRepository extends JpaRepository<RefreshTokenEntity, UUID> {

    Optional<RefreshTokenEntity> findByToken(String token);

    @Modifying
    @Query("update RefreshTokenEntity t set t.revoked = true where t.user.id = :userId or t.expiresAt < :now")
    int revokeByUserOrExpired(@Param("userId") UUID userId, @Param("now") OffsetDateTime now);
}
