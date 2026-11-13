package kakeibo.api.contract.budgets;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** DTO contracts for configuring and querying monthly category budgets. */
public class BudgetDtos {

    /** Request payload for creating, updating, or clearing a monthly category budget. */
    public record SetBudgetRequest(
            @NotNull UUID categoryId,
            @NotNull @PositiveOrZero BigDecimal amount,
            // Any date in the month
            @NotNull LocalDate month) {}

    /** Response payload representing a monthly budget and its current spending status. */
    public record BudgetResponse(
            UUID id,
            UUID categoryId,
            String categoryName,
            BigDecimal amount,
            BigDecimal spent,
            BigDecimal remaining,
            double percentage) {}
}
