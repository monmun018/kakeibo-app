"use client";

import { ChevronRight } from "lucide-react";
import Link from "next/link";
import type { LucideIcon } from "lucide-react";

export type Crumb = {
  label: string;
  href?: string;
  icon?: LucideIcon;
};

export function Breadcrumb({ items, onNavigate }: { items: Crumb[]; onNavigate?: (href: string) => void }) {
  if (!items.length) return null;
  return (
    <nav aria-label="Breadcrumb" className="mb-3">
      <ol className="body-sm flex flex-wrap items-center gap-1.5 text-[var(--color-text-muted)]">
        {items.map((item, index) => {
          const last = index === items.length - 1;
          return (
            <li key={`${item.label}-${index}`} className="inline-flex items-center gap-1">
              {item.href && !last ? (
                onNavigate ? (
                  <button
                    type="button"
                    onClick={() => onNavigate(item.href!)}
                    className="label-md inline-flex items-center gap-1.5 rounded-full px-2.5 py-1 transition hover:bg-[var(--color-surface-muted)] hover:text-[var(--color-text-base)]"
                  >
                    {item.icon ? <item.icon className="h-3.5 w-3.5" aria-hidden="true" /> : null}
                    {item.label}
                  </button>
                ) : (
                  <Link
                    href={item.href}
                    className="label-md inline-flex items-center gap-1.5 rounded-full px-2.5 py-1 transition hover:bg-[var(--color-surface-muted)] hover:text-[var(--color-text-base)]"
                  >
                    {item.icon ? <item.icon className="h-3.5 w-3.5" aria-hidden="true" /> : null}
                    {item.label}
                  </Link>
                )
              ) : (
                <span
                  className={
                    last
                      ? "label-md inline-flex items-center gap-1.5 text-[var(--color-text-base)]"
                      : "label-md inline-flex items-center gap-1.5"
                  }
                >
                  {item.icon ? <item.icon className="h-3.5 w-3.5" aria-hidden="true" /> : null}
                  {item.label}
                </span>
              )}
              {!last ? (
                <ChevronRight
                  className="h-3.5 w-3.5 text-[var(--color-border-strong)]"
                  aria-hidden="true"
                />
              ) : null}
            </li>
          );
        })}
      </ol>
    </nav>
  );
}
