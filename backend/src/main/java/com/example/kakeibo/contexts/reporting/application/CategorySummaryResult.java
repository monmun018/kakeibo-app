package com.example.kakeibo.contexts.reporting.application;

import com.example.kakeibo.sharedkernel.domain.CategoryType;
import java.math.BigDecimal;

public record CategorySummaryResult(
        String categoryId,
        String name,
        CategoryType type,
        BigDecimal total) {
}
