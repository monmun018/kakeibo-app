package kakeibo.contexts.imports.statement.application;

import java.io.InputStream;
import kakeibo.contexts.imports.statement.domain.ParseOptions;
import kakeibo.contexts.imports.statement.domain.ParseResult;

/** Isolates statement workflow orchestration from the PDF extraction technology. */
public interface StatementParser {

    /** Parses a bounded statement stream without retaining or closing the caller-owned stream. */
    ParseResult parse(InputStream statementStream, String filename, ParseOptions options);
}
