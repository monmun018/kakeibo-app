"use client";

import { ReactNode } from "react";
import { cn } from "../../lib/cn";

type Props = {
  eyebrow?: ReactNode;
  title: ReactNode;
  description?: ReactNode;
  actions?: ReactNode;
  className?: string;
};

export function PageHeader({ eyebrow, title, description, actions, className }: Props) {
  return (
    <section className={cn("app-shell-frame rounded-[18px] px-4 py-4 md:px-5", className)}>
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
    </section>
  );
}

