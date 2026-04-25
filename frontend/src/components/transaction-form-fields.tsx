"use client";

import Link from "next/link";
import { Dispatch, KeyboardEvent, SetStateAction, useEffect, useMemo } from "react";
import { ArrowLeftRight } from "lucide-react";
import { useI18n } from "./i18n-provider";
import { formatNumberAmount } from "../lib/money-format";
import { getTransactionTypeIcon } from "../lib/transaction-type-icon";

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

function pillClass(selected: boolean, tone: TransactionType | "neutral") {
  if (!selected) {
    return "border-[var(--color-border-default)] bg-transparent text-[var(--color-text-base)]";
  }
  if (tone === "expense") {
    return "border-[var(--color-error-300)] bg-[var(--color-error-50)] text-[var(--color-error-900)]";
  }
  if (tone === "income") {
    return "border-[var(--color-success-200)] bg-[var(--color-success-50)] text-[var(--color-success-900)]";
  }
  return "border-[var(--color-info-300)] bg-[var(--color-info-50)] text-[var(--color-info-900)]";
}

export function TransactionFormFields({
  form,
  setForm,
  accounts,
  categories,
  className,
  showManageCategories = true,
}: Props) {
  const { t } = useI18n();
  const typeOptions: TransactionType[] = ["expense", "income", "transfer"];
  const availableCategories = useMemo(() => {
    if (form.type === "transfer") return [];
    return categories.filter((category) => (form.type === "income" ? category.type === "income" : category.type === "expense"));
  }, [categories, form.type]);
  const transferAccounts = useMemo(() => accounts.filter((account) => account.id !== form.accountId), [accounts, form.accountId]);
  const accountCurrency = (id?: string) => accounts.find((account) => account.id === id)?.currency || "";
  const amountColor =
    form.type === "expense"
      ? "var(--color-error-700)"
      : form.type === "income"
        ? "var(--color-success-600)"
        : "var(--color-info-700)";
  const amountSign = form.type === "expense" ? "−" : form.type === "income" ? "+" : null;
  const amountDisplay = form.amount ? formatNumberAmount(Number(form.amount || 0)) : "";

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
      // Ignore browsers that reject programmatic opening.
    }
  };

  const handleAmountKeyDown = (event: KeyboardEvent<HTMLInputElement>) => {
    if (event.key === "Enter") {
      const formElement = event.currentTarget.form;
      formElement?.requestSubmit();
    }
  };

  return (
    <div className={className}>
      <div className="grid grid-cols-3 border-b border-[var(--color-border-subtle)]">
        {typeOptions.map((option) => {
          const active = form.type === option;
          const tone = option === "expense" ? "expense" : option === "income" ? "income" : "transfer";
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
              className={`relative flex items-center justify-center gap-2 border-r border-[var(--color-border-subtle)] px-3 py-4 text-[13px] font-semibold transition last:border-r-0 ${
                active
                  ? tone === "expense"
                    ? "bg-[#fff0f0] text-[var(--color-error-700)]"
                    : tone === "income"
                      ? "bg-[#f0fdf4] text-[var(--color-success-700)]"
                      : "bg-[var(--color-info-50)] text-[var(--color-info-900)]"
                  : "bg-transparent text-[var(--color-text-muted)]"
              }`}
            >
              {active ? (
                <span
                  aria-hidden
                  className={`absolute bottom-0 left-[15%] right-[15%] h-0.5 rounded-full ${
                    tone === "expense"
                      ? "bg-[var(--color-error-700)]"
                      : tone === "income"
                        ? "bg-[var(--color-success-600)]"
                        : "bg-[var(--color-info-700)]"
                  }`}
                />
              ) : null}
              {(() => {
                const OptionIcon = getTransactionTypeIcon(option);
                return <OptionIcon className="h-4 w-4" strokeWidth={2.25} />;
              })()}
              <span>{t(`calendar.type.${option}`)}</span>
            </button>
          );
        })}
      </div>

      <div
        className="border-b border-[var(--color-border-subtle)] px-6 py-7 text-center"
        style={{
          background:
            form.type === "expense"
              ? "linear-gradient(180deg, #fff8f8 0%, #fff 60%)"
              : form.type === "income"
                ? "linear-gradient(180deg, #f5fdf7 0%, #fff 60%)"
                : "linear-gradient(180deg, var(--color-info-50) 0%, #fff 60%)",
        }}
      >
        <div className="mb-3 text-[11px] font-semibold uppercase tracking-[0.05em] text-[var(--color-text-muted)]">
          {`${t("transactions.modal.amount")}${accountCurrency(form.accountId) ? ` (${accountCurrency(form.accountId).toUpperCase()})` : ""}`}
        </div>
        <div className="flex items-center justify-center">
          {amountSign ? (
            <span
              className="mr-1 text-[32px] font-extrabold leading-none"
              style={{ color: form.amount ? amountColor : "var(--color-border-default)" }}
            >
              {amountSign}
            </span>
          ) : (
            <ArrowLeftRight
              className="mr-1 h-7 w-7"
              strokeWidth={2.5}
              style={{ color: form.amount ? amountColor : "var(--color-border-default)" }}
            />
          )}
          <input
            type="number"
            step="any"
            min="0"
            value={form.amount}
            onChange={(event) => setForm((prev) => ({ ...prev, amount: event.target.value }))}
            onKeyDown={handleAmountKeyDown}
            placeholder="0"
            className="w-full max-w-[340px] border-none bg-transparent text-center text-[44px] font-extrabold tracking-[-0.04em] outline-none placeholder:text-[var(--color-border-default)]"
            style={{ color: form.amount ? amountColor : "var(--color-border-default)" }}
          />
        </div>
        {amountDisplay ? <div className="mt-1.5 text-[13px] font-medium text-[var(--color-text-muted)]">{amountDisplay}</div> : null}
      </div>

      <div className="grid border-b border-[var(--color-border-subtle)] md:grid-cols-2">
        <div className="border-r border-[var(--color-border-subtle)] px-5 py-4">
          <label className="mb-1.5 block text-[11px] font-semibold uppercase tracking-[0.04em] text-[var(--color-text-muted)]">
            {t("transactions.modal.date")}
          </label>
          <input
            type="date"
            value={form.txnDate}
            onChange={(event) => setForm((prev) => ({ ...prev, txnDate: event.target.value }))}
            onClick={(event) => openNativeDatePicker(event.currentTarget)}
            className="w-full cursor-pointer border-none bg-transparent text-sm font-semibold text-[var(--color-text-base)] outline-none"
          />
        </div>
        <div className="px-5 py-4">
          <label className="mb-1.5 block text-[11px] font-semibold uppercase tracking-[0.04em] text-[var(--color-text-muted)]">
            {t("transactions.modal.note")}
          </label>
          <input
            type="text"
            value={form.note}
            onChange={(event) => setForm((prev) => ({ ...prev, note: event.target.value }))}
            placeholder={t("transactions.modal.notePlaceholder") || "Mô tả giao dịch..."}
            className="w-full border-none bg-transparent text-sm text-[var(--color-text-base)] outline-none placeholder:text-[var(--color-text-muted)]"
          />
        </div>
      </div>

      <div className="flex min-h-[52px] items-center border-b border-[var(--color-border-subtle)] px-5 py-1">
        <span className="w-[100px] shrink-0 text-[11px] font-semibold uppercase tracking-[0.04em] text-[var(--color-text-muted)]">
          {t("transactions.modal.account")}
        </span>
        <div className="flex flex-1 flex-wrap gap-2 py-2">
          {accounts.map((account) => {
            const selected = form.accountId === account.id;
            return (
              <button
                key={account.id}
                type="button"
                onClick={() =>
                  setForm((prev) => ({
                    ...prev,
                    accountId: account.id,
                    toAccountId: prev.toAccountId === account.id ? "" : prev.toAccountId,
                  }))
                }
                className={`rounded-full border px-3 py-1.5 text-xs font-semibold transition ${pillClass(selected, "transfer")}`}
              >
                {account.name}
              </button>
            );
          })}
        </div>
      </div>

      {form.type === "transfer" ? (
        <div className="flex items-start border-b border-[var(--color-border-subtle)] px-5 py-1">
          <span className="w-[100px] shrink-0 pt-3.5 text-[11px] font-semibold uppercase tracking-[0.04em] text-[var(--color-text-muted)]">
            {t("transactions.modal.toAccount")}
          </span>
          <div className="flex flex-1 flex-wrap gap-2 py-2">
            {transferAccounts.map((account) => {
              const selected = form.toAccountId === account.id;
              return (
                <button
                  key={account.id}
                  type="button"
                  onClick={() => setForm((prev) => ({ ...prev, toAccountId: account.id }))}
                  className={`rounded-full border px-3 py-1.5 text-xs font-semibold transition ${pillClass(selected, "transfer")}`}
                >
                  {account.name}
                </button>
              );
            })}
          </div>
        </div>
      ) : (
        <div className="flex items-start border-b border-[var(--color-border-subtle)] px-5 py-1">
          <div className="w-[100px] shrink-0 pt-3.5">
            <span className="text-[11px] font-semibold uppercase tracking-[0.04em] text-[var(--color-text-muted)]">
              {t("transactions.modal.category")}
            </span>
          </div>
          <div className="flex flex-1 flex-wrap gap-2 py-2">
            {availableCategories.map((category) => {
              const selected = form.categoryId === category.id;
              return (
                <button
                  key={category.id}
                  type="button"
                  onClick={() => setForm((prev) => ({ ...prev, categoryId: category.id }))}
                  className={`rounded-full border px-3 py-1.5 text-xs font-semibold transition ${pillClass(selected, form.type)}`}
                >
                  {category.name}
                </button>
              );
            })}
            {showManageCategories ? (
              <Link
                href="/categories"
                className="rounded-full border border-[var(--color-border-default)] px-3 py-1.5 text-xs font-semibold text-[var(--color-text-muted)] transition hover:bg-[var(--color-surface-muted)]"
              >
                Manage
              </Link>
            ) : null}
          </div>
        </div>
      )}
    </div>
  );
}
