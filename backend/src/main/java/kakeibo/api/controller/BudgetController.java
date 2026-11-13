package kakeibo.api.controller;

import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.List;
import kakeibo.api.contract.budgets.BudgetDtos.BudgetResponse;
import kakeibo.api.contract.budgets.BudgetDtos.SetBudgetRequest;
import kakeibo.contexts.ledger.budget.application.BudgetCommandService;
import kakeibo.contexts.ledger.budget.application.BudgetCommandService.SetBudgetCommand;
import kakeibo.contexts.ledger.budget.application.BudgetQueryService;
import kakeibo.contexts.ledger.budget.application.BudgetQueryService.BudgetResult;
import kakeibo.contexts.ledger.budget.application.BudgetQueryService.GetBudgetsQuery;
import kakeibo.platform.observability.MutationAction;
import kakeibo.platform.security.UserPrincipal;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** REST boundary for querying and configuring authenticated user monthly category budgets. */
@RestController
@RequestMapping("/budgets")
public class BudgetController {

    private final BudgetCommandService budgetCommands;
    private final BudgetQueryService budgetQueries;

    /** Creates the budget controller with command and query services. */
    public BudgetController(BudgetCommandService budgetCommands, BudgetQueryService budgetQueries) {
        this.budgetCommands = budgetCommands;
        this.budgetQueries = budgetQueries;
    }

    @PostMapping
    @MutationAction("budgets.set")
    public ResponseEntity<Void> setBudget(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody SetBudgetRequest request) {
        budgetCommands.setBudget(
                new SetBudgetCommand(
                        principal.id(), request.categoryId(), request.amount(), request.month()));
        return ResponseEntity.ok().build();
    }

    @GetMapping
    public ResponseEntity<List<BudgetResponse>> getBudgets(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam(name = "month", required = false) LocalDate month) {
        LocalDate targetMonth = month != null ? month : LocalDate.now();
        return ResponseEntity.ok(
                budgetQueries.getBudgets(new GetBudgetsQuery(principal.id(), targetMonth)).stream()
                        .map(this::toResponse)
                        .toList());
    }

    private BudgetResponse toResponse(BudgetResult result) {
        return new BudgetResponse(
                result.id(),
                result.categoryId(),
                result.categoryName(),
                result.amount(),
                result.spent(),
                result.remaining(),
                result.percentage());
    }
}
