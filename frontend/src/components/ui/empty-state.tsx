"use client";

import { ReactNode } from "react";
import { cn } from "../../lib/cn";

type Props = {
  icon?: ReactNode;
  title: ReactNode;
  description?: ReactNode;
  action?: ReactNode;
  variant?: "card" | "compact";
  className?: string;
};

export function EmptyState({ icon, title, description, action, variant = "card", className }: Props) {
  return (
    <div
      data-ui="empty-state"
      data-variant={variant}
      className={cn(
        variant === "card" ? "app-empty-card px-5 py-6 text-center" : "px-4 py-8 text-center",
        className,
      )}
    >
      {icon ? (
        <div className="mx-auto mb-4 inline-flex h-12 w-12 items-center justify-center rounded-[14px] border border-[var(--color-border-default)] bg-[var(--color-surface-default)] text-[var(--color-primary-700)] shadow-[var(--shadow-soft)]">
          {icon}
        </div>
      ) : null}
      <p className="title-md text-[var(--color-text-strong)]">{title}</p>
      {description ? (
        <p className="body-md mx-auto mt-2 max-w-md text-[var(--color-text-muted)]">{description}</p>
      ) : null}
      {action ? <div className="mt-4 flex justify-center">{action}</div> : null}
    </div>
  );
}

export function LoadingState({
  label,
  variant = "card",
  className,
}: {
  label?: ReactNode;
  variant?: "card" | "compact";
  className?: string;
}) {
  return (
    <div
      data-ui="loading-state"
      role="status"
      data-variant={variant}
      className={cn(
        variant === "card" ? "app-empty-card px-5 py-6" : "px-4 py-8",
        "flex items-center justify-center gap-3",
        className,
      )}
    >
      <div
        className="h-5 w-5 animate-spin rounded-full border-2 border-[var(--color-border-strong)]/40 border-t-[var(--color-primary-700)]"
        aria-hidden="true"
      />
      <p className="body-md text-[var(--color-text-muted)]">{label ?? "Loading…"}</p>
    </div>
  );
}

export function ErrorState({
  title,
  description,
  action,
  variant = "card",
  className,
}: {
  title?: ReactNode;
  description?: ReactNode;
  action?: ReactNode;
  variant?: "card" | "compact";
  className?: string;
}) {
  return (
    <div
      data-ui="error-state"
      data-variant={variant}
      className={cn(
        variant === "card" ? "app-empty-card px-5 py-6 text-center" : "px-4 py-8 text-center",
        className,
      )}
    >
      <div className="mx-auto mb-4 inline-flex h-12 w-12 items-center justify-center rounded-[14px] border border-[var(--color-error-200)] bg-[var(--color-error-50)] text-[var(--color-error-800)] shadow-[var(--shadow-soft)]">
        <svg viewBox="0 0 24 24" className="h-5 w-5" fill="none" aria-hidden="true">
          <path
            d="M12 9v4m0 3h.01M10.3 4.6l-7.2 12.6c-.8 1.4.2 3.2 1.9 3.2h14c1.7 0 2.7-1.8 1.9-3.2L13.7 4.6c-.8-1.4-2.6-1.4-3.4 0Z"
            stroke="currentColor"
            strokeWidth="1.8"
            strokeLinecap="round"
            strokeLinejoin="round"
          />
        </svg>
      </div>
      <p className="title-md text-[var(--color-text-strong)]">{title ?? "Something went wrong"}</p>
      {description ? (
        <p className="body-md mx-auto mt-2 max-w-md text-[var(--color-text-muted)]">{description}</p>
      ) : null}
      {action ? <div className="mt-4 flex justify-center">{action}</div> : null}
    </div>
  );
}
