package kakeibo.contexts.reporting.application;

import java.math.BigDecimal;
import kakeibo.sharedkernel.domain.CategoryType;

public record CategorySummaryResult(
    String categoryId, String name, CategoryType type, BigDecimal total) {}
