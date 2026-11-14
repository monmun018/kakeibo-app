package kakeibo.contexts.ledger.transaction.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.ledger.transaction.domain.TransactionSource;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class JpaTransactionSourceRepositoryTest {
    private final TransactionJpaRepository transactions = mock(TransactionJpaRepository.class);
    private final TransactionSourceMetadataRepository sources =
            mock(TransactionSourceMetadataRepository.class);
    private final JpaTransactionSourceRepository repository =
            new JpaTransactionSourceRepository(transactions, sources);

    @Test
    void upsertMapsOnlyProvenanceFieldsToTheDedicatedSourceRow() {
        UUID transactionId = UUID.randomUUID();
        TransactionEntity transaction = new TransactionEntity();
        transaction.setId(transactionId);
        when(transactions.findById(transactionId)).thenReturn(Optional.of(transaction));
        when(sources.findByTransactionId(transactionId)).thenReturn(Optional.empty());
        TransactionSource source = source();

        assertThat(repository.upsert(transactionId, source)).isEqualTo(source);

        ArgumentCaptor<TransactionSourceMetadataEntity> captured =
                ArgumentCaptor.forClass(TransactionSourceMetadataEntity.class);
        verify(sources).save(captured.capture());
        assertThat(captured.getValue().getTransaction()).isSameAs(transaction);
        assertThat(captured.getValue().getSourceType()).isEqualTo("mail");
        assertThat(captured.getValue().getProvider()).isEqualTo("mercari");
        assertThat(captured.getValue().getDedupeKey()).isEqualTo("mail:1");
    }

    @Test
    void findMapsTheSourceRowWithoutExposingItsJpaRelationship() {
        UUID transactionId = UUID.randomUUID();
        TransactionSource expected = source();
        TransactionSourceMetadataEntity entity = new TransactionSourceMetadataEntity();
        entity.setSourceType(expected.sourceType());
        entity.setProvider(expected.provider());
        entity.setProviderAccountRef(expected.providerAccountRef());
        entity.setProviderTransactionId(expected.providerTransactionId());
        entity.setProviderPendingId(expected.providerPendingId());
        entity.setImportSessionId(expected.importSessionId());
        entity.setSourceFileHash(expected.sourceFileHash());
        entity.setSourceRowHash(expected.sourceRowHash());
        entity.setDedupeKey(expected.dedupeKey());
        entity.setRawPayloadJson(expected.rawPayloadJson());
        entity.setFirstSeenAt(expected.firstSeenAt());
        entity.setLastSeenAt(expected.lastSeenAt());
        when(sources.findByTransactionId(transactionId)).thenReturn(Optional.of(entity));

        assertThat(repository.find(transactionId)).contains(expected);
    }

    private static TransactionSource source() {
        OffsetDateTime now = OffsetDateTime.parse("2026-08-12T00:00:00Z");
        return new TransactionSource(
                "mail",
                "mercari",
                "account",
                "provider-1",
                null,
                UUID.randomUUID(),
                null,
                "row-hash",
                "mail:1",
                "{}",
                now,
                now);
    }
}
