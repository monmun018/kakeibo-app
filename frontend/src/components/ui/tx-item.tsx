"use client";

import { ReactNode } from "react";
import { Badge } from "./badge";
import { cn } from "../../lib/cn";

export type TxTone = "expense" | "income" | "transfer";

export type TxItemProps = {
  tone: TxTone;
  title: ReactNode;
  subtitle?: ReactNode;
  meta?: ReactNode;
  amount: ReactNode;
  currency?: ReactNode;
  rightMeta?: ReactNode;
  leading?: ReactNode;
  onClick?: () => void;
  className?: string;
};

function toneBadge(tone: TxTone) {
  if (tone === "income") return <Badge tone="success">INCOME</Badge>;
  if (tone === "transfer") return <Badge tone="info">TRANSFER</Badge>;
  return <Badge tone="error">EXPENSE</Badge>;
}

function toneAmountClass(tone: TxTone) {
  if (tone === "income") return "text-[var(--color-success-800)]";
  if (tone === "transfer") return "text-[var(--color-info-800)]";
  return "text-[var(--color-error-800)]";
}

export function TxItem({
  tone,
  title,
  subtitle,
  meta,
  amount,
  currency,
  rightMeta,
  leading,
  onClick,
  className,
}: TxItemProps) {
  const interactive = Boolean(onClick);
  return (
    <article
      role={interactive ? "button" : undefined}
      tabIndex={interactive ? 0 : undefined}
      onClick={onClick}
      onKeyDown={
        interactive
          ? (event) => {
              if (event.key === "Enter" || event.key === " ") {
                event.preventDefault();
                onClick?.();
              }
            }
          : undefined
      }
      className={cn(
        "rounded-[16px] border border-[var(--color-border-default)] bg-[rgba(255,255,255,0.92)] px-4 py-3 shadow-[var(--shadow-soft)]",
        interactive
          ? "cursor-pointer transition-[border-color,background-color,box-shadow,transform] duration-150 hover:border-[var(--color-border-strong)] hover:bg-white hover:shadow-[var(--shadow-card)] active:translate-y-px"
          : "",
        className,
      )}
    >
      <div className="flex items-start gap-3">
        {leading ? (
          <div className="mt-0.5 inline-flex h-10 w-10 shrink-0 items-center justify-center rounded-[14px] border border-[var(--color-border-subtle)] bg-[var(--color-surface-muted)] text-[var(--color-text-base)]">
            {leading}
          </div>
        ) : null}
        <div className="min-w-0 flex-1">
          <div className="flex items-start justify-between gap-3">
            <div className="min-w-0">
              <p className="title-sm truncate text-[var(--color-text-strong)]">{title}</p>
              {subtitle ? <p className="body-sm mt-1 truncate text-[var(--color-text-muted)]">{subtitle}</p> : null}
              {meta ? <div className="mt-2">{meta}</div> : null}
            </div>

            <div className="shrink-0 text-right">
              <div className="flex items-center justify-end gap-2">
                {toneBadge(tone)}
                {rightMeta ? <span className="body-sm text-[var(--color-text-muted)]">{rightMeta}</span> : null}
              </div>
              <p className={cn("title-md mt-2", toneAmountClass(tone))}>
                {currency ? <span className="mr-1 opacity-80">{currency}</span> : null}
                {amount}
              </p>
            </div>
          </div>
        </div>
      </div>
    </article>
  );
}

