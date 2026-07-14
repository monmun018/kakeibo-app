export default function ProtectedLoading() {
  return (
    <div className="space-y-5" aria-label="Loading page">
      <div className="h-28 animate-pulse rounded-3xl bg-[var(--color-surface-raised)]" />
      <div className="grid gap-5 md:grid-cols-3">
        <div className="h-36 animate-pulse rounded-3xl bg-[var(--color-surface-raised)]" />
        <div className="h-36 animate-pulse rounded-3xl bg-[var(--color-surface-raised)]" />
        <div className="h-36 animate-pulse rounded-3xl bg-[var(--color-surface-raised)]" />
      </div>
    </div>
  );
}
