package com.example.kakeibo.contexts.budgets.infrastructure.external;

import com.example.kakeibo.contexts.budgets.application.port.BudgetCategoryPort;
import com.example.kakeibo.contexts.categories.infrastructure.persistence.CategoryRepository;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class PersistenceBudgetCategoryAdapter implements BudgetCategoryPort {

    private final CategoryRepository categoryRepository;

    public PersistenceBudgetCategoryAdapter(CategoryRepository categoryRepository) {
        this.categoryRepository = categoryRepository;
    }

    @Override
    public Optional<OwnedCategory> findOwned(UUID userId, UUID categoryId) {
        return categoryRepository.findById(categoryId)
                .filter(category -> category.getUser().getId().equals(userId))
                .map(category -> new OwnedCategory(category.getId(), category.getName()));
    }
}
