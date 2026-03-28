"use client";

import Link from "next/link";
import { usePathname } from "next/navigation";
import { useI18n } from "./i18n-provider";

function matchScore(pathname: string, tab: { href: string; label: string; exact?: boolean; startsWith?: string }) {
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
    <nav className="mb-4 border-b border-slate-200">
      <ul className="flex flex-wrap items-center gap-1">
        {tabs.map((tab, index) => {
          const active = bestScore >= 0 && scores[index] === bestScore;
          return (
            <li key={tab.href}>
              <Link
                href={tab.href}
                className={`inline-flex rounded-t-lg px-3 py-2 text-sm font-semibold transition ${
                  active ? "bg-white text-blue-700 border border-slate-200 border-b-white" : "text-slate-600 hover:bg-slate-100"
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
