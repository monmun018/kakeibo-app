package kakeibo.contexts.imports.statement.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.imports.statement.application.StatementImportSessionRepository.NewSession;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

class JpaStatementImportSessionRepositoryTest {

    private static final UUID USER_ID = UUID.fromString("00000000-0000-7000-8000-000000000001");
    private static final UUID SESSION_ID = UUID.fromString("00000000-0000-7000-8000-000000000002");
    private static final UUID ACCOUNT_ID = UUID.fromString("00000000-0000-7000-8000-000000000003");

    @Test
    void activeLookupRequiresBothOwnerAndExpiryCutoff() {
        TransactionImportSessionJpaRepository sessions =
                mock(TransactionImportSessionJpaRepository.class);
        StatementImportMapper mapper = new StatementImportMapper(new ObjectMapper());
        TransactionImportSessionEntity entity = entity(mapper);
        OffsetDateTime cutoff = OffsetDateTime.parse("2026-08-12T00:00:00Z");
        when(sessions.findByIdAndUserIdAndExpiresAtAfter(SESSION_ID, USER_ID, cutoff))
                .thenReturn(Optional.of(entity));
        JpaStatementImportSessionRepository repository =
                new JpaStatementImportSessionRepository(sessions, mapper);

        var found = repository.findActive(SESSION_ID, USER_ID, cutoff);

        assertThat(found).isPresent().get().extracting(session -> session.id()).isEqualTo(SESSION_ID);
        verify(sessions).findByIdAndUserIdAndExpiresAtAfter(SESSION_ID, USER_ID, cutoff);
    }

    @Test
    void accountAssignmentLoadsByOwnerAndPersistsTheSelectedAccount() {
        TransactionImportSessionJpaRepository sessions =
                mock(TransactionImportSessionJpaRepository.class);
        StatementImportMapper mapper = new StatementImportMapper(new ObjectMapper());
        TransactionImportSessionEntity entity = entity(mapper);
        when(sessions.findByIdAndUserId(SESSION_ID, USER_ID)).thenReturn(Optional.of(entity));
        JpaStatementImportSessionRepository repository =
                new JpaStatementImportSessionRepository(sessions, mapper);

        repository.assignAccount(SESSION_ID, USER_ID, ACCOUNT_ID);

        assertThat(entity.getAccountId()).isEqualTo(ACCOUNT_ID);
        verify(sessions).findByIdAndUserId(SESSION_ID, USER_ID);
        verify(sessions).save(entity);
    }

    private TransactionImportSessionEntity entity(StatementImportMapper mapper) {
        TransactionImportSessionEntity entity =
                mapper.newEntity(
                        new NewSession(
                                USER_ID, "SUICA", StatementImportMapperTest.preview(), new byte[] {1, 2, 3}));
        entity.setId(SESSION_ID);
        return entity;
    }
}
