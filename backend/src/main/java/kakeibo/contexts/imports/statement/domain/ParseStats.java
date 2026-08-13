package kakeibo.contexts.imports.statement.domain;

/** Summarizes the PDF pages and text rows considered during statement parsing. */
public record ParseStats(
    int pageCount, int rawLines, int bodyLines, int parsedRows, int skippedLines) {}
