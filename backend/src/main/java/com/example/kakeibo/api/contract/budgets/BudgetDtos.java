package com.example.kakeibo.api.contract.budgets;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

public class BudgetDtos {

    public record SetBudgetRequest(
            @NotNull UUID categoryId,
            @NotNull @Positive BigDecimal amount,
            @NotNull LocalDate month // Any date in the month
    ) {
    }

    public record BudgetResponse(
            UUID id,
            UUID categoryId,
            String categoryName,
            BigDecimal amount,
            BigDecimal spent,
            BigDecimal remaining,
            double percentage) {
    }
}
