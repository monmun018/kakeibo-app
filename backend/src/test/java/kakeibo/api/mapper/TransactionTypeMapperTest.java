package kakeibo.api.mapper;

import static org.assertj.core.api.Assertions.assertThat;

import kakeibo.api.contract.transactions.TransactionTypeDto;
import kakeibo.contexts.ledger.transaction.domain.TransactionType;
import org.junit.jupiter.api.Test;

class TransactionTypeMapperTest {

    @Test
    void mapsEveryTemporaryApiReadTypeToTheCanonicalCommandType() {
        assertThat(TransactionTypeMapper.toDomain(TransactionTypeDto.INCOME))
                .isEqualTo(TransactionType.INCOME);
        assertThat(TransactionTypeMapper.toDomain(TransactionTypeDto.EXPENSE))
                .isEqualTo(TransactionType.EXPENSE);
        assertThat(TransactionTypeMapper.toDomain(TransactionTypeDto.TRANSFER))
                .isEqualTo(TransactionType.TRANSFER);
    }

    @Test
    void mapsEveryCommandTypeRepresentableByTheTemporaryApiReadType() {
        assertThat(TransactionTypeMapper.toRead(TransactionType.INCOME))
                .isEqualTo(TransactionTypeDto.INCOME);
        assertThat(TransactionTypeMapper.toRead(TransactionType.EXPENSE))
                .isEqualTo(TransactionTypeDto.EXPENSE);
        assertThat(TransactionTypeMapper.toRead(TransactionType.TRANSFER))
                .isEqualTo(TransactionTypeDto.TRANSFER);
    }
}
