package kakeibo.contexts.imports.domain.mufg;

import java.util.List;

/** Encapsulates the output of parsing a MUFG CSV file, including warnings. */
public record MufgCsvParseResult(List<MufgCsvRow> rows, List<String> warnings) {}
