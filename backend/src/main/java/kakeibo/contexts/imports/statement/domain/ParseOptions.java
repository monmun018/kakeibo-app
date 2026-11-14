package kakeibo.contexts.imports.statement.domain;

import java.time.ZoneId;
import java.util.List;
import java.util.Locale;

/** Configures resource limits, locale handling, and statement-profile selection for one parse. */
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

    /** Returns the established safe limits and Japanese Suica-compatible defaults. */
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
