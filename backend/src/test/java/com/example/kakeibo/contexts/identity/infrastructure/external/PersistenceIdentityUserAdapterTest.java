package com.example.kakeibo.contexts.identity.infrastructure.external;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.example.kakeibo.contexts.identity.application.port.DuplicateIdentityEmailException;
import com.example.kakeibo.contexts.identity.application.port.IdentityUserAccessPort.IdentityUser;
import com.example.kakeibo.contexts.identity.infrastructure.persistence.UserRepository;
import java.time.OffsetDateTime;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

class PersistenceIdentityUserAdapterTest {

    private final UserRepository userRepository = mock(UserRepository.class);
    private final PersistenceIdentityUserAdapter adapter = new PersistenceIdentityUserAdapter(userRepository);

    @Test
    void translatesOnlyTheUsersEmailUniqueConstraint() {
        ConstraintViolationException constraint = mock(ConstraintViolationException.class);
        when(constraint.getConstraintName()).thenReturn("users_email_key");
        when(userRepository.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("duplicate", constraint));

        assertThatThrownBy(() -> adapter.save(newUser()))
                .isExactlyInstanceOf(DuplicateIdentityEmailException.class);
    }

    @Test
    void preservesUnrelatedIntegrityFailures() {
        ConstraintViolationException constraint = mock(ConstraintViolationException.class);
        when(constraint.getConstraintName()).thenReturn("idx_users_google_subject_unique");
        DataIntegrityViolationException failure = new DataIntegrityViolationException("duplicate", constraint);
        when(userRepository.saveAndFlush(any())).thenThrow(failure);

        assertThatThrownBy(() -> adapter.save(newUser())).isSameAs(failure);
    }

    private IdentityUser newUser() {
        OffsetDateTime now = OffsetDateTime.now();
        return new IdentityUser(null, "user@example.com", "User", "hash", null, "USER", "VND", now, now);
    }
}
