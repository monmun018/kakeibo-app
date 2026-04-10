package com.example.kakeibo.contexts.budgets.infrastructure.external;

import com.example.kakeibo.contexts.budgets.application.port.SpendingQueryPort;
import com.example.kakeibo.contexts.transactions.infrastructure.persistence.TransactionRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

@Component
public class TransactionReadBudgetSpendingAdapter implements SpendingQueryPort {

    private final TransactionRepository transactionRepository;

    public TransactionReadBudgetSpendingAdapter(TransactionRepository transactionRepository) {
        this.transactionRepository = transactionRepository;
    }

    @Override
    public Map<UUID, BigDecimal> expenseTotalsByCategory(UUID userId, LocalDate startDate, LocalDate endDate) {
        return transactionRepository.findVisibleByFilters(userId, startDate, endDate, null, null, "expense").stream()
                .filter(tx -> tx.getCategory() != null)
                .collect(Collectors.groupingBy(
                        tx -> tx.getCategory().getId(),
                        Collectors.mapping(
                                tx -> tx.getAmount(),
                                Collectors.reducing(BigDecimal.ZERO, BigDecimal::add))));
    }
}
