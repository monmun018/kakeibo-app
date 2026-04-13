"use client";

import { useEffect, useMemo, useState } from "react";
import { Button } from "../../components/button";
import { ProtectedShell } from "../../components/protected-shell";
import {
  type MoneyFractionMode,
  formatCurrencyAmount,
  getMoneyFractionMode,
  setMoneyFractionMode,
} from "../../lib/money-format";

export default function SettingsPage() {
  const [moneyFractionMode, setLocalMoneyFractionMode] = useState<MoneyFractionMode>("two_decimals");

  useEffect(() => {
    setLocalMoneyFractionMode(getMoneyFractionMode());
  }, []);

  const sample = useMemo(() => {
    return {
      usd: formatCurrencyAmount(1234.56, "USD", moneyFractionMode),
      jpy: formatCurrencyAmount(1234.56, "JPY", moneyFractionMode),
      vnd: formatCurrencyAmount(1234.56, "VND", moneyFractionMode),
    };
  }, [moneyFractionMode]);

  const handleChangeMode = (mode: MoneyFractionMode) => {
    setLocalMoneyFractionMode(mode);
    setMoneyFractionMode(mode);
  };

  return (
    <ProtectedShell
      title="Settings"
      description="Tune how amounts and balances are displayed across the signed-in workspace."
    >
      <div className="app-section-card space-y-4 p-6">
        <div>
          <p className="eyebrow-label">Display</p>
          <h2 className="mt-2 text-lg font-semibold text-slate-900">Money display format</h2>
        </div>

        <div className="grid gap-3 md:grid-cols-2">
          <Button
            type="button"
            variant="secondary"
            aria-pressed={moneyFractionMode === "two_decimals"}
            onClick={() => handleChangeMode("two_decimals")}
            className={`h-auto justify-start p-4 text-left ${
              moneyFractionMode === "two_decimals"
                ? "border-[var(--color-primary-300)] bg-[var(--color-primary-50)] ring-2 ring-[rgba(178,231,215,0.5)]"
                : "hover:border-[var(--color-border-strong)]"
            }`}
          >
            <p className="text-sm font-semibold text-slate-900">2 digits after decimal</p>
            <p className="mt-1 text-xs text-slate-600">Example: 1,234.56</p>
          </Button>
          <Button
            type="button"
            variant="secondary"
            aria-pressed={moneyFractionMode === "integer"}
            onClick={() => handleChangeMode("integer")}
            className={`h-auto justify-start p-4 text-left ${
              moneyFractionMode === "integer"
                ? "border-[var(--color-primary-300)] bg-[var(--color-primary-50)] ring-2 ring-[rgba(178,231,215,0.5)]"
                : "hover:border-[var(--color-border-strong)]"
            }`}
          >
            <p className="text-sm font-semibold text-slate-900">Integer only</p>
            <p className="mt-1 text-xs text-slate-600">For currencies like JPY / VND</p>
          </Button>
        </div>

        <div className="rounded-[22px] border border-[var(--color-border-default)] bg-[var(--color-surface-muted)] p-4">
          <p className="text-xs font-semibold uppercase tracking-wide text-slate-500">Preview</p>
          <div className="mt-2 grid gap-2 text-sm text-slate-700 sm:grid-cols-3">
            <p>USD: {sample.usd}</p>
            <p>JPY: {sample.jpy}</p>
            <p>VND: {sample.vnd}</p>
          </div>
        </div>
      </div>
    </ProtectedShell>
  );
}
