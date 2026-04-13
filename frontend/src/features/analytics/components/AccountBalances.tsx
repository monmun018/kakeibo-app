"use client";

import { AccountBalance } from "../types";
import { useI18n } from "../../../components/i18n-provider";
import { Skeleton } from "../../../components/skeleton";
import { formatCurrencyAmount } from "../../../lib/money-format";

type AccountBalancesProps = {
  accounts: AccountBalance[];
  loading: boolean;
  error?: string | null;
};

function formatMoney(value: number, currency: string) {
  return formatCurrencyAmount(value, currency);
}

export function AccountBalances({ accounts, loading, error }: AccountBalancesProps) {
  const { t } = useI18n();
  const total = accounts.reduce((acc, row) => acc + row.balance, 0);

  return (
    <article className="app-section-card px-5 py-5" aria-label={t("dashboard.labels.accountBalances")}>
      <p className="eyebrow-label">{t("dashboard.sections.balancePosture")}</p>
      <h2 className="mt-2 text-lg font-semibold tracking-tight text-slate-950">
        {t("dashboard.labels.accountBalances")}
      </h2>
      <p className="mt-2 text-sm leading-6 text-slate-600">{t("dashboard.labels.currentDistribution")}</p>

      <div className="mt-4 grid gap-3 md:grid-cols-3">
        {error ? (
          <div className="md:col-span-3 rounded-[18px] border border-rose-200 bg-rose-50 px-4 py-3 text-sm text-rose-700">
            {error}
          </div>
        ) : null}
        {loading
          ? Array.from({ length: 3 }).map((_, index) => (
              <div
                key={index}
                className="rounded-[18px] border border-[var(--color-border-default)] bg-white p-4"
              >
                <Skeleton className="h-5 w-28" />
                <Skeleton className="mt-3 h-6 w-36" />
                <Skeleton className="mt-3 h-2 w-full" />
              </div>
            ))
          : accounts.map((account) => {
              const ratio = total > 0 ? (account.balance / total) * 100 : 0;
              return (
                <div
                  key={account.id}
                  className="rounded-[18px] border border-[var(--color-border-default)] bg-white p-4 shadow-[var(--shadow-soft)]"
                >
                  <p className="text-sm font-semibold text-slate-700">{account.name}</p>
                  <p className="mt-3 text-xl font-bold tracking-tight text-slate-950">
                    {formatMoney(account.balance, account.currency)}
                  </p>
                  <div className="mt-4 h-2.5 rounded-full bg-slate-100">
                    <div
                      className="h-2.5 rounded-full bg-[var(--brand)]"
                      style={{ width: `${Math.min(100, Math.max(0, ratio))}%` }}
                    />
                  </div>
                  <p className="mt-2 text-xs text-slate-600">{ratio.toFixed(1)}%</p>
                </div>
              );
            })}
      </div>
    </article>
  );
}
