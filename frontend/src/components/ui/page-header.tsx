"use client";

import { ReactNode } from "react";
import { cn } from "../../lib/cn";

type Props = {
  eyebrow?: ReactNode;
  title: ReactNode;
  description?: ReactNode;
  actions?: ReactNode;
  controls?: ReactNode;
  variant?: "framed" | "plain";
  className?: string;
};

export function PageHeader({ eyebrow, title, description, actions, controls, variant = "framed", className }: Props) {
  return (
    <section
      data-ui="page-header"
      data-variant={variant}
      className={cn(
        variant === "framed"
          ? "app-shell-frame rounded-[18px] px-4 py-4 md:px-5"
          : "border-b border-[var(--color-border-subtle)] px-1 py-4 md:px-2",
        className,
      )}
    >
      <div className="flex flex-col gap-4 lg:flex-row lg:items-end lg:justify-between">
        <div className="min-w-0">
          {eyebrow ? <p className="eyebrow-label">{eyebrow}</p> : null}
          <h1 className="display-sm md:display-md mt-2 text-[var(--color-text-strong)]">{title}</h1>
          {description ? (
            <p className="body-lg mt-2 max-w-3xl text-[var(--color-text-muted)]">{description}</p>
          ) : null}
        </div>
        {actions ? <div className="flex flex-wrap items-center gap-2">{actions}</div> : null}
      </div>
      {controls ? <div className="mt-3">{controls}</div> : null}
    </section>
  );
}
