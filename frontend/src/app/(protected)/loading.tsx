export default function ProtectedLoading() {
  return (
    <div className="mx-auto w-full max-w-7xl space-y-4" aria-label="Loading page">
      <div className="h-28 animate-pulse rounded-[20px] bg-[var(--color-surface-muted)]" />
      <div className="h-64 animate-pulse rounded-[20px] bg-[var(--color-surface-muted)]" />
    </div>
  );
}
