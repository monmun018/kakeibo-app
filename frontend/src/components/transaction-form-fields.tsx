"use client";

import Link from "next/link";
import { Dispatch, SetStateAction, useEffect, useMemo } from "react";
import { ArrowLeftRight, Banknote, Receipt } from "lucide-react";
import { useI18n } from "./i18n-provider";
import { getCategoryIcon } from "../lib/category-icons";
import { Badge } from "./ui/badge";
import { Surface } from "./ui/surface";
import { TextField, TextareaField } from "./ui/field";
import { cn } from "../lib/cn";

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
      ? "border-[var(--color-error-200)] bg-[var(--color-error-50)]"
    : form.type === "income"
        ? "border-[var(--color-success-200)] bg-[var(--color-success-50)]"
        : "border-[var(--color-info-200)] bg-[var(--color-info-50)]";

  const selectableCardClass = (selected: boolean) =>
    cn(
      "flex items-center gap-3 rounded-[var(--radius-md)] border px-3 py-3 text-left text-sm font-semibold transition-[background-color,border-color,transform,box-shadow,color] duration-150 ease-out",
      "focus-visible:outline-none focus-visible:ring-4 focus-visible:ring-[var(--focus-ring)] active:translate-y-px",
      selected
        ? "border-[var(--color-primary-300)] bg-[var(--color-primary-50)] text-[var(--color-primary-900)] shadow-[var(--shadow-card)]"
        : "border-[var(--color-border-default)] bg-[var(--color-surface-default)] text-[var(--color-text-base)] hover:bg-[var(--color-surface-muted)] hover:border-[var(--color-border-strong)]",
    );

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
        <div className="relative grid h-14 w-full grid-cols-3 overflow-hidden rounded-[var(--radius-lg)] border border-[var(--color-border-default)] bg-[var(--color-surface-muted)] p-1.5 shadow-[inset_0_1px_0_rgba(255,255,255,0.9)]">
          <span
            aria-hidden
            className={`pointer-events-none absolute left-1.5 top-1.5 h-11 w-[calc((100%-0.75rem)/3)] rounded-[14px] border shadow-[var(--shadow-card)] transition-[transform,background-color,border-color] duration-300 ease-out ${activeIndicatorTone}`}
            style={{ transform: `translateX(calc(${activeTypeIndex} * 100%))` }}
          />
          {typeOptions.map((option) => {
            const active = form.type === option;
            const tone =
              option === "expense"
                ? active
                  ? "text-[var(--color-error-800)]"
                  : "text-[var(--color-error-700)] hover:bg-[var(--color-error-50)]"
                : option === "income"
                  ? active
                    ? "text-[var(--color-success-800)]"
                    : "text-[var(--color-success-800)] hover:bg-[var(--color-success-50)]"
                  : active
                    ? "text-[var(--color-info-800)]"
                    : "text-[var(--color-info-800)] hover:bg-[var(--color-info-50)]";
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
                className={`relative z-10 h-11 rounded-[14px] px-3 text-sm font-semibold capitalize transition-[background-color,color,transform,filter] duration-200 ease-out focus-visible:outline-none focus-visible:ring-4 focus-visible:ring-[var(--focus-ring)] active:translate-y-px active:scale-[0.985] active:duration-100 ${tone}`}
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
        <TextField
          label={t("transactions.modal.date")}
          type="date"
          value={form.txnDate}
          onChange={(event) => setForm((prev) => ({ ...prev, txnDate: event.target.value }))}
          onClick={(event) => openNativeDatePicker(event.currentTarget)}
          controlClassName="cursor-pointer"
          required
        />

        <TextField
          label={`${t("transactions.modal.amount")}${accountCurrency(form.accountId) ? ` (${accountCurrency(form.accountId).toUpperCase()})` : ""}`}
          type="number"
          step="any"
          min="0"
          value={form.amount}
          onChange={(event) => setForm((prev) => ({ ...prev, amount: event.target.value }))}
          required
        />

        <Surface className="md:col-span-2" variant="raised" padding="sm">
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
                    className={selectableCardClass(selected)}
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
                    <Badge tone={selected ? "primary" : "neutral"} className="shrink-0">
                      {account.currency.toUpperCase()}
                    </Badge>
                  </button>
                );
              })}
            </div>
          ) : (
            <div className="mt-3 rounded-[var(--radius-md)] border border-dashed border-[var(--color-border-strong)] bg-[var(--color-surface-default)] px-4 py-3 text-sm text-[var(--color-text-muted)]">
              No account found.
            </div>
          )}
        </Surface>

        {form.type === "transfer" ? (
          <Surface className="md:col-span-2" variant="raised" padding="sm">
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
                      className={selectableCardClass(selected)}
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
                      <Badge tone={selected ? "primary" : "neutral"} className="shrink-0">
                        {account.currency.toUpperCase()}
                      </Badge>
                  </button>
                );
              })}
            </div>
          ) : (
            <div className="mt-3 rounded-[var(--radius-md)] border border-dashed border-[var(--color-border-strong)] bg-[var(--color-surface-default)] px-4 py-3 text-sm text-[var(--color-text-muted)]">
              No destination account available.
            </div>
          )}
          </Surface>
        ) : (
          <Surface className="md:col-span-2" variant="raised" padding="sm">
            <div className="mb-2 flex items-center justify-between gap-2">
              <span className="text-sm font-semibold text-slate-800">{t("transactions.modal.category")}</span>
              {showManageCategories && (
                <Link
                  href="/categories"
                  className="rounded-xl border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-3 py-1.5 text-xs font-semibold text-[var(--color-text-base)] hover:bg-[var(--color-surface-muted)]"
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
                      className={selectableCardClass(selected)}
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
              <div className="rounded-[var(--radius-md)] border border-dashed border-[var(--color-border-strong)] bg-[var(--color-surface-default)] px-4 py-3 text-sm text-[var(--color-text-muted)]">
                No category found for this type. Use Edit to add one.
              </div>
            )}
          </Surface>
        )}

        <TextareaField
          label={t("transactions.modal.note")}
          value={form.note}
          onChange={(event) => setForm((prev) => ({ ...prev, note: event.target.value }))}
          rows={3}
          wrapperClassName="md:col-span-2"
        />
      </div>
    </>
  );
}
