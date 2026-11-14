package kakeibo.contexts.identity.user.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.identity.user.application.IdentityUserDirectory.IdentityUserView;
import kakeibo.contexts.identity.user.domain.DuplicateIdentityEmailException;
import kakeibo.contexts.identity.user.domain.IdentityUser;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

class JpaIdentityUserRepositoryTest {

    private final UserJpaRepository userJpaRepository = mock(UserJpaRepository.class);
    private final JpaIdentityUserRepository repository =
            new JpaIdentityUserRepository(userJpaRepository);

    @Test
    void findUserByIdMapsOnlyTheCrossContextIdentityAndCurrencyView() {
        UUID userId = UUID.randomUUID();
        UserEntity entity = new UserEntity();
        entity.setId(userId);
        entity.setEmail("private@example.com");
        entity.setPasswordHash("credential-hash");
        entity.setGoogleSubject("private-google-subject");
        entity.setBaseCurrency("JPY");
        when(userJpaRepository.findById(userId)).thenReturn(Optional.of(entity));

        Optional<IdentityUserView> result = repository.findUserById(userId);

        assertThat(result).contains(new IdentityUserView(userId, "JPY"));
    }

    @Test
    void translatesOnlyTheUsersEmailUniqueConstraint() {
        ConstraintViolationException constraint = mock(ConstraintViolationException.class);
        when(constraint.getConstraintName()).thenReturn("users_email_key");
        when(userJpaRepository.saveAndFlush(any()))
                .thenThrow(new DataIntegrityViolationException("duplicate", constraint));

        assertThatThrownBy(() -> repository.save(newUser()))
                .isExactlyInstanceOf(DuplicateIdentityEmailException.class);
    }

    @Test
    void preservesUnrelatedIntegrityFailures() {
        ConstraintViolationException constraint = mock(ConstraintViolationException.class);
        when(constraint.getConstraintName()).thenReturn("idx_users_google_subject_unique");
        DataIntegrityViolationException failure =
                new DataIntegrityViolationException("duplicate", constraint);
        when(userJpaRepository.saveAndFlush(any())).thenThrow(failure);

        assertThatThrownBy(() -> repository.save(newUser())).isSameAs(failure);
    }

    private IdentityUser newUser() {
        OffsetDateTime now = OffsetDateTime.now();
        return new IdentityUser(
                null, "user@example.com", "User", "hash", null, "USER", "VND", now, now);
    }
}
