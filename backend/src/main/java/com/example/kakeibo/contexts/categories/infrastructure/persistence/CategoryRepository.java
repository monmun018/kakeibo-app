package com.example.kakeibo.contexts.categories.infrastructure.persistence;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CategoryRepository extends JpaRepository<CategoryEntity, UUID> {
    List<CategoryEntity> findByUserIdOrderBySortOrderAscNameAsc(UUID userId);

    boolean existsByUserId(UUID userId);
}
