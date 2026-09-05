package kakeibo.contexts.imports.application.mufg;

import java.util.List;
import java.util.UUID;

public record MufgCommitResult(
    int committedCount,
    int skippedDuplicateCount,
    boolean sourceRecoveryPending,
    List<UUID> transactionIds) {

  public MufgCommitResult(
      int committedCount, int skippedDuplicateCount, List<UUID> transactionIds) {
    this(committedCount, skippedDuplicateCount, false, transactionIds);
  }
}
