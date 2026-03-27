package com.example.kakeibo.contexts.reporting.application;

import java.util.List;

public record MonthlySummaryResult(List<CurrencySummaryResult> summaries) {
}
