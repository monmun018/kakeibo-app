package kakeibo.contexts.ledger.transaction.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import kakeibo.contexts.ledger.transaction.domain.TransactionSource;
import kakeibo.contexts.ledger.transaction.domain.TransactionType;
import kakeibo.sharedkernel.domain.Currency;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class TransactionQueryServiceTest {
    @Mock private TransactionQueryRepository transactions;
    @InjectMocks private TransactionQueryService queries;

    @Test
    void listDelegatesTheCompleteFilterToTheProjectionRepository() {
        UUID userId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        UUID categoryId = UUID.randomUUID();
        LocalDate from = LocalDate.of(2026, 7, 1);
        LocalDate to = LocalDate.of(2026, 7, 31);
        ListTransactionsQuery query =
                new ListTransactionsQuery(
                        userId, from, to, accountId, categoryId, TransactionType.EXPENSE, "coffee", 0, 20);

        when(transactions.search(
                        userId, from, to, accountId, categoryId, TransactionType.EXPENSE, "coffee", 0, 20))
                .thenReturn(new TransactionQueryRepository.ReadPage(List.of(), 0, 20, 0));

        queries.list(query);

        verify(transactions)
                .search(userId, from, to, accountId, categoryId, TransactionType.EXPENSE, "coffee", 0, 20);
    }

    @Test
    void listMapsDirectRowsWithoutReconstructingAWriteAggregate() {
        UUID userId = UUID.randomUUID();
        UUID transactionId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        LocalDate date = LocalDate.of(2026, 8, 12);
        OffsetDateTime now = OffsetDateTime.parse("2026-08-12T00:00:00Z");
        when(transactions.search(
                        userId,
                        LocalDate.of(1970, 1, 1),
                        LocalDate.now().plusYears(100),
                        null,
                        null,
                        null,
                        null,
                        0,
                        20))
                .thenReturn(
                        new TransactionQueryRepository.ReadPage(
                                List.of(
                                        new TransactionQueryRepository.ReadTransactionRow(
                                                transactionId,
                                                userId,
                                                accountId,
                                                null,
                                                null,
                                                TransactionType.INCOME,
                                                new BigDecimal("25"),
                                                Currency.USD,
                                                date,
                                                "Client",
                                                "Invoice",
                                                "posted",
                                                now,
                                                now)),
                                0,
                                20,
                                1));

        PageResult<TransactionReadItem> page =
                queries.list(new ListTransactionsQuery(userId, null, null, null, null, null, null, 0, 20));

        assertThat(page.items())
                .singleElement()
                .satisfies(
                        item -> {
                            assertThat(item.transactionId()).isEqualTo(transactionId);
                            assertThat(item.type()).isEqualTo(TransactionType.INCOME);
                            assertThat(item.amount()).isEqualByComparingTo("25");
                        });
    }

    @Test
    void sourceQueriesDelegateToTransactionQueryRepository() {
        UUID userId = UUID.randomUUID();
        UUID txId = UUID.randomUUID();
        TransactionSource expectedSource =
                new TransactionSource((short) 101, "doc-123", (short) 2);
        when(transactions.findOwnedSource(userId, txId)).thenReturn(Optional.of(expectedSource));
        when(transactions.findTransactionIdBySourceDocumentRef("doc-123"))
                .thenReturn(Optional.of(txId));
        when(transactions.findReferencedSourceDocumentRefs(userId)).thenReturn(Set.of("doc-123"));

        assertThat(queries.findOwnedSource(userId, txId)).contains(expectedSource);
        assertThat(queries.findTransactionIdBySourceDocumentRef("doc-123")).contains(txId);
        assertThat(queries.findReferencedSourceDocumentRefs(userId)).containsExactly("doc-123");
    }
}
