"use client";

import Link from "next/link";
import { Dispatch, SetStateAction, useEffect, useMemo } from "react";
import { ArrowLeftRight, Banknote, Receipt } from "lucide-react";
import { useI18n } from "./i18n-provider";
import { getCategoryIcon } from "../lib/category-icons";

export type TransactionType = "income" | "expense" | "transfer";
export type TransactionFormAccount = { id: string; name: string; currency: string; icon?: string; color?: string };
export type TransactionFormCategory = { id: string; name: string; type: "income" | "expense"; icon?: string; color?: string };
export type TransactionFormModel = {
  type: TransactionType;
  accountId: string;
  toAccountId: string;
  categoryId: string;
  amount: string;
  txnDate: string;
  note: string;
};

type Props = {
  form: TransactionFormModel;
  setForm: Dispatch<SetStateAction<TransactionFormModel>>;
  accounts: TransactionFormAccount[];
  categories: TransactionFormCategory[];
  className?: string;
  showManageCategories?: boolean;
};

export function TransactionFormFields({
  form,
  setForm,
  accounts,
  categories,
  className = "grid gap-4 md:grid-cols-2",
  showManageCategories = true,
}: Props) {
  const { t } = useI18n();

  const accountCurrency = (id?: string) => accounts.find((account) => account.id === id)?.currency || "";
  const typeOptions: TransactionType[] = ["expense", "income", "transfer"];
  const activeTypeIndex = typeOptions.findIndex((option) => option === form.type);
  const availableCategories = useMemo(() => {
    if (form.type === "transfer") return [];
    return categories.filter((category) => (form.type === "income" ? category.type === "income" : category.type === "expense"));
  }, [categories, form.type]);
  const transferAccounts = useMemo(() => accounts.filter((account) => account.id !== form.accountId), [accounts, form.accountId]);
  const activeIndicatorTone =
    form.type === "expense"
      ? "border-rose-200/90 bg-rose-100/70"
      : form.type === "income"
        ? "border-emerald-200/90 bg-emerald-100/70"
        : "border-blue-200/90 bg-blue-100/70";

  useEffect(() => {
    if (accounts.length === 0) return;
    setForm((prev) => {
      const nextAccountId = prev.accountId || accounts[0]?.id || "";
      const nextToAccountId = prev.toAccountId === nextAccountId ? "" : prev.toAccountId;
      if (nextAccountId === prev.accountId && nextToAccountId === prev.toAccountId) return prev;
      return { ...prev, accountId: nextAccountId, toAccountId: nextToAccountId };
    });
  }, [accounts, setForm]);

  useEffect(() => {
    setForm((prev) => {
      if (prev.type === "transfer") {
        if (!prev.categoryId) return prev;
        return { ...prev, categoryId: "" };
      }
      const exists = availableCategories.some((category) => category.id === prev.categoryId);
      const nextCategoryId = exists ? prev.categoryId : availableCategories[0]?.id || "";
      if (nextCategoryId === prev.categoryId) return prev;
      return { ...prev, categoryId: nextCategoryId };
    });
  }, [availableCategories, setForm]);

  const openNativeDatePicker = (input: HTMLInputElement) => {
    const picker = input as HTMLInputElement & { showPicker?: () => void };
    if (typeof picker.showPicker !== "function") return;
    try {
      picker.showPicker();
    } catch {
      // Some browsers block picker invocation outside a trusted gesture.
    }
  };

  return (
    <>
      <div className="w-full">
        <div className="relative grid h-14 w-full grid-cols-3 overflow-hidden rounded-2xl border border-[color:var(--border-soft)] bg-[rgba(255,255,255,0.7)] p-1.5 shadow-[inset_0_1px_0_rgba(255,255,255,0.8)]">
          <span
            aria-hidden
            className={`pointer-events-none absolute left-1.5 top-1.5 h-11 w-[calc((100%-0.75rem)/3)] rounded-[14px] border shadow-[0_10px_24px_rgba(15,23,42,0.08)] backdrop-blur-[1px] transition-[transform,background-color,border-color] duration-300 ease-out ${activeIndicatorTone}`}
            style={{ transform: `translateX(calc(${activeTypeIndex} * 100%))` }}
          />
          {typeOptions.map((option) => {
            const active = form.type === option;
            const tone =
              option === "expense"
                ? active
                  ? "text-rose-700"
                  : "text-rose-600 hover:bg-rose-50/70"
                : option === "income"
                  ? active
                    ? "text-emerald-700"
                    : "text-emerald-700 hover:bg-emerald-50/70"
                  : active
                    ? "text-blue-700"
                    : "text-blue-700 hover:bg-blue-50/70";
            return (
              <button
                key={option}
                type="button"
                onClick={() =>
                  setForm((prev) => ({
                    ...prev,
                    type: option,
                    toAccountId: option === "transfer" ? prev.toAccountId : "",
                  }))
                }
                className={`relative z-10 h-11 rounded-[14px] px-3 text-sm font-semibold capitalize transition-[background-color,color,transform,filter] duration-200 ease-out focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[var(--brand)] active:translate-y-px active:scale-[0.985] active:duration-100 ${tone}`}
                aria-label={t(`calendar.type.${option}`)}
              >
                <span className="inline-flex items-center gap-1.5 whitespace-nowrap">
                  {option === "expense" && <Receipt className="h-4 w-4" />}
                  {option === "income" && <Banknote className="h-4 w-4" />}
                  {option === "transfer" && <ArrowLeftRight className="h-4 w-4" />}
                  <span>{t(`calendar.type.${option}`)}</span>
                </span>
              </button>
            );
          })}
        </div>
      </div>

      <div className={className}>
        <label className="block">
          <span className="text-xs font-semibold uppercase tracking-[0.16em] text-slate-500">{t("transactions.modal.date")}</span>
          <input
            type="date"
            value={form.txnDate}
            onChange={(event) => setForm((prev) => ({ ...prev, txnDate: event.target.value }))}
            onClick={(event) => openNativeDatePicker(event.currentTarget)}
            className="mt-2 w-full cursor-pointer rounded-2xl border border-[color:var(--border-soft)] bg-white/90 px-4 py-3 text-sm text-slate-800 outline-none transition focus:border-[var(--brand)] focus:ring-4 focus:ring-[var(--brand-soft)]"
            required
          />
        </label>

        <label className="block">
          <span className="text-xs font-semibold uppercase tracking-[0.16em] text-slate-500">
            {t("transactions.modal.amount")}
            {accountCurrency(form.accountId) ? ` (${accountCurrency(form.accountId).toUpperCase()})` : ""}
          </span>
          <input
            type="number"
            step="any"
            min="0"
            value={form.amount}
            onChange={(event) => setForm((prev) => ({ ...prev, amount: event.target.value }))}
            className="mt-2 w-full rounded-2xl border border-[color:var(--border-soft)] bg-white/90 px-4 py-3 text-sm text-slate-800 outline-none transition focus:border-[var(--brand)] focus:ring-4 focus:ring-[var(--brand-soft)]"
            required
          />
        </label>

        <div className="md:col-span-2 rounded-[28px] border border-[color:var(--border-soft)] bg-[linear-gradient(180deg,rgba(255,255,255,0.8),rgba(248,250,252,0.96))] p-4 shadow-[0_14px_32px_rgba(15,23,42,0.04)]">
          <span className="text-sm font-semibold text-slate-800">{t("transactions.modal.account")}</span>
          {accounts.length > 0 ? (
            <div className="mt-3 grid grid-cols-1 gap-2 sm:grid-cols-2 xl:grid-cols-3">
              {accounts.map((account) => {
                const selected = form.accountId === account.id;
                return (
                  <button
                    key={account.id}
                    type="button"
                    aria-pressed={selected}
                    onClick={() =>
                      setForm((prev) => ({
                        ...prev,
                        accountId: account.id,
                        toAccountId: prev.toAccountId === account.id ? "" : prev.toAccountId,
                      }))
                    }
                    className={`flex items-center gap-3 rounded-2xl border px-3 py-3 text-left text-sm font-semibold transition-[background-color,transform,filter,box-shadow] duration-200 ease-out focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[var(--brand)] active:translate-y-px active:scale-[0.985] active:duration-100 ${
                      selected
                        ? "border-[color:var(--brand-soft)] bg-[linear-gradient(135deg,rgba(40,84,232,0.12),rgba(255,255,255,0.98))] text-[var(--brand-strong)] shadow-[0_14px_28px_rgba(40,84,232,0.08)]"
                        : "border-slate-200/80 bg-white/95 text-slate-700 hover:bg-slate-50"
                    }`}
                  >
                    <span
                      className="inline-flex h-9 w-9 shrink-0 items-center justify-center rounded-xl border border-slate-200 bg-white"
                      style={{ backgroundColor: account.color ? `${account.color}1A` : "#f8fafc" }}
                    >
                      {(() => {
                        const Icon = getCategoryIcon(account.icon || "wallet");
                        return <Icon className="h-4 w-4" style={{ color: account.color || "#64748b" }} />;
                      })()}
                    </span>
                    <span className="min-w-0 flex-1 truncate">{account.name}</span>
                    <span className="shrink-0 rounded-full bg-slate-100 px-2 py-1 text-[11px] font-semibold text-slate-500">{account.currency.toUpperCase()}</span>
                  </button>
                );
              })}
            </div>
          ) : (
            <div className="mt-3 rounded-2xl border border-dashed border-slate-300 bg-white px-4 py-3 text-sm text-slate-600">No account found.</div>
          )}
        </div>

        {form.type === "transfer" ? (
          <div className="md:col-span-2 rounded-[28px] border border-[color:var(--border-soft)] bg-[linear-gradient(180deg,rgba(255,255,255,0.8),rgba(248,250,252,0.96))] p-4 shadow-[0_14px_32px_rgba(15,23,42,0.04)]">
            <span className="text-sm font-semibold text-slate-800">{t("transactions.modal.toAccount")}</span>
            {transferAccounts.length > 0 ? (
              <div className="mt-3 grid grid-cols-1 gap-2 sm:grid-cols-2 xl:grid-cols-3">
                {transferAccounts.map((account) => {
                  const selected = form.toAccountId === account.id;
                  return (
                    <button
                      key={account.id}
                      type="button"
                      aria-pressed={selected}
                      onClick={() => setForm((prev) => ({ ...prev, toAccountId: account.id }))}
                      className={`flex items-center gap-3 rounded-2xl border px-3 py-3 text-left text-sm font-semibold transition-[background-color,transform,filter,box-shadow] duration-200 ease-out focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[var(--brand)] active:translate-y-px active:scale-[0.985] active:duration-100 ${
                        selected
                          ? "border-[color:var(--brand-soft)] bg-[linear-gradient(135deg,rgba(40,84,232,0.12),rgba(255,255,255,0.98))] text-[var(--brand-strong)] shadow-[0_14px_28px_rgba(40,84,232,0.08)]"
                          : "border-slate-200/80 bg-white/95 text-slate-700 hover:bg-slate-50"
                      }`}
                    >
                      <span
                        className="inline-flex h-9 w-9 shrink-0 items-center justify-center rounded-xl border border-slate-200 bg-white"
                        style={{ backgroundColor: account.color ? `${account.color}1A` : "#f8fafc" }}
                      >
                        {(() => {
                          const Icon = getCategoryIcon(account.icon || "wallet");
                          return <Icon className="h-4 w-4" style={{ color: account.color || "#64748b" }} />;
                        })()}
                      </span>
                      <span className="min-w-0 flex-1 truncate">{account.name}</span>
                      <span className="shrink-0 rounded-full bg-slate-100 px-2 py-1 text-[11px] font-semibold text-slate-500">{account.currency.toUpperCase()}</span>
                  </button>
                );
              })}
            </div>
          ) : (
            <div className="mt-3 rounded-2xl border border-dashed border-slate-300 bg-white px-4 py-3 text-sm text-slate-600">
              No destination account available.
            </div>
          )}
          </div>
        ) : (
          <div className="md:col-span-2 rounded-[28px] border border-[color:var(--border-soft)] bg-[linear-gradient(180deg,rgba(255,255,255,0.8),rgba(248,250,252,0.96))] p-4 shadow-[0_14px_32px_rgba(15,23,42,0.04)]">
            <div className="mb-2 flex items-center justify-between gap-2">
              <span className="text-sm font-semibold text-slate-800">{t("transactions.modal.category")}</span>
              {showManageCategories && (
                <Link
                  href="/categories"
                  className="rounded-xl border border-slate-200 bg-white px-3 py-1.5 text-xs font-semibold text-slate-700 hover:bg-slate-50"
                >
                  Manage
                </Link>
              )}
            </div>
            {availableCategories.length > 0 ? (
              <div className="grid grid-cols-1 gap-2 sm:grid-cols-2 xl:grid-cols-3">
                {availableCategories.map((category) => {
                  const selected = form.categoryId === category.id;
                  return (
                    <button
                      key={category.id}
                      type="button"
                      aria-pressed={selected}
                      onClick={() => setForm((prev) => ({ ...prev, categoryId: category.id }))}
                      className={`flex items-center gap-3 rounded-2xl border px-3 py-3 text-left text-sm font-semibold transition-[background-color,transform,filter,box-shadow] duration-200 ease-out focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[var(--brand)] active:translate-y-px active:scale-[0.985] active:duration-100 ${
                        selected
                          ? "border-[color:var(--brand-soft)] bg-[linear-gradient(135deg,rgba(40,84,232,0.12),rgba(255,255,255,0.98))] text-[var(--brand-strong)] shadow-[0_14px_28px_rgba(40,84,232,0.08)]"
                          : "border-slate-200/80 bg-white/95 text-slate-700 hover:bg-slate-50"
                      }`}
                    >
                      <span
                        className="inline-flex h-9 w-9 items-center justify-center rounded-xl border border-slate-200 bg-white text-base leading-none"
                        style={{ backgroundColor: category.color ? `${category.color}1A` : "#f8fafc" }}
                      >
                        {(() => {
                          const Icon = getCategoryIcon(category.icon);
                          return <Icon className="h-4 w-4" style={{ color: category.color || "#64748b" }} />;
                        })()}
                      </span>
                      <span className="truncate">{category.name}</span>
                    </button>
                  );
                })}
              </div>
            ) : (
              <div className="rounded-2xl border border-dashed border-slate-300 bg-white px-4 py-3 text-sm text-slate-600">
                No category found for this type. Use Edit to add one.
              </div>
            )}
          </div>
        )}

        <label className="block md:col-span-2">
          <span className="text-xs font-semibold uppercase tracking-[0.16em] text-slate-500">{t("transactions.modal.note")}</span>
          <textarea
            value={form.note}
            onChange={(event) => setForm((prev) => ({ ...prev, note: event.target.value }))}
            rows={3}
            className="mt-2 w-full rounded-[24px] border border-[color:var(--border-soft)] bg-white/90 px-4 py-3 text-sm text-slate-800 outline-none transition focus:border-[var(--brand)] focus:ring-4 focus:ring-[var(--brand-soft)]"
          />
        </label>
      </div>
    </>
  );
}
