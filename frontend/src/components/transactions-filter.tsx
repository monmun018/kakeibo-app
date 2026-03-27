"use client";

import { useEffect, useState } from "react";

type FilterChoice = "all" | "1m" | "3m" | "custom";
type TypeChoice = "" | "income" | "expense";

type Props = {
  initialChoice: FilterChoice;
  initialFrom: string;
  initialTo: string;
  initialType: TypeChoice;
  onApply: (params: { choice: FilterChoice; from: string; to: string; type: TypeChoice }) => void;
};

export function TransactionsFilter({ initialChoice, initialFrom, initialTo, initialType, onApply }: Props) {
  const [choice, setChoice] = useState<FilterChoice>(initialChoice);
  const [from, setFrom] = useState(initialFrom);
  const [to, setTo] = useState(initialTo);
  const [type, setType] = useState<TypeChoice>(initialType);

  useEffect(() => {
    setChoice(initialChoice);
    setFrom(initialFrom);
    setTo(initialTo);
    setType(initialType);
  }, [initialChoice, initialFrom, initialTo, initialType]);

  return (
    <div className="space-y-4">
      <div>
        <p className="text-sm font-semibold text-slate-700">Time</p>
        <div className="mt-2 grid gap-2 sm:grid-cols-2">
          {[
            { value: "all", label: "All" },
            { value: "1m", label: "Last 1 month" },
            { value: "3m", label: "Last 3 months" },
            { value: "custom", label: "Custom range" },
          ].map((opt) => (
            <button
              key={opt.value}
              type="button"
              onClick={() => setChoice(opt.value as FilterChoice)}
              className={`rounded-lg border px-3 py-2 text-sm font-semibold transition ${
                choice === opt.value ? "border-blue-500 bg-blue-50 text-blue-700" : "border-slate-200 text-slate-700 hover:border-slate-300"
              }`}
            >
              {opt.label}
            </button>
          ))}
        </div>
        {choice === "custom" && (
          <div className="mt-3 grid gap-3 sm:grid-cols-2">
            <label className="flex flex-col gap-1 text-sm text-slate-700">
              <span>From</span>
              <input
                type="date"
                value={from}
                onChange={(e) => setFrom(e.target.value)}
                className="rounded-lg border border-slate-200 px-3 py-2 text-sm text-slate-900 shadow-sm outline-none focus:border-blue-500 focus:ring-2 focus:ring-blue-100"
              />
            </label>
            <label className="flex flex-col gap-1 text-sm text-slate-700">
              <span>To</span>
              <input
                type="date"
                value={to}
                onChange={(e) => setTo(e.target.value)}
                className="rounded-lg border border-slate-200 px-3 py-2 text-sm text-slate-900 shadow-sm outline-none focus:border-blue-500 focus:ring-2 focus:ring-blue-100"
              />
            </label>
          </div>
        )}
      </div>

      <div>
        <p className="text-sm font-semibold text-slate-700">Type</p>
        <div className="mt-2 flex flex-wrap gap-2">
          {[
            { value: "income", label: "Income" },
            { value: "expense", label: "Expense" },
          ].map((opt) => (
            <button
              key={opt.value}
              type="button"
              onClick={() => setType((prev) => (prev === opt.value ? "" : (opt.value as TypeChoice)))}
              className={`rounded-lg border px-3 py-2 text-sm font-semibold transition ${
                type === opt.value ? "border-blue-500 bg-blue-50 text-blue-700" : "border-slate-200 text-slate-700 hover:border-slate-300"
              }`}
            >
              {opt.label}
            </button>
          ))}
        </div>
        <p className="mt-1 text-xs text-slate-500">Chỉ chọn một loại; nhấn lại để bỏ chọn.</p>
      </div>

      <div className="flex justify-end gap-3">
        <button
          type="button"
          className="rounded-lg border border-slate-200 px-4 py-2 text-sm font-semibold text-slate-700 hover:bg-slate-50"
          onClick={() => {
            setChoice("all");
            setFrom("");
            setTo("");
            setType("");
          }}
        >
          Clear
        </button>
        <button
          type="button"
          className="rounded-lg bg-blue-600 px-4 py-2 text-sm font-semibold text-white shadow-sm transition hover:bg-blue-700 focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-blue-500"
          onClick={() => onApply({ choice, from, to, type })}
        >
          Apply
        </button>
      </div>
    </div>
  );
}
