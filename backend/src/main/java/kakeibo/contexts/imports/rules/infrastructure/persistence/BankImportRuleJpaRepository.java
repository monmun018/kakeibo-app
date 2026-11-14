package kakeibo.contexts.imports.rules.infrastructure.persistence;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface BankImportRuleJpaRepository extends JpaRepository<BankImportRuleEntity, UUID> {

    Optional<BankImportRuleEntity> findByIdAndUserId(UUID id, UUID userId);

    @Query(
            "select r from BankImportRuleEntity r where r.userId = :userId and r.providerCode = :providerCode order by r.priority desc, r.createdAt asc")
    List<BankImportRuleEntity> findByUserIdAndProviderCodeOrderByPriorityDesc(
            @Param("userId") UUID userId, @Param("providerCode") short providerCode);
}
