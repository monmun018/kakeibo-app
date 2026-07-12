export default function ProtectedLoading() {
  return (
    <main className="fixed inset-x-0 bottom-0 top-[72px] overflow-y-auto px-4 pb-6 pt-5 lg:left-[var(--sidebar-width)] lg:px-6 lg:pt-6">
      <div className="mx-auto max-w-[1680px] space-y-4" aria-label="Loading page">
        <div className="h-28 animate-pulse rounded-[20px] bg-[var(--color-surface-muted)]" />
        <div className="h-64 animate-pulse rounded-[20px] bg-[var(--color-surface-muted)]" />
      </div>
    </main>
  );
}
