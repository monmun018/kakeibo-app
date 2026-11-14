package kakeibo.contexts.ledger.account.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Collections;
import java.util.UUID;
import kakeibo.contexts.ledger.account.application.AccountDeletionFacts;
import org.junit.jupiter.api.Test;

class JpaAccountDeletionFactsProviderTest {

    @Test
    void aggregatesDeletionFactsFromNativeQueries() {
        EntityManager em = mock(EntityManager.class);
        Query countsQuery = mock(Query.class);
        Query transferQuery = mock(Query.class);
        Query rulesQuery = mock(Query.class);
        Query csvQuery = mock(Query.class);
        Query revisionQuery = mock(Query.class);
        when(revisionQuery.getSingleResult()).thenReturn("state-revision");

        UUID userId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        UUID counterpartId = UUID.randomUUID();

        when(em.createNativeQuery(anyString()))
                .thenReturn(countsQuery, transferQuery, rulesQuery, csvQuery, revisionQuery);

        when(countsQuery.setParameter("userId", userId)).thenReturn(countsQuery);
        when(countsQuery.setParameter("accountId", accountId)).thenReturn(countsQuery);
        when(countsQuery.getSingleResult())
                .thenReturn(new Object[] {10L, 2L, Timestamp.from(Instant.parse("2026-09-05T12:00:00Z"))});

        when(transferQuery.setParameter("userId", userId)).thenReturn(transferQuery);
        when(transferQuery.setParameter("accountId", accountId)).thenReturn(transferQuery);
        Object[] transferRow =
                new Object[] {counterpartId, 2, new BigDecimal("200000"), 1, new BigDecimal("50000")};
        when(transferQuery.getResultList()).thenReturn(Collections.singletonList(transferRow));

        when(rulesQuery.setParameter("userId", userId)).thenReturn(rulesQuery);
        when(rulesQuery.setParameter("accountId", accountId)).thenReturn(rulesQuery);
        when(rulesQuery.getSingleResult()).thenReturn(1L);

        when(csvQuery.setParameter("userId", userId)).thenReturn(csvQuery);
        when(csvQuery.setParameter("accountId", accountId)).thenReturn(csvQuery);
        when(csvQuery.getSingleResult()).thenReturn(0L);

        JpaAccountDeletionFactsProvider provider = new JpaAccountDeletionFactsProvider(em);
        AccountDeletionFacts facts = provider.getFacts(userId, accountId);

        assertThat(facts.accountId()).isEqualTo(accountId);
        assertThat(facts.activeTransactionsCount()).isEqualTo(10L);
        assertThat(facts.softDeletedTransactionsCount()).isEqualTo(2L);
        assertThat(facts.transfersCount()).isEqualTo(3L);
        assertThat(facts.directTransactionsCount()).isEqualTo(7L);
        assertThat(facts.bankImportRulesCount()).isEqualTo(1L);
        assertThat(facts.csvImportSessionsCount()).isEqualTo(0L);
        assertThat(facts.counterpartTransfers()).hasSize(1);
        assertThat(facts.latestTransactionUpdatedAt()).isNotNull();

        AccountDeletionFacts.CounterpartTransferFact counterpartTransferFact =
                facts.counterpartTransfers().getFirst();
        assertThat(counterpartTransferFact.counterpartAccountId()).isEqualTo(counterpartId);
        assertThat(counterpartTransferFact.outgoingCount()).isEqualTo(2);
        assertThat(counterpartTransferFact.outgoingAmount()).isEqualByComparingTo("200000");
        assertThat(counterpartTransferFact.incomingCount()).isEqualTo(1);
        assertThat(counterpartTransferFact.incomingAmount()).isEqualByComparingTo("50000");
    }

    @Test
    void handlesEmptyAccountWithoutTransactionsOrRules() {
        EntityManager em = mock(EntityManager.class);
        Query countsQuery = mock(Query.class);
        Query transferQuery = mock(Query.class);
        Query rulesQuery = mock(Query.class);
        Query csvQuery = mock(Query.class);
        Query revisionQuery = mock(Query.class);
        when(revisionQuery.getSingleResult()).thenReturn("state-revision");

        UUID userId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();

        when(em.createNativeQuery(anyString()))
                .thenReturn(countsQuery, transferQuery, rulesQuery, csvQuery, revisionQuery);

        when(countsQuery.setParameter("userId", userId)).thenReturn(countsQuery);
        when(countsQuery.setParameter("accountId", accountId)).thenReturn(countsQuery);
        when(countsQuery.getSingleResult()).thenReturn(new Object[] {0L, 0L, null});

        when(transferQuery.setParameter("userId", userId)).thenReturn(transferQuery);
        when(transferQuery.setParameter("accountId", accountId)).thenReturn(transferQuery);
        when(transferQuery.getResultList()).thenReturn(Collections.emptyList());

        when(rulesQuery.setParameter("userId", userId)).thenReturn(rulesQuery);
        when(rulesQuery.setParameter("accountId", accountId)).thenReturn(rulesQuery);
        when(rulesQuery.getSingleResult()).thenReturn(0L);

        when(csvQuery.setParameter("userId", userId)).thenReturn(csvQuery);
        when(csvQuery.setParameter("accountId", accountId)).thenReturn(csvQuery);
        when(csvQuery.getSingleResult()).thenReturn(0L);

        JpaAccountDeletionFactsProvider provider = new JpaAccountDeletionFactsProvider(em);
        AccountDeletionFacts facts = provider.getFacts(userId, accountId);

        assertThat(facts.activeTransactionsCount()).isZero();
        assertThat(facts.softDeletedTransactionsCount()).isZero();
        assertThat(facts.transfersCount()).isZero();
        assertThat(facts.directTransactionsCount()).isZero();
        assertThat(facts.bankImportRulesCount()).isZero();
        assertThat(facts.csvImportSessionsCount()).isZero();
        assertThat(facts.counterpartTransfers()).isEmpty();
        assertThat(facts.latestTransactionUpdatedAt()).isNull();
    }
}
