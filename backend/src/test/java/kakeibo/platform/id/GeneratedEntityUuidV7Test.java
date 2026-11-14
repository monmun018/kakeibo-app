package kakeibo.platform.id;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Field;
import java.util.List;
import java.util.UUID;
import kakeibo.contexts.identity.auth.infrastructure.persistence.AuthSecurityEventEntity;
import kakeibo.contexts.identity.auth.infrastructure.persistence.RefreshTokenEntity;
import kakeibo.contexts.identity.passwordreset.infrastructure.persistence.PasswordResetTokenEntity;
import kakeibo.contexts.identity.user.infrastructure.persistence.UserEntity;
import kakeibo.contexts.imports.rules.infrastructure.persistence.BankImportRuleEntity;
import kakeibo.contexts.imports.statement.infrastructure.persistence.TransactionImportSessionEntity;
import kakeibo.contexts.ledger.account.infrastructure.persistence.AccountEntity;
import kakeibo.contexts.ledger.budget.infrastructure.persistence.BudgetEntity;
import kakeibo.contexts.ledger.category.infrastructure.persistence.CategoryEntity;
import kakeibo.contexts.ledger.transaction.infrastructure.persistence.TransactionCommandEntity;
import kakeibo.contexts.ledger.transaction.infrastructure.persistence.TransactionSourceMetadataEntity;
import kakeibo.contexts.receipt.infrastructure.persistence.ReceiptConfirmRequestEntity;
import kakeibo.contexts.receipt.infrastructure.persistence.ReceiptDraftCorrectionEntity;
import kakeibo.contexts.receipt.infrastructure.persistence.ReceiptProcessingJobEntity;
import kakeibo.contexts.receipt.infrastructure.persistence.ReceiptSessionEntity;
import kakeibo.contexts.reporting.infrastructure.persistence.MonthlyCategorySnapshotEntity;
import kakeibo.contexts.reporting.infrastructure.persistence.MonthlyCurrencySnapshotEntity;
import org.hibernate.annotations.UuidGenerator;
import org.junit.jupiter.api.Test;

class GeneratedEntityUuidV7Test {

    @Test
    void configuresHibernateGeneratedIdsAsUuidV7() {
        List.of(
                        AccountEntity.class,
                        AuthSecurityEventEntity.class,
                        BankImportRuleEntity.class,
                        BudgetEntity.class,
                        CategoryEntity.class,
                        MonthlyCategorySnapshotEntity.class,
                        MonthlyCurrencySnapshotEntity.class,
                        PasswordResetTokenEntity.class,
                        ReceiptConfirmRequestEntity.class,
                        ReceiptDraftCorrectionEntity.class,
                        ReceiptProcessingJobEntity.class,
                        ReceiptSessionEntity.class,
                        RefreshTokenEntity.class,
                        TransactionCommandEntity.class,
                        TransactionImportSessionEntity.class,
                        TransactionSourceMetadataEntity.class,
                        UserEntity.class)
                .forEach(this::assertUuidV7Id);
    }

    private void assertUuidV7Id(Class<?> entityType) {
        try {
            Field id = entityType.getDeclaredField("id");
            UuidGenerator generator = id.getAnnotation(UuidGenerator.class);
            GeneratedUuidV7 assignedOrV7 = id.getAnnotation(GeneratedUuidV7.class);
            assertThat(generator != null || assignedOrV7 != null)
                    .as("%s id generator", entityType.getSimpleName())
                    .isTrue();
            if (generator != null) {
                assertThat(generator.style()).isEqualTo(UuidGenerator.Style.VERSION_7);
            }
        } catch (NoSuchFieldException exception) {
            throw new AssertionError(
                    "Entity must declare an id field: " + entityType.getName(), exception);
        }
    }

    @Test
    void assignedOrUuidV7GeneratorGeneratesVersion7AndPreservesAssignedId() {
        AssignedOrUuidV7Generator generator = new AssignedOrUuidV7Generator();
        assertThat(generator.allowAssignedIdentifiers()).isTrue();

        UUID generated = (UUID) generator.generate(null, new Object(), null, null);
        assertThat(generated).isNotNull();
        assertThat(generated.version()).isEqualTo(7);

        UUID preset = UUID.randomUUID();
        assertThat(generator.generate(null, new Object(), preset, null)).isEqualTo(preset);
    }
}
