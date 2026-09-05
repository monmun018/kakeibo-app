"use client";

import { DragEventHandler, KeyboardEvent, MouseEvent, ReactNode } from "react";
import { cn } from "../../lib/cn";

export type TransactionTone = "income" | "expense" | "transfer";

type Props = {
  tone: TransactionTone;
  leading?: ReactNode;
  title: ReactNode;
  badge?: ReactNode;
  subtitle?: ReactNode;
  amount: ReactNode;
  amountMeta?: ReactNode;
  actions?: ReactNode;
  ariaLabel?: string;
  onActivate?: () => void;
  density?: "default" | "compact";
  contained?: boolean;
  draggable?: boolean;
  onDragStart?: DragEventHandler<HTMLElement>;
  className?: string;
};

const toneClasses: Record<TransactionTone, { icon: string; amount: string }> = {
  income: {
    icon: "bg-[var(--color-success-50)] text-[var(--color-success-700)]",
    amount: "text-[var(--color-success-700)]",
  },
  expense: {
    icon: "bg-[var(--color-error-50)] text-[var(--color-error-700)]",
    amount: "text-[var(--color-error-700)]",
  },
  transfer: {
    icon: "bg-[var(--color-info-50)] text-[var(--color-info-700)]",
    amount: "text-[var(--color-info-700)]",
  },
};

export function TransactionRow({
  tone,
  leading,
  title,
  badge,
  subtitle,
  amount,
  amountMeta,
  actions,
  ariaLabel,
  onActivate,
  density = "default",
  contained = false,
  draggable,
  onDragStart,
  className,
}: Props) {
  const interactive = Boolean(onActivate);
  const activate = (event: MouseEvent<HTMLElement>) => {
    if ((event.target as HTMLElement).closest("[data-transaction-row-action]")) return;
    onActivate?.();
  };
  const onKeyDown = (event: KeyboardEvent<HTMLElement>) => {
    if (!interactive || (event.target as HTMLElement).closest("[data-transaction-row-action]")) return;
    if (event.key === "Enter" || event.key === " ") {
      event.preventDefault();
      onActivate?.();
    }
  };

  return (
    <article
      data-ui="transaction-row"
      role={interactive ? "button" : undefined}
      aria-label={interactive ? ariaLabel : undefined}
      tabIndex={interactive ? 0 : undefined}
      draggable={draggable}
      onDragStart={onDragStart}
      onClick={interactive ? activate : undefined}
      onKeyDown={interactive ? onKeyDown : undefined}
      className={cn(
        "group flex items-center gap-3 transition",
        density === "compact" ? "px-4 py-3" : "px-4 py-3.5",
        contained
          ? "rounded-[16px] border border-[var(--color-border-default)] bg-[var(--color-surface-default)] shadow-[var(--shadow-soft)]"
          : "hover:bg-[var(--color-surface-muted)]",
        interactive
          ? "cursor-pointer focus-visible:outline-none focus-visible:ring-4 focus-visible:ring-[var(--focus-ring)]"
          : "",
        className,
      )}
    >
      {leading ? (
        <span
          className={cn(
            "inline-flex h-10 w-10 shrink-0 items-center justify-center rounded-[12px]",
            toneClasses[tone].icon,
          )}
        >
          {leading}
        </span>
      ) : null}
      <div className="min-w-0 flex-1">
        <div className="flex min-w-0 items-center gap-2">
          <p className="title-sm min-w-0 truncate text-[var(--color-text-strong)]">{title}</p>
          {badge}
        </div>
        {subtitle ? (
          <p className="supporting-text mt-0.5 truncate text-[var(--color-text-muted)]">{subtitle}</p>
        ) : null}
      </div>
      <div className="shrink-0 text-right">
        <p className={cn("title-sm", toneClasses[tone].amount)}>{amount}</p>
        {amountMeta ? (
          <p className="supporting-text mt-0.5 text-[var(--color-text-muted)]">{amountMeta}</p>
        ) : null}
      </div>
      {actions ? (
        <div
          data-transaction-row-action
          onClick={(event) => event.stopPropagation()}
          onKeyDown={(event) => event.stopPropagation()}
        >
          {actions}
        </div>
      ) : null}
    </article>
  );
}
