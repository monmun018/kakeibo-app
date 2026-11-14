package kakeibo.contexts.identity.auth.infrastructure.persistence;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Spring Data access for refresh families, including their pessimistic lock query. */
public interface RefreshTokenFamilyJpaRepository
        extends JpaRepository<RefreshTokenFamilyEntity, UUID> {

    /** Acquires the exclusive family lock after its refresh-token lock has been obtained. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select f from RefreshTokenFamilyEntity f where f.id = :familyId")
    Optional<RefreshTokenFamilyEntity> findByIdForUpdate(@Param("familyId") UUID familyId);
}
