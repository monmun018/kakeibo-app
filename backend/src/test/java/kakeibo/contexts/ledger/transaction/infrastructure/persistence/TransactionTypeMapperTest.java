package kakeibo.contexts.ledger.transaction.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class TransactionTypeMapperTest {

    @Test
    void mapsEveryLegacyPersistencePostingTypeToTheCanonicalTransactionType() {
        assertThat(TransactionTypeMapper.toDomain("opening_balance"))
                .isEqualTo(kakeibo.contexts.ledger.transaction.domain.TransactionType.OPENING_BALANCE);
        assertThat(TransactionTypeMapper.toDomain("income"))
                .isEqualTo(kakeibo.contexts.ledger.transaction.domain.TransactionType.INCOME);
        assertThat(TransactionTypeMapper.toDomain("expense"))
                .isEqualTo(kakeibo.contexts.ledger.transaction.domain.TransactionType.EXPENSE);
        assertThat(TransactionTypeMapper.toDomain("transfer_in"))
                .isEqualTo(kakeibo.contexts.ledger.transaction.domain.TransactionType.TRANSFER);
        assertThat(TransactionTypeMapper.toDomain("transfer_out"))
                .isEqualTo(kakeibo.contexts.ledger.transaction.domain.TransactionType.TRANSFER);
        assertThat(TransactionTypeMapper.toDomain("adjustment"))
                .isEqualTo(kakeibo.contexts.ledger.transaction.domain.TransactionType.ADJUSTMENT);
    }
}
