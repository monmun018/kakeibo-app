package com.example.kakeibo.api.controller;

import com.example.kakeibo.api.contract.budgets.BudgetDtos.BudgetResponse;
import com.example.kakeibo.api.contract.budgets.BudgetDtos.SetBudgetRequest;
import com.example.kakeibo.platform.security.UserPrincipal;
import com.example.kakeibo.contexts.budgets.application.BudgetApplicationService;
import com.example.kakeibo.contexts.budgets.application.BudgetApplicationService.BudgetResult;
import com.example.kakeibo.contexts.budgets.application.BudgetApplicationService.GetBudgetsQuery;
import com.example.kakeibo.contexts.budgets.application.BudgetApplicationService.SetBudgetCommand;
import com.example.kakeibo.platform.observability.MutationAction;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/budgets")
public class BudgetController {

    private final BudgetApplicationService budgetApplicationService;

    public BudgetController(BudgetApplicationService budgetApplicationService) {
        this.budgetApplicationService = budgetApplicationService;
    }

    @PostMapping
    @MutationAction("budgets.set")
    public ResponseEntity<Void> setBudget(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody SetBudgetRequest request) {
        budgetApplicationService.setBudget(new SetBudgetCommand(
                principal.id(),
                request.categoryId(),
                request.amount(),
                request.month()));
        return ResponseEntity.ok().build();
    }

    @GetMapping
    public ResponseEntity<List<BudgetResponse>> getBudgets(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam(name = "month", required = false) LocalDate month) {
        LocalDate targetMonth = month != null ? month : LocalDate.now();
        return ResponseEntity.ok(budgetApplicationService.getBudgets(new GetBudgetsQuery(principal.id(), targetMonth)).stream()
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
