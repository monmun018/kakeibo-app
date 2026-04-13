"use client";

import Link from "next/link";
import { BellRing, CalendarClock } from "lucide-react";
import { useI18n } from "../../../components/i18n-provider";

export function UpcomingPanel() {
  const { t } = useI18n();

  return (
    <article className="app-section-card px-5 py-5" aria-label={t("dashboard.upcoming.title")}>
      <div className="flex items-start justify-between gap-3">
        <div>
          <p className="eyebrow-label">{t("dashboard.sections.upcoming")}</p>
          <h2 className="mt-2 text-lg font-semibold tracking-tight text-slate-950">
            {t("dashboard.upcoming.title")}
          </h2>
          <p className="mt-2 text-sm leading-6 text-slate-600">{t("dashboard.upcoming.description")}</p>
        </div>
        <span className="inline-flex items-center rounded-full border border-slate-200 bg-slate-50 px-2.5 py-1 text-[11px] font-semibold text-slate-700">
          {t("dashboard.upcoming.planned")}
        </span>
      </div>

      <div className="app-empty-card mt-5 px-5 py-6">
        <div className="flex items-start gap-3">
          <div className="flex h-11 w-11 shrink-0 items-center justify-center rounded-2xl bg-slate-100 text-slate-600">
            <BellRing className="h-5 w-5" />
          </div>
          <div>
            <h3 className="text-base font-semibold text-slate-900">{t("dashboard.upcoming.emptyTitle")}</h3>
            <p className="mt-2 text-sm leading-6 text-slate-600">
              {t("dashboard.upcoming.emptyDescription")}
            </p>
          </div>
        </div>

        <div className="mt-5 rounded-[16px] border border-slate-200 bg-white px-4 py-4">
          <div className="flex items-start gap-3">
            <div className="mt-0.5 flex h-9 w-9 items-center justify-center rounded-xl bg-[var(--brand-soft)] text-[var(--brand)]">
              <CalendarClock className="h-4.5 w-4.5" />
            </div>
            <div className="min-w-0">
              <p className="text-sm font-semibold text-slate-900">
                {t("dashboard.upcoming.placeholderTitle")}
              </p>
              <p className="mt-1 text-sm leading-6 text-slate-600">
                {t("dashboard.upcoming.placeholderDescription")}
              </p>
            </div>
          </div>
        </div>

        <div className="mt-5 flex flex-wrap gap-3">
          <Link
            href="/transactions/new"
            className="inline-flex items-center justify-center rounded-[14px] bg-[var(--brand)] px-4 py-2.5 text-sm font-semibold text-white transition hover:bg-[var(--brand-strong)]"
          >
            {t("dashboard.actions.addTransaction")}
          </Link>
          <Link
            href="/budgets"
            className="inline-flex items-center justify-center rounded-[14px] border border-slate-200 bg-white px-4 py-2.5 text-sm font-semibold text-slate-700 transition hover:bg-slate-50"
          >
            {t("dashboard.actions.manageBudgets")}
          </Link>
        </div>
      </div>
    </article>
  );
}
