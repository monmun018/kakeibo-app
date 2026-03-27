package com.example.kakeibo.contexts.budgets.infrastructure.external;

import com.example.kakeibo.api.error.NotFoundException;
import com.example.kakeibo.contexts.budgets.application.port.BudgetStorePort;
import com.example.kakeibo.contexts.budgets.infrastructure.persistence.BudgetEntity;
import com.example.kakeibo.contexts.budgets.infrastructure.persistence.BudgetRepository;
import com.example.kakeibo.contexts.categories.infrastructure.persistence.CategoryRepository;
import com.example.kakeibo.contexts.identity.infrastructure.persistence.UserRepository;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class PersistenceBudgetStoreAdapter implements BudgetStorePort {

    private final BudgetRepository budgetRepository;
    private final UserRepository userRepository;
    private final CategoryRepository categoryRepository;

    public PersistenceBudgetStoreAdapter(
            BudgetRepository budgetRepository,
            UserRepository userRepository,
            CategoryRepository categoryRepository) {
        this.budgetRepository = budgetRepository;
        this.userRepository = userRepository;
        this.categoryRepository = categoryRepository;
    }

    @Override
    public Optional<BudgetRecord> findByUserCategoryAndMonth(UUID userId, UUID categoryId, java.time.LocalDate monthStart) {
        return budgetRepository.findByUserIdAndCategoryIdAndStartDate(userId, categoryId, monthStart).map(this::toRecord);
    }

    @Override
    public List<BudgetRecord> findByUserAndMonth(UUID userId, java.time.LocalDate monthStart) {
        return budgetRepository.findByUserIdAndStartDate(userId, monthStart).stream()
                .map(this::toRecord)
                .toList();
    }

    @Override
    public BudgetRecord save(BudgetRecord budget) {
        BudgetEntity entity = budget.id() != null
                ? budgetRepository.findById(budget.id()).orElseGet(BudgetEntity::new)
                : new BudgetEntity();
        entity.setUser(userRepository.findById(budget.userId()).orElseThrow(() -> new NotFoundException("User not found")));
        entity.setCategory(categoryRepository.findById(budget.categoryId()).orElseThrow(() -> new NotFoundException("Category not found")));
        entity.setAmount(budget.amount());
        entity.setPeriod(budget.period());
        entity.setStartDate(budget.startDate());
        entity.setEndDate(budget.endDate());
        entity.setCreatedAt(budget.createdAt());
        entity.setUpdatedAt(budget.updatedAt());
        return toRecord(budgetRepository.save(entity));
    }

    private BudgetRecord toRecord(BudgetEntity entity) {
        return new BudgetRecord(
                entity.getId(),
                entity.getUser().getId(),
                entity.getCategory().getId(),
                entity.getCategory().getName(),
                entity.getAmount(),
                entity.getPeriod(),
                entity.getStartDate(),
                entity.getEndDate(),
                entity.getCreatedAt(),
                entity.getUpdatedAt());
    }
}
