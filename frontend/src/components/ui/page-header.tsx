"use client";

import { ReactNode } from "react";
import { cn } from "../../lib/cn";

export type PageHeaderProps = {
  eyebrow?: ReactNode;
  title: ReactNode;
  description?: ReactNode;
  actions?: ReactNode;
  controls?: ReactNode;
  variant?: "framed" | "plain" | "compact";
  className?: string;
  "data-dashboard-section"?: string;
};

export function PageHeader({
  eyebrow,
  title,
  description,
  actions,
  controls,
  variant = "compact",
  className,
  "data-dashboard-section": dataDashboardSection,
}: PageHeaderProps) {
  if (variant === "compact") {
    return (
      <header
        data-ui="page-header"
        data-variant="compact"
        data-dashboard-section={dataDashboardSection}
        className={cn(
          "flex h-[72px] items-center justify-between gap-2 border-b border-[var(--color-border-subtle)] sm:gap-4",
          className,
        )}
      >
        <div className="flex min-w-0 flex-1 items-center gap-2 sm:gap-4">
          <h1 className="shrink-0 whitespace-nowrap text-lg font-bold tracking-normal text-[var(--color-text-strong)] sm:text-2xl">
            {title}
          </h1>
          {controls ? <div className="flex min-w-0 items-center gap-1.5 sm:gap-2">{controls}</div> : null}
        </div>
        {actions ? <div className="flex shrink-0 items-center gap-1.5 sm:gap-2">{actions}</div> : null}
      </header>
    );
  }

  return (
    <section
      data-ui="page-header"
      data-variant={variant}
      data-dashboard-section={dataDashboardSection}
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

export function CompactHeader(props: Omit<PageHeaderProps, "variant">) {
  return <PageHeader variant="compact" {...props} />;
}
