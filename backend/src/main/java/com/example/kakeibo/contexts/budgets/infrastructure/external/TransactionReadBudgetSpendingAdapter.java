package com.example.kakeibo.contexts.budgets.infrastructure.external;

import com.example.kakeibo.contexts.budgets.application.port.SpendingQueryPort;
import com.example.kakeibo.contexts.transactions.infrastructure.persistence.TransactionReadModelEntity;
import com.example.kakeibo.contexts.transactions.infrastructure.persistence.TransactionReadModelRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

@Component
public class TransactionReadBudgetSpendingAdapter implements SpendingQueryPort {

    private final TransactionReadModelRepository transactionReadModelRepository;

    public TransactionReadBudgetSpendingAdapter(TransactionReadModelRepository transactionReadModelRepository) {
        this.transactionReadModelRepository = transactionReadModelRepository;
    }

    @Override
    public Map<UUID, BigDecimal> expenseTotalsByCategory(UUID userId, LocalDate startDate, LocalDate endDate) {
        return transactionReadModelRepository.findForCalendar(userId, startDate, endDate, null, null, null).stream()
                .filter(tx -> tx.getCategoryId() != null)
                .collect(Collectors.groupingBy(
                        TransactionReadModelEntity::getCategoryId,
                        Collectors.mapping(
                                TransactionReadModelEntity::getAmount,
                                Collectors.reducing(BigDecimal.ZERO, amount -> amount.abs(), BigDecimal::add))));
    }
}
