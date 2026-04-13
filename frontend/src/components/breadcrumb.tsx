"use client";

import Link from "next/link";

export type Crumb = {
  label: string;
  href?: string;
};

export function Breadcrumb({ items }: { items: Crumb[] }) {
  if (!items.length) return null;
  return (
    <nav aria-label="Breadcrumb" className="mb-3">
      <ol className="flex flex-wrap items-center gap-1.5 text-sm text-[var(--color-text-muted)]">
        {items.map((item, index) => {
          const last = index === items.length - 1;
          return (
            <li key={`${item.label}-${index}`} className="inline-flex items-center gap-1">
              {item.href && !last ? (
                <Link
                  href={item.href}
                  className="rounded-full px-2.5 py-1 text-xs font-semibold transition hover:bg-[var(--color-surface-muted)] hover:text-[var(--color-text-base)]"
                >
                  {item.label}
                </Link>
              ) : (
                <span
                  className={last ? "font-semibold text-[var(--color-text-base)]" : "text-xs font-semibold"}
                >
                  {item.label}
                </span>
              )}
              {!last && <span className="text-[var(--color-border-strong)]">/</span>}
            </li>
          );
        })}
      </ol>
    </nav>
  );
}
