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
      <ol className="flex flex-wrap items-center gap-1 text-sm text-slate-500">
        {items.map((item, index) => {
          const last = index === items.length - 1;
          return (
            <li key={`${item.label}-${index}`} className="inline-flex items-center gap-1">
              {item.href && !last ? (
                <Link href={item.href} className="rounded px-1 py-0.5 hover:bg-slate-100 hover:text-slate-700">
                  {item.label}
                </Link>
              ) : (
                <span className={last ? "font-semibold text-slate-700" : ""}>{item.label}</span>
              )}
              {!last && <span>/</span>}
            </li>
          );
        })}
      </ol>
    </nav>
  );
}
