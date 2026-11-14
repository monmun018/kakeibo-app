package kakeibo.contexts.ledger.category.infrastructure.persistence;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Provides Spring Data access to category rows. */
public interface CategoryJpaRepository extends JpaRepository<CategoryEntity, UUID> {
    /** Returns categories in the stable display order used by the API. */
    List<CategoryEntity> findByUserIdOrderBySortOrderAscNameAsc(UUID userId);

    /** Reports whether a user has any persisted categories. */
    boolean existsByUserId(UUID userId);

    /** Removes all categories belonging to a user via bulk SQL delete. */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("delete from CategoryEntity c where c.userId = :userId")
    long deleteByUserId(@Param("userId") UUID userId);
}
