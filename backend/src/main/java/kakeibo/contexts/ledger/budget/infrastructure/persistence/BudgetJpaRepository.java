package kakeibo.contexts.ledger.budget.infrastructure.persistence;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Provides Spring Data access to monthly budget rows. */
public interface BudgetJpaRepository extends JpaRepository<BudgetEntity, UUID> {
    /** Returns budget rows for a user and normalized month start. */
    List<BudgetEntity> findByUserIdAndStartDate(UUID userId, LocalDate startDate);

    /** Finds one category budget for a user and normalized month start. */
    Optional<BudgetEntity> findByUserIdAndCategoryIdAndStartDate(
            UUID userId, UUID categoryId, LocalDate startDate);

    /** Returns all budget entities for a user. */
    List<BudgetEntity> findByUserId(UUID userId);

    /** Removes all budget entities for a user via bulk SQL delete. */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("delete from BudgetEntity b where b.userId = :userId")
    long deleteByUserId(@Param("userId") UUID userId);
}
