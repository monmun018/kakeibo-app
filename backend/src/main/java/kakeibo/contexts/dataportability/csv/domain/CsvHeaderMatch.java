package kakeibo.contexts.dataportability.csv.domain;

import java.util.List;

/** Reports the outcome of matching a CSV header row against a preset signature. */
public record CsvHeaderMatch(
        Status status,
        String variant,
        List<String> missingColumns,
        List<String> duplicateColumns,
        String diagnosticCode,
        String diagnosticMessage) {

    /** Header signature matching outcomes. */
    public enum Status {
        MATCHED,
        NOT_MATCHED,
        INVALID_HEADER
    }

    public CsvHeaderMatch {
        missingColumns = missingColumns == null ? List.of() : List.copyOf(missingColumns);
        duplicateColumns = duplicateColumns == null ? List.of() : List.copyOf(duplicateColumns);
    }

    /** Creates a successful header match for the given schema variant. */
    public static CsvHeaderMatch matched(String variant) {
        return new CsvHeaderMatch(Status.MATCHED, variant, List.of(), List.of(), null, null);
    }

    /** Creates a non-match result when no preset signature signals are present. */
    public static CsvHeaderMatch notMatched() {
        return new CsvHeaderMatch(Status.NOT_MATCHED, null, List.of(), List.of(), null, null);
    }

    /** Creates an invalid-header diagnostic when preset signals exist with missing/duplicate columns. */
    public static CsvHeaderMatch invalidHeader(
            String variant,
            List<String> missingColumns,
            List<String> duplicateColumns,
            String diagnosticCode,
            String diagnosticMessage) {
        return new CsvHeaderMatch(
                Status.INVALID_HEADER,
                variant,
                missingColumns,
                duplicateColumns,
                diagnosticCode,
                diagnosticMessage);
    }
}
