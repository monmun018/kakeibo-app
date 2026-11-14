package kakeibo.contexts.ledger.transaction.application;

import java.util.List;

/** Generic paginated query result carrying page items, 0-based page index, page size, and total count. */
public record PageResult<T>(List<T> items, int page, int size, long total) {}
