package kakeibo.contexts.dataportability.csv.domain;

import java.util.List;

/** Represents a single logical CSV record read from an uploaded document. */
public record CsvRawRow(int rowNumber, List<String> cells, String rawLine) {

    public CsvRawRow {
        cells = cells == null ? List.of() : List.copyOf(cells);
        rawLine = rawLine == null ? "" : rawLine;
    }
}
