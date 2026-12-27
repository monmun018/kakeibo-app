import { Badge } from "../../../components/ui/badge";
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
    <Badge tone="primary" compact>
      {providerLabel} · {provenanceLabel}
    </Badge>
  );
}
