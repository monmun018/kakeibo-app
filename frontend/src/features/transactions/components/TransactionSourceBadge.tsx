import type { TransactionSourceSummary } from "../model";

type TransactionSourceBadgeProps = {
  source?: TransactionSourceSummary | null;
};

/**
 * Presents bank provenance in user-facing language without exposing internal mode names.
 */
export function TransactionSourceBadge({ source }: TransactionSourceBadgeProps) {
  if (!source?.providerKey || !source.mode) return null;

  const providerLabel = source.providerKey.toUpperCase();
  const provenanceLabel = source.mode === "STRICT" ? "原本" : "編集";

  return (
    <span className="inline-flex shrink-0 items-center rounded-full border border-[var(--color-primary-200)] bg-[var(--color-primary-50)] px-2 py-0.5 text-[11px] font-semibold leading-4 text-[var(--color-primary-800)]">
      {providerLabel} · {provenanceLabel}
    </span>
  );
}
