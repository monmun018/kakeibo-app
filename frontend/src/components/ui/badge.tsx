import { HTMLAttributes } from "react";
import { cn } from "../../lib/cn";

type BadgeTone = "neutral" | "primary" | "success" | "warning" | "error" | "info";

type Props = HTMLAttributes<HTMLSpanElement> & {
  tone?: BadgeTone;
  compact?: boolean;
};

const toneClasses: Record<BadgeTone, string> = {
  neutral:
    "border-[var(--color-border-default)] bg-[var(--color-surface-muted)] text-[var(--color-text-muted)]",
  primary: "border-[var(--color-primary-200)] bg-[var(--color-primary-50)] text-[var(--color-primary-900)]",
  success: "border-[var(--color-success-200)] bg-[var(--color-success-50)] text-[var(--color-success-900)]",
  warning: "border-[var(--color-accent-200)] bg-[var(--color-accent-50)] text-[var(--color-accent-900)]",
  error: "border-[var(--color-error-200)] bg-[var(--color-error-50)] text-[var(--color-error-900)]",
  info: "border-[var(--color-info-200)] bg-[var(--color-info-50)] text-[var(--color-info-900)]",
};

export function Badge({ tone = "neutral", compact = false, className, ...props }: Props) {
  return (
    <span
      {...props}
      className={cn(
        "inline-flex items-center rounded-full border px-2.5 py-1 text-[11px] font-semibold uppercase tracking-[0.03em]",
        toneClasses[tone],
        compact && "gap-1 px-2 py-0.5 normal-case tracking-normal",
        className,
      )}
    />
  );
}
