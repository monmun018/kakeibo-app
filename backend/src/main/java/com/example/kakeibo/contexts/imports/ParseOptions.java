package com.example.kakeibo.contexts.imports;

import java.time.ZoneId;
import java.util.List;
import java.util.Locale;

public record ParseOptions(
        long maxBytes,
        int maxPages,
        Locale locale,
        ZoneId zoneId,
        String defaultCurrency,
        boolean allowBalanceColumn,
        boolean strictHeaderMatch,
        List<String> decimalSeparators,
        long timeBudgetMillis,
        String profileHint) {

    public static ParseOptions defaults() {
        return new ParseOptions(
                10 * 1024 * 1024L, // 10 MB
                20,
                Locale.JAPAN,
                ZoneId.of("Asia/Tokyo"),
                "JPY",
                true,
                false,
                List.of(".", ","),
                3_000,
                "AUTO");
    }
}
