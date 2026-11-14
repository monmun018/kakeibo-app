package kakeibo.contexts.identity.user.infrastructure.persistence;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** Spring Data access for the existing users table. */
public interface UserJpaRepository extends JpaRepository<UserEntity, UUID> {

    /** Finds a persisted user by exact normalized email. */
    Optional<UserEntity> findByEmail(String email);

    /** Finds a persisted user by its linked Google subject. */
    Optional<UserEntity> findByGoogleSubject(String googleSubject);
}
