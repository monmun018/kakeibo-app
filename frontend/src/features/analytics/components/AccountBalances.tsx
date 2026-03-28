"use client";

import { AccountBalance } from "../types";
import { useI18n } from "../../../components/i18n-provider";
import { Skeleton } from "../../../components/skeleton";
import { formatCurrencyAmount } from "../../../lib/money-format";

type AccountBalancesProps = {
  accounts: AccountBalance[];
  loading: boolean;
};

function formatMoney(value: number, currency: string) {
  return formatCurrencyAmount(value, currency);
}

export function AccountBalances({ accounts, loading }: AccountBalancesProps) {
  const { t } = useI18n();
  const total = accounts.reduce((acc, row) => acc + row.balance, 0);

  return (
    <article className="app-card px-4 py-4 md:px-5" aria-label={t("dashboard.accountBalances")}>
      <p className="eyebrow-label">{t("dashboard.sections.balancePosture")}</p>
      <h2 className="mt-2 text-xl font-semibold text-slate-950">{t("dashboard.accountBalances")}</h2>
      <p className="mt-1 text-sm text-slate-500">{t("dashboard.currentDistribution")}</p>

      <div className="mt-4 grid gap-3 md:grid-cols-3">
        {loading
          ? Array.from({ length: 3 }).map((_, index) => (
              <div key={index} className="rounded-[24px] border border-slate-200 p-4">
                <Skeleton className="h-5 w-28" />
                <Skeleton className="mt-3 h-6 w-36" />
                <Skeleton className="mt-3 h-2 w-full" />
              </div>
            ))
          : accounts.map((account) => {
              const ratio = total > 0 ? (account.balance / total) * 100 : 0;
              return (
                <div key={account.id} className="rounded-[24px] border border-[color:var(--border-soft)] bg-[linear-gradient(180deg,rgba(255,255,255,0.88),rgba(248,250,252,0.96))] p-4 shadow-[0_14px_32px_rgba(15,23,42,0.04)]">
                  <p className="text-sm font-semibold text-slate-700">{account.name}</p>
                  <p className="mt-3 text-xl font-bold tracking-tight text-slate-950">{formatMoney(account.balance, account.currency)}</p>
                  <div className="mt-4 h-2.5 rounded-full bg-slate-100">
                    <div className="h-2.5 rounded-full bg-[linear-gradient(90deg,var(--brand),#6aa6ff)]" style={{ width: `${Math.min(100, Math.max(0, ratio))}%` }} />
                  </div>
                  <p className="mt-2 text-xs text-slate-500">{ratio.toFixed(1)}%</p>
                </div>
              );
            })}
      </div>
    </article>
  );
}
