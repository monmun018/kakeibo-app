package com.example.kakeibo.contexts.transactions.infrastructure.external;

import com.example.kakeibo.api.error.NotFoundException;
import com.example.kakeibo.sharedkernel.domain.CategoryType;
import com.example.kakeibo.contexts.categories.infrastructure.persistence.CategoryRepository;
import com.example.kakeibo.contexts.transactions.application.port.TransactionCategoryPort;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

@Component
public class PersistenceTransactionCategoryAdapter implements TransactionCategoryPort {

    private final CategoryRepository categoryRepository;

    public PersistenceTransactionCategoryAdapter(CategoryRepository categoryRepository) {
        this.categoryRepository = categoryRepository;
    }

    @Override
    public OwnedCategory requireOwned(UUID userId, UUID categoryId) {
        return categoryRepository.findById(categoryId)
                .filter(category -> category.getUser().getId().equals(userId))
                .map(category -> new OwnedCategory(category.getId(), CategoryType.of(category.getType())))
                .orElseThrow(() -> new NotFoundException("Category not found"));
    }

    @Override
    public Map<UUID, String> namesByUser(UUID userId) {
        return categoryRepository.findByUserIdOrderBySortOrderAscNameAsc(userId).stream()
                .collect(Collectors.toMap(category -> category.getId(), category -> category.getName()));
    }
}
