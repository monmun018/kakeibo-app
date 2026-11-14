package kakeibo.contexts.imports.mail.domain.run;

import java.time.OffsetDateTime;
import java.util.Arrays;

/** User-selectable, bounded lookback ranges accepted by the Mail Import API. */
public enum MailImportRange {
    TWO_WEEKS("2w", 14),
    ONE_MONTH("1m", 30),
    THREE_MONTHS("3m", 90);

    private final String wireValue;
    private final int days;

    MailImportRange(String wireValue, int days) {
        this.wireValue = wireValue;
        this.days = days;
    }

    /** Resolves an API wire value, rejecting values outside the approved import horizon. */
    public static MailImportRange fromWire(String wireValue) {
        return Arrays.stream(values())
                .filter(range -> range.wireValue.equals(wireValue))
                .findFirst()
                .orElseThrow(
                        () -> new IllegalArgumentException("Unsupported mail import range: " + wireValue));
    }

    /** Fixes the requested lookback window at the supplied request start time. */
    public ImportWindow windowAt(OffsetDateTime requestStartedAt) {
        return new ImportWindow(requestStartedAt.minusDays(days), requestStartedAt);
    }

    public String wireValue() {
        return wireValue;
    }

    public int days() {
        return days;
    }
}
