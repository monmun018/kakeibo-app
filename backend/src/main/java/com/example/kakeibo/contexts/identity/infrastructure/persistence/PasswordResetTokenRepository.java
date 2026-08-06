package com.example.kakeibo.contexts.identity.infrastructure.persistence;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PasswordResetTokenRepository
    extends JpaRepository<PasswordResetTokenEntity, UUID> {
  Optional<PasswordResetTokenEntity> findByToken(String token);

  @Modifying
  @Query(
      "update PasswordResetTokenEntity t set t.used = true where t.user.id = :userId or t.expiresAt < :now")
  int expireOld(@Param("userId") UUID userId, @Param("now") OffsetDateTime now);
}
