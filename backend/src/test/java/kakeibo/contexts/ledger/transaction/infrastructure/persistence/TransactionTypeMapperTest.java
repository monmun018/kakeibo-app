package kakeibo.contexts.ledger.transaction.infrastructure.persistence;
import static org.assertj.core.api.Assertions.assertThat;

import kakeibo.contexts.ledger.transaction.domain.TransactionType;
import org.junit.jupiter.api.Test;

class TransactionTypeMapperTest {

    @Test
    void mapsEveryLegacyPersistencePostingTypeToTheCanonicalTransactionType() {
        assertThat(TransactionTypeMapper.toDomain("opening_balance"))
                .isEqualTo(TransactionType.OPENING_BALANCE);
        assertThat(TransactionTypeMapper.toDomain("income"))
                .isEqualTo(TransactionType.INCOME);
        assertThat(TransactionTypeMapper.toDomain("expense"))
                .isEqualTo(TransactionType.EXPENSE);
        assertThat(TransactionTypeMapper.toDomain("transfer_in"))
                .isEqualTo(TransactionType.TRANSFER);
        assertThat(TransactionTypeMapper.toDomain("transfer_out"))
                .isEqualTo(TransactionType.TRANSFER);
        assertThat(TransactionTypeMapper.toDomain("adjustment"))
                .isEqualTo(TransactionType.ADJUSTMENT);
    }
}
