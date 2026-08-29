export function DashboardSkeleton() {
  return (
    <div className="space-y-4" aria-label="Loading dashboard">
      {/* Summary cards row */}
      <div className="grid grid-cols-1 gap-4 sm:grid-cols-2 lg:grid-cols-4">
        {Array.from({ length: 4 }).map((_, i) => (
          <div key={i} className="h-28 animate-pulse rounded-[20px] bg-[var(--color-surface-muted)]" />
        ))}
      </div>
      {/* Chart area */}
      <div className="h-80 animate-pulse rounded-[20px] bg-[var(--color-surface-muted)]" />
      {/* Recent transactions */}
      <div className="h-48 animate-pulse rounded-[20px] bg-[var(--color-surface-muted)]" />
    </div>
  );
}
