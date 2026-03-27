"use client";

import { AccountBalance } from "../types";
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
  const total = accounts.reduce((acc, row) => acc + row.balance, 0);

  return (
    <article className="rounded-xl border border-slate-200 bg-white p-4 shadow-sm" aria-label="Account balances">
      <h2 className="text-base font-semibold text-slate-900">Account balances</h2>
      <p className="text-sm text-slate-500">Current distribution by account.</p>

      <div className="mt-4 grid gap-3 md:grid-cols-3">
        {loading
          ? Array.from({ length: 3 }).map((_, index) => (
              <div key={index} className="rounded-lg border border-slate-200 p-3">
                <Skeleton className="h-5 w-28" />
                <Skeleton className="mt-3 h-6 w-36" />
                <Skeleton className="mt-3 h-2 w-full" />
              </div>
            ))
          : accounts.map((account) => {
              const ratio = total > 0 ? (account.balance / total) * 100 : 0;
              return (
                <div key={account.id} className="rounded-lg border border-slate-200 p-3">
                  <p className="text-sm font-semibold text-slate-700">{account.name}</p>
                  <p className="mt-2 text-lg font-bold text-slate-900">{formatMoney(account.balance, account.currency)}</p>
                  <div className="mt-3 h-2 rounded-full bg-slate-100">
                    <div className="h-2 rounded-full bg-blue-500" style={{ width: `${Math.min(100, Math.max(0, ratio))}%` }} />
                  </div>
                  <p className="mt-1 text-xs text-slate-500">{ratio.toFixed(1)}%</p>
                </div>
              );
            })}
      </div>
    </article>
  );
}
