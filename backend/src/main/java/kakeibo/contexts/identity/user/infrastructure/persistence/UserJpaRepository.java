package kakeibo.contexts.identity.user.infrastructure.persistence;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Spring Data access for the existing users table. */
public interface UserJpaRepository extends JpaRepository<UserEntity, UUID> {

    /** Finds a persisted user by exact normalized email. */
    Optional<UserEntity> findByEmail(String email);

    /** Finds a persisted user by its linked Google subject. */
    Optional<UserEntity> findByGoogleSubject(String googleSubject);

    /** Locks the user row to serialize credential updates and concurrent session issuance. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from UserEntity u where u.id = :userId")
    Optional<UserEntity> findByIdForUpdate(@Param("userId") UUID userId);

    /** Locks the user row by email to serialize password verification against password changes. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from UserEntity u where u.email = :email")
    Optional<UserEntity> findByEmailForUpdate(@Param("email") String email);
}
