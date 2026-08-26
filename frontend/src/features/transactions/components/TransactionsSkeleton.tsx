export function TransactionsSkeleton() {
  return (
    <div className="space-y-4" aria-label="Loading transactions">
      {/* Filter bar */}
      <div className="h-12 animate-pulse rounded-[20px] bg-[var(--color-surface-muted)]" />
      {/* Transaction list */}
      <div className="space-y-3">
        {Array.from({ length: 6 }).map((_, i) => (
          <div key={i} className="h-16 animate-pulse rounded-[20px] bg-[var(--color-surface-muted)]" />
        ))}
      </div>
    </div>
  );
}
