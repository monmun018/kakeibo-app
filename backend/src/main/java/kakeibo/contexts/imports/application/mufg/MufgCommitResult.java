package kakeibo.contexts.imports.application.mufg;

import java.util.List;
import java.util.UUID;

public record MufgCommitResult(
    int committedCount, int skippedDuplicateCount, List<UUID> transactionIds) {}
