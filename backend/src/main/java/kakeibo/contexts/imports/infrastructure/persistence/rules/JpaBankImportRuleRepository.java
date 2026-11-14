package kakeibo.contexts.imports.infrastructure.persistence.rules;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.imports.application.rules.RuleConditionJsonMapper;
import kakeibo.contexts.imports.domain.rules.BankImportRule;
import kakeibo.contexts.imports.domain.rules.BankImportRuleRepository;
import kakeibo.contexts.imports.domain.rules.RuleAction;
import kakeibo.contexts.imports.domain.rules.RuleActionKind;
import kakeibo.contexts.imports.domain.rules.RuleApplicationMode;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class JpaBankImportRuleRepository implements BankImportRuleRepository {

    private final BankImportRuleJpaRepository repository;

    public JpaBankImportRuleRepository(BankImportRuleJpaRepository repository) {
        this.repository = repository;
    }

    @Override
    @Transactional
    public BankImportRule save(BankImportRule rule) {
        BankImportRuleEntity entity =
                rule.id() != null
                        ? repository
                                .findByIdAndUserId(rule.id(), rule.userId())
                                .orElseGet(BankImportRuleEntity::new)
                        : new BankImportRuleEntity();

        entity.setUserId(rule.userId());
        entity.setProviderCode(rule.providerCode());
        entity.setSourceAccountId(rule.sourceAccountId());
        entity.setName(rule.name());
        entity.setEnabled(rule.enabled());
        entity.setPriority(rule.priority());
        entity.setConditionJson(RuleConditionJsonMapper.toJson(rule.condition()));
        entity.setActionKind(rule.action().kind().code());
        entity.setSuggestedCategoryId(rule.action().suggestedCategoryId());
        entity.setSuggestedTargetAccountId(rule.action().suggestedTargetAccountId());
        entity.setSuggestedTargetProviderCode(rule.action().suggestedTargetProviderCode());
        entity.setApplicationMode(rule.action().applicationMode().code());
        entity.setCreatedAt(rule.createdAt());
        entity.setUpdatedAt(rule.updatedAt());

        BankImportRuleEntity saved = repository.save(entity);
        return toDomain(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<BankImportRule> findByIdAndUserId(UUID id, UUID userId) {
        return repository.findByIdAndUserId(id, userId).map(this::toDomain);
    }

    @Override
    @Transactional(readOnly = true)
    public List<BankImportRule> findByUserIdAndProviderCode(UUID userId, short providerCode) {
        return repository.findByUserIdAndProviderCodeOrderByPriorityDesc(userId, providerCode).stream()
                .map(this::toDomain)
                .toList();
    }

    @Override
    @Transactional
    public void delete(UUID id, UUID userId) {
        repository.findByIdAndUserId(id, userId).ifPresent(repository::delete);
    }

    private BankImportRule toDomain(BankImportRuleEntity entity) {
        RuleAction action =
                new RuleAction(
                        RuleActionKind.fromCode(entity.getActionKind()),
                        entity.getSuggestedCategoryId(),
                        entity.getSuggestedTargetAccountId(),
                        entity.getSuggestedTargetProviderCode(),
                        RuleApplicationMode.fromCode(entity.getApplicationMode()));

        return new BankImportRule(
                entity.getId(),
                entity.getUserId(),
                entity.getProviderCode(),
                entity.getSourceAccountId(),
                entity.getName(),
                entity.isEnabled(),
                entity.getPriority(),
                RuleConditionJsonMapper.fromJson(entity.getConditionJson()),
                action,
                entity.getCreatedAt(),
                entity.getUpdatedAt());
    }
}
