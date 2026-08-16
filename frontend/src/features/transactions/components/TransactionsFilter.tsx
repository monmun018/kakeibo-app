"use client";

import { useEffect, useState } from "react";
import { useI18n } from "../../../components/i18n-provider";

type FilterChoice = "all" | "1m" | "3m" | "custom";
type TypeChoice = "" | "income" | "expense" | "transfer";

type Props = {
  initialChoice: FilterChoice;
  initialFrom: string;
  initialTo: string;
  initialType: TypeChoice;
  onApply: (params: { choice: FilterChoice; from: string; to: string; type: TypeChoice }) => void;
};

export function TransactionsFilter({ initialChoice, initialFrom, initialTo, initialType, onApply }: Props) {
  const { t } = useI18n();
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
        <p className="text-sm font-semibold text-[var(--color-text-strong)]">{t("filters.time")}</p>
        <div className="mt-2 grid gap-2 sm:grid-cols-2">
          {[
            { value: "all", label: t("filters.all") },
            { value: "1m", label: t("filters.last1Month") },
            { value: "3m", label: t("filters.last3Months") },
            { value: "custom", label: t("filters.customRange") },
          ].map((opt) => (
            <button
              key={opt.value}
              type="button"
              onClick={() => setChoice(opt.value as FilterChoice)}
              className={`rounded-[12px] border px-3 py-2 text-sm font-semibold transition ${
                choice === opt.value
                  ? "border-[var(--color-primary-300)] bg-[var(--color-primary-50)] text-[var(--color-primary-900)]"
                  : "border-[var(--color-border-default)] bg-[var(--color-surface-default)] text-[var(--color-text-base)] hover:border-[var(--color-border-strong)]"
              }`}
            >
              {opt.label}
            </button>
          ))}
        </div>
        {choice === "custom" && (
          <div className="mt-3 grid gap-3 sm:grid-cols-2">
            <label className="flex flex-col gap-1 text-sm text-[var(--color-text-base)]">
              <span>{t("filters.from")}</span>
              <input
                type="date"
                value={from}
                onChange={(e) => setFrom(e.target.value)}
                className="rounded-[12px] border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-3 py-2 text-sm text-[var(--color-text-strong)] shadow-[var(--shadow-soft)] outline-none focus:border-[var(--color-primary-500)] focus:ring-2 focus:ring-[var(--focus-ring)]"
              />
            </label>
            <label className="flex flex-col gap-1 text-sm text-[var(--color-text-base)]">
              <span>{t("filters.to")}</span>
              <input
                type="date"
                value={to}
                onChange={(e) => setTo(e.target.value)}
                className="rounded-[12px] border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-3 py-2 text-sm text-[var(--color-text-strong)] shadow-[var(--shadow-soft)] outline-none focus:border-[var(--color-primary-500)] focus:ring-2 focus:ring-[var(--focus-ring)]"
              />
            </label>
          </div>
        )}
      </div>

      <div>
        <p className="text-sm font-semibold text-[var(--color-text-strong)]">{t("filters.type")}</p>
        <div className="mt-2 flex flex-wrap gap-2">
          {[
            { value: "income", label: t("calendar.type.income") },
            { value: "expense", label: t("calendar.type.expense") },
            { value: "transfer", label: "Chuyển khoản" },
          ].map((opt) => (
            <button
              key={opt.value}
              type="button"
              onClick={() => setType((prev) => (prev === opt.value ? "" : (opt.value as TypeChoice)))}
              className={`rounded-[12px] border px-3 py-2 text-sm font-semibold transition ${
                type === opt.value
                  ? "border-[var(--color-primary-300)] bg-[var(--color-primary-50)] text-[var(--color-primary-900)]"
                  : "border-[var(--color-border-default)] bg-[var(--color-surface-default)] text-[var(--color-text-base)] hover:border-[var(--color-border-strong)]"
              }`}
            >
              {opt.label}
            </button>
          ))}
        </div>
        <p className="mt-1 text-xs text-[var(--color-text-muted)]">{t("filters.singleTypeHint")}</p>
      </div>

      <div className="flex justify-end gap-3">
        <button
          type="button"
          className="rounded-[12px] border border-[var(--color-border-default)] px-4 py-2 text-sm font-semibold text-[var(--color-text-base)] hover:bg-[var(--color-surface-muted)]"
          onClick={() => {
            setChoice("all");
            setFrom("");
            setTo("");
            setType("");
          }}
        >
          {t("filters.clear")}
        </button>
        <button
          type="button"
          className="rounded-[12px] bg-[linear-gradient(135deg,var(--color-primary-800)_0%,var(--color-primary-500)_100%)] px-4 py-2 text-sm font-semibold text-white shadow-[var(--shadow-button-primary)] transition hover:brightness-[0.98] focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[var(--color-primary-500)]"
          onClick={() => onApply({ choice, from, to, type })}
        >
          {t("filters.apply")}
        </button>
      </div>
    </div>
  );
}
