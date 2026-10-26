package kakeibo.contexts.ledger.finance.application;

/** Marks the trusted operation boundary while a finance service writes its linked ledger rows. */
public final class FinanceWriteScope implements AutoCloseable {
  private static final ThreadLocal<Integer> DEPTH = ThreadLocal.withInitial(() -> 0);

  private FinanceWriteScope() {
    DEPTH.set(DEPTH.get() + 1);
  }

  /** Enters a scope that always unwinds on command failure. */
  public static FinanceWriteScope enter() {
    return new FinanceWriteScope();
  }

  /** Identifies internal writes; request payloads cannot enable this scope. */
  public static boolean active() {
    return DEPTH.get() > 0;
  }

  @Override
  public void close() {
    if (DEPTH.get() <= 1) DEPTH.remove();
    else DEPTH.set(DEPTH.get() - 1);
  }
}
