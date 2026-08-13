package kakeibo.contexts.imports.statement.domain;

import java.util.List;

/** Carries normalized statement metadata, rows, warnings, and parser diagnostics. */
public record ParseResult(
    StatementMetadata statementMetadata,
    List<ParsedTransaction> items,
    List<ParseWarning> warnings,
    ParseStats stats,
    String parserVersion) {}
