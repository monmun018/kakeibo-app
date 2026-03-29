package com.example.kakeibo.contexts.receipt.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Field;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.junit.jupiter.api.Test;

class ReceiptJsonPersistenceMappingTest {

    @Test
    void receiptDraftJsonColumns_useJsonJdbcBinding() throws Exception {
        assertJsonBinding(ReceiptDraftEntity.class, "itemsJson");
        assertJsonBinding(ReceiptDraftEntity.class, "warningsJson");
    }

    @Test
    void receiptConfirmRequestJsonColumns_useJsonJdbcBinding() throws Exception {
        assertJsonBinding(ReceiptConfirmRequestEntity.class, "responseJson");
    }

    private void assertJsonBinding(Class<?> entityType, String fieldName) throws Exception {
        Field field = entityType.getDeclaredField(fieldName);
        JdbcTypeCode jdbcTypeCode = field.getAnnotation(JdbcTypeCode.class);

        assertThat(jdbcTypeCode)
                .as("%s.%s should declare JDBC JSON binding", entityType.getSimpleName(), fieldName)
                .isNotNull();
        assertThat(jdbcTypeCode.value()).isEqualTo(SqlTypes.JSON);
    }
}
