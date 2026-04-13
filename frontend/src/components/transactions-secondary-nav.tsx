"use client";

import Link from "next/link";
import { usePathname } from "next/navigation";
import { useI18n } from "./i18n-provider";

function matchScore(
  pathname: string,
  tab: { href: string; label: string; exact?: boolean; startsWith?: string },
) {
  if (tab.exact) {
    return pathname === tab.href ? 10_000 + tab.href.length : -1;
  }

  let score = -1;
  const candidates = [tab.href, tab.startsWith].filter(Boolean) as string[];
  for (const candidate of candidates) {
    const exact = pathname === candidate;
    const nested = pathname.startsWith(`${candidate}/`);
    if (exact || nested) {
      score = Math.max(score, candidate.length + (exact ? 1_000 : 0));
    }
  }
  return score;
}

export function TransactionsSecondaryNav() {
  const { t } = useI18n();
  const pathname = usePathname();
  const tabs = [
    { href: "/tools/import-pdf", label: t("navGroups.overview"), exact: true },
    { href: "/tools/import-pdf/start", label: t("common.create"), startsWith: "/tools/import-pdf/start" },
    { href: "/tools/import-pdf/history", label: t("shell.history"), startsWith: "/tools/import-pdf/history" },
  ];
  const scores = tabs.map((tab) => matchScore(pathname, tab));
  const bestScore = Math.max(...scores);
  return (
    <nav className="mb-4">
      <ul className="inline-flex flex-wrap items-center gap-1 rounded-full border border-[var(--color-border-default)] bg-[rgba(255,255,255,0.88)] p-1 shadow-[var(--shadow-soft)]">
        {tabs.map((tab, index) => {
          const active = bestScore >= 0 && scores[index] === bestScore;
          return (
            <li key={tab.href}>
              <Link
                href={tab.href}
                className={`inline-flex rounded-full px-3 py-2 text-sm font-semibold transition ${
                  active
                    ? "bg-[var(--brand-soft)] text-[var(--brand-strong)] shadow-[var(--shadow-soft)]"
                    : "text-[var(--color-text-muted)] hover:bg-[var(--color-surface-muted)]"
                }`}
              >
                {tab.label}
              </Link>
            </li>
          );
        })}
      </ul>
    </nav>
  );
}
