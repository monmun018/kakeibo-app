package kakeibo.contexts.ledger.transaction.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import kakeibo.contexts.ledger.transaction.domain.PostingStatus;
import org.junit.jupiter.api.Test;

class PostingStatusMapperTest {

    @Test
    void normalizesPersistenceValuesAndMapsThemToDomainVocabulary() {
        assertThat(PostingStatusMapper.toDomain(" posted ")).isEqualTo(PostingStatus.POSTED);
        assertThat(PostingStatusMapper.toDomain("PENDING")).isEqualTo(PostingStatus.PENDING);
        assertThat(PostingStatusMapper.toStorage(PostingStatus.POSTED)).isEqualTo("posted");
        assertThat(PostingStatusMapper.toStorage(PostingStatus.PENDING)).isEqualTo("pending");
    }

    @Test
    void rejectsMissingOrUnsupportedPersistenceValues() {
        assertThatThrownBy(() -> PostingStatusMapper.toDomain(null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("posting status is required");
        assertThatThrownBy(() -> PostingStatusMapper.toDomain(" "))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("posting status is required");
        assertThatThrownBy(() -> PostingStatusMapper.toDomain("cancelled"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("posting status must be posted or pending");
    }
}
