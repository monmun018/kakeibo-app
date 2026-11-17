package kakeibo.contexts.identity.user.infrastructure.persistence;

import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.identity.user.application.IdentityUserDirectory;
import kakeibo.contexts.identity.user.application.IdentityUserDirectory.IdentityUserView;
import kakeibo.contexts.identity.user.domain.DuplicateIdentityEmailException;
import kakeibo.contexts.identity.user.domain.IdentityUser;
import kakeibo.contexts.identity.user.domain.IdentityUserRepository;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;

/** Maps the Identity user aggregate to the existing users table. */
@Component
public class JpaIdentityUserRepository implements IdentityUserRepository, IdentityUserDirectory {

    private final UserJpaRepository users;

    /** Creates the aggregate and directory adapter over the existing users table. */
    public JpaIdentityUserRepository(UserJpaRepository users) {
        this.users = users;
    }

    @Override
    public Optional<IdentityUser> findByEmail(String email) {
        return users.findByEmail(email).map(this::toIdentityUser);
    }

    @Override
    public Optional<IdentityUser> findByGoogleSubject(String googleSubject) {
        return users.findByGoogleSubject(googleSubject).map(this::toIdentityUser);
    }

    @Override
    public Optional<IdentityUser> findById(UUID userId) {
        return users.findById(userId).map(this::toIdentityUser);
    }

    @Override
    public Optional<IdentityUser> lockById(UUID userId) {
        return users.findByIdForUpdate(userId).map(this::toIdentityUser);
    }

    @Override
    public Optional<IdentityUser> lockByEmail(String email) {
        return users.findByEmailForUpdate(email).map(this::toIdentityUser);
    }

    /** Maps only the identifier and base currency allowed by the cross-context directory contract. */
    @Override
    public Optional<IdentityUserView> findUserById(UUID userId) {
        return users
                .findById(userId)
                .map(user -> new IdentityUserView(user.getId(), user.getBaseCurrency()));
    }

    /** Persists aggregate state while translating only the users-email uniqueness constraint. */
    @Override
    public IdentityUser save(IdentityUser user) {
        UserEntity entity =
                user.id() != null ? users.findById(user.id()).orElseGet(UserEntity::new) : new UserEntity();
        entity.setEmail(user.email());
        entity.setName(user.name());
        entity.setPasswordHash(user.passwordHash());
        entity.setGoogleSubject(user.googleSubject());
        entity.setRole(user.role());
        if (user.baseCurrency() != null && !user.baseCurrency().isBlank()) {
            entity.setBaseCurrency(user.baseCurrency());
        }
        entity.setCreatedAt(user.createdAt());
        entity.setUpdatedAt(user.updatedAt());
        try {
            return toIdentityUser(users.saveAndFlush(entity));
        } catch (DataIntegrityViolationException exception) {
            if (hasConstraint(exception, "users_email_key")) {
                throw new DuplicateIdentityEmailException();
            }
            throw exception;
        }
    }

    @Override
    public long countUsers() {
        return users.count();
    }

    /**
     * Identifies the database constraint that must become Identity's stable duplicate-email error.
     */
    private boolean hasConstraint(Throwable failure, String expectedConstraint) {
        Throwable current = failure;
        while (current != null) {
            if (current instanceof ConstraintViolationException constraintViolation
                    && expectedConstraint.equals(constraintViolation.getConstraintName())) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }

    /** Maps the persistence entity to the complete Identity aggregate without JPA leakage. */
    private IdentityUser toIdentityUser(UserEntity entity) {
        return new IdentityUser(
                entity.getId(),
                entity.getEmail(),
                entity.getName(),
                entity.getPasswordHash(),
                entity.getGoogleSubject(),
                entity.getRole(),
                entity.getBaseCurrency(),
                entity.getCreatedAt(),
                entity.getUpdatedAt());
    }
}
