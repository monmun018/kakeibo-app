package kakeibo.contexts.dataportability.csv.domain;

import java.util.List;

/** Represents a parsed CSV header and its ordered logical data rows. */
public record CsvDocument(List<String> headers, List<CsvRawRow> rows) {

    public CsvDocument {
        headers = headers == null ? List.of() : List.copyOf(headers);
        rows = rows == null ? List.of() : List.copyOf(rows);
    }
}
