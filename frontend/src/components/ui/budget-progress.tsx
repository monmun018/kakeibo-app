import { ReactNode } from "react";
import { cn } from "../../lib/cn";

export type BudgetProgressStatus = "over" | "warning" | "healthy";

type Props = {
  percentage: number;
  status: BudgetProgressStatus;
  label?: ReactNode;
  accessibleLabel?: string;
  statusLabel?: ReactNode;
  meta?: ReactNode;
  className?: string;
};

const statusClasses: Record<BudgetProgressStatus, { fill: string; badge: string }> = {
  over: {
    fill: "bg-[var(--color-error-600)]",
    badge: "bg-[var(--color-error-50)] text-[var(--color-error-700)]",
  },
  warning: {
    fill: "bg-[var(--color-accent-600)]",
    badge: "bg-[var(--color-accent-50)] text-[var(--color-accent-900)]",
  },
  healthy: {
    fill: "bg-[var(--color-success-600)]",
    badge: "bg-[var(--color-success-50)] text-[var(--color-success-700)]",
  },
};

export function BudgetProgress({
  percentage,
  status,
  label,
  accessibleLabel,
  statusLabel,
  meta,
  className,
}: Props) {
  const safePercentage = Number.isFinite(percentage) ? percentage : 0;
  const width = Math.min(100, Math.max(0, safePercentage));
  const resolvedAccessibleLabel = accessibleLabel ?? (typeof label === "string" ? label : undefined);
  return (
    <div data-ui="budget-progress" className={className}>
      {label || statusLabel ? (
        <div className="flex items-center justify-between gap-3">
          {label ? (
            <div className="title-sm min-w-0 truncate text-[var(--color-text-strong)]">{label}</div>
          ) : (
            <span />
          )}
          {statusLabel ? (
            <span
              data-status={status}
              className={cn("supporting-text rounded-full px-2 py-1 font-bold", statusClasses[status].badge)}
            >
              {statusLabel}
            </span>
          ) : null}
        </div>
      ) : null}
      <div
        role="progressbar"
        aria-label={resolvedAccessibleLabel}
        aria-valuemin={0}
        aria-valuemax={100}
        aria-valuenow={safePercentage}
        className="mt-2 h-2 overflow-hidden rounded-full bg-[var(--color-surface-muted)]"
      >
        <div
          data-testid="budget-progress-fill"
          className={cn("h-full rounded-full", statusClasses[status].fill)}
          style={{ width: `${width}%` }}
        />
      </div>
      {meta ? <div className="supporting-text mt-1 text-[var(--color-text-muted)]">{meta}</div> : null}
    </div>
  );
}
