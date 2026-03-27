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
    <ProtectedShell title="Settings" description="System-level preferences and app behavior controls.">
      <div className="space-y-4 rounded-xl border border-slate-200 bg-white p-6 shadow-sm">
        <div>
          <h2 className="text-lg font-semibold text-slate-900">Money display format</h2>
          <p className="mt-2 text-sm text-slate-600">Choose how many digits are shown after the decimal point across the app.</p>
        </div>

        <div className="grid gap-3 md:grid-cols-2">
          <Button
            type="button"
            variant="secondary"
            aria-pressed={moneyFractionMode === "two_decimals"}
            onClick={() => handleChangeMode("two_decimals")}
            className={`h-auto justify-start p-4 text-left ${
              moneyFractionMode === "two_decimals" ? "border-blue-300 bg-blue-50 ring-2 ring-blue-100" : "hover:border-slate-300"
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
              moneyFractionMode === "integer" ? "border-blue-300 bg-blue-50 ring-2 ring-blue-100" : "hover:border-slate-300"
            }`}
          >
            <p className="text-sm font-semibold text-slate-900">Integer only</p>
            <p className="mt-1 text-xs text-slate-600">For currencies like JPY / VND</p>
          </Button>
        </div>

        <div className="rounded-xl border border-slate-200 bg-slate-50 p-4">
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
