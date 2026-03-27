package com.example.kakeibo.contexts.reporting.application.port;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface MonthlySnapshotStorePort {

    void rebuildMonth(UUID userId, YearMonth month);

    void rebuildMonths(UUID userId, Collection<LocalDate> txnDates);

    boolean hasCurrencySnapshot(UUID userId, YearMonth month);

    List<CurrencySnapshot> currencySnapshots(UUID userId, YearMonth month);

    List<CategorySnapshot> categorySnapshots(UUID userId, YearMonth month);

    record CurrencySnapshot(
            String currency,
            BigDecimal incomeTotal,
            BigDecimal expenseTotal) {
    }

    record CategorySnapshot(
            String currency,
            UUID categoryId,
            String categoryName,
            String categoryType,
            BigDecimal totalAmount) {
    }
}
