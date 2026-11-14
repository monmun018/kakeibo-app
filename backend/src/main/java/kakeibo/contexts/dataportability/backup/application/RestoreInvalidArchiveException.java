package kakeibo.contexts.dataportability.backup.application;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Application validation error raised when a backup archive contains missing, duplicate, or
 * inconsistent account references.
 */
public class RestoreInvalidArchiveException extends IllegalArgumentException {

    public static final String CODE_INVALID_ACCOUNT_REFERENCE = "RESTORE_INVALID_ACCOUNT_REFERENCE";

    private final String errorCode;
    private final int errorCount;
    private final List<InvalidReferenceSample> samples;

    /** Creates an invalid archive exception carrying structured validation error counts and samples. */
    public RestoreInvalidArchiveException(
            String errorCode,
            String message,
            int errorCount,
            List<InvalidReferenceSample> samples) {
        super(message);
        this.errorCode = errorCode;
        this.errorCount = errorCount;
        this.samples = samples != null ? List.copyOf(samples) : List.of();
    }

    /** Returns the stable wire error code exposed in {@code ApiErrorResponse}. */
    public String errorCode() {
        return errorCode;
    }

    /** Returns the total number of validation errors detected in the backup archive. */
    public int errorCount() {
        return errorCount;
    }

    /** Returns a bounded list of representative validation errors from the archive. */
    public List<InvalidReferenceSample> samples() {
        return samples;
    }

    /** Builds the API error details payload including error count and sample locations. */
    public Map<String, Object> details() {
        return Map.of("errorCount", errorCount, "samples", samples);
    }

    /** Describes one invalid reference entry inside a backup ZIP archive. */
    public record InvalidReferenceSample(
            UUID transactionId, String location, String field, String reason) {}
}
