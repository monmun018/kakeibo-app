package com.example.kakeibo.contexts.imports;

public record ParseStats(
    int pageCount, int rawLines, int bodyLines, int parsedRows, int skippedLines) {}
