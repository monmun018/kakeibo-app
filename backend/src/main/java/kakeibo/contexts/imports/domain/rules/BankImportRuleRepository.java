package kakeibo.contexts.imports.domain.rules;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface BankImportRuleRepository {
    BankImportRule save(BankImportRule rule);

    Optional<BankImportRule> findByIdAndUserId(UUID id, UUID userId);

    List<BankImportRule> findByUserIdAndProviderCode(UUID userId, short providerCode);

    void delete(UUID id, UUID userId);
}
