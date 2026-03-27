package com.example.kakeibo.contexts.budgets.application;

import com.example.kakeibo.api.error.NotFoundException;
import com.example.kakeibo.contexts.budgets.application.port.BudgetCategoryPort;
import com.example.kakeibo.contexts.budgets.application.port.BudgetStorePort;
import com.example.kakeibo.contexts.budgets.application.port.BudgetStorePort.BudgetRecord;
import com.example.kakeibo.contexts.budgets.application.port.SpendingQueryPort;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class BudgetApplicationService {

    private final BudgetStorePort budgetStorePort;
    private final BudgetCategoryPort budgetCategoryPort;
    private final SpendingQueryPort spendingQueryPort;

    public BudgetApplicationService(
            BudgetStorePort budgetStorePort,
            BudgetCategoryPort budgetCategoryPort,
            SpendingQueryPort spendingQueryPort) {
        this.budgetStorePort = budgetStorePort;
        this.budgetCategoryPort = budgetCategoryPort;
        this.spendingQueryPort = spendingQueryPort;
    }

    @Transactional
    public void setBudget(SetBudgetCommand command) {
        BudgetCategoryPort.OwnedCategory category = budgetCategoryPort.findOwned(command.userId(), command.categoryId())
                .orElseThrow(() -> new NotFoundException("Category not found"));

        LocalDate startOfMonth = command.month().withDayOfMonth(1);
        LocalDate endOfMonth = command.month().withDayOfMonth(command.month().lengthOfMonth());

        BudgetRecord existing = budgetStorePort
                .findByUserCategoryAndMonth(command.userId(), command.categoryId(), startOfMonth)
                .orElse(null);
        OffsetDateTime now = OffsetDateTime.now();
        budgetStorePort.save(new BudgetRecord(
                existing != null ? existing.id() : null,
                command.userId(),
                category.id(),
                category.name(),
                command.amount(),
                "MONTHLY",
                startOfMonth,
                endOfMonth,
                existing != null ? existing.createdAt() : now,
                now));
    }

    @Transactional(readOnly = true)
    public List<BudgetResult> getBudgets(GetBudgetsQuery query) {
        LocalDate startOfMonth = query.month().withDayOfMonth(1);
        LocalDate endOfMonth = query.month().withDayOfMonth(query.month().lengthOfMonth());

        List<BudgetRecord> budgets = budgetStorePort.findByUserAndMonth(query.userId(), startOfMonth);
        var spentByCategory = spendingQueryPort.expenseTotalsByCategory(query.userId(), startOfMonth, endOfMonth);

        return budgets.stream().map(budget -> {
            BigDecimal spent = spentByCategory.getOrDefault(budget.categoryId(), BigDecimal.ZERO);

            BigDecimal remaining = budget.amount().subtract(spent);
            double percentage = 0;
            if (budget.amount().compareTo(BigDecimal.ZERO) > 0) {
                percentage = spent.divide(budget.amount(), 4, RoundingMode.HALF_UP).doubleValue() * 100;
            }

            return new BudgetResult(
                    budget.id(),
                    budget.categoryId(),
                    budget.categoryName(),
                    budget.amount(),
                    spent,
                    remaining,
                    percentage);
        }).toList();
    }

    public record SetBudgetCommand(
            UUID userId,
            UUID categoryId,
            BigDecimal amount,
            LocalDate month) {
    }

    public record GetBudgetsQuery(UUID userId, LocalDate month) {
    }

    public record BudgetResult(
            UUID id,
            UUID categoryId,
            String categoryName,
            BigDecimal amount,
            BigDecimal spent,
            BigDecimal remaining,
            double percentage) {
    }
}
