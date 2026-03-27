package com.example.kakeibo.contexts.imports;

import java.util.List;

public record ParseResult(
        StatementMetadata statementMetadata,
        List<ParsedTransaction> items,
        List<ParseWarning> warnings,
        ParseStats stats,
        String parserVersion) {}
