"use client";

import Link from "next/link";
import {
  Dispatch,
  KeyboardEvent,
  SetStateAction,
  useCallback,
  useId,
  useMemo,
  useSyncExternalStore,
} from "react";
import { ArrowLeftRight } from "lucide-react";
import { buttonClassName } from "../../../components/ui/button";
import { useI18n } from "../../../components/i18n-provider";
import { cn } from "../../../lib/cn";
import { formatMoney, formatNumberAmount, getMoneyFractionDigits } from "../../../lib/money-format";
import { getTransactionTypeIcon } from "../../../lib/transaction-type-icon";
import type { AccountOption } from "../../accounts";
import type { CategoryOption } from "../../categories";
import type { TransactionType } from "../model";

export type TransactionFormModel = {
  type: TransactionType;
  accountId: string;
  toAccountId: string;
  categoryId: string;
  amount: string;
  txnDate: string;
  note: string;
};
export type TransactionFormFieldKey = "amount" | "accountId" | "toAccountId" | "categoryId";
export type TransactionFormErrors = Partial<Record<TransactionFormFieldKey, string>>;
export type TransactionAccountsState = "loading" | "error" | "ready";

type Props = {
  form: TransactionFormModel;
  setForm: Dispatch<SetStateAction<TransactionFormModel>>;
  accounts: AccountOption[];
  accountsState?: TransactionAccountsState;
  accountsErrorMessage?: string | null;
  categories: CategoryOption[];
  className?: string;
  showManageCategories?: boolean;
  errors?: TransactionFormErrors;
  preserveCategoryId?: string;
  variant?: "default" | "entry";
};

function pillClass(selected: boolean, tone: TransactionType | "neutral") {
  if (!selected) {
    return "border-[var(--color-border-default)] bg-transparent text-[var(--color-text-base)] hover:bg-[var(--color-surface-muted)]";
  }
  if (tone === "expense") {
    return "border-[var(--color-error-300)] bg-[var(--color-error-50)] text-[var(--color-error-900)]";
  }
  if (tone === "income") {
    return "border-[var(--color-success-200)] bg-[var(--color-success-50)] text-[var(--color-success-900)]";
  }
  return "border-[var(--color-info-300)] bg-[var(--color-info-50)] text-[var(--color-info-900)]";
}

function fieldBorder(error?: string) {
  return error ? "border-[var(--color-error-300)]" : "border-[var(--color-border-default)]";
}

export function TransactionFormFields({
  form,
  setForm,
  accounts,
  accountsState = "ready",
  accountsErrorMessage,
  categories,
  className,
  showManageCategories = true,
  errors = {},
  preserveCategoryId,
  variant = "default",
}: Props) {
  const { t } = useI18n();
  const accountNoticeId = useId();
  const accountErrorId = useId();
  const noActiveAccounts = accountsState === "ready" && accounts.length === 0;
  const typeOptions: TransactionType[] = ["expense", "income", "transfer"];
  const compactChoices = variant === "entry";
  const availableCategories = useMemo(() => {
    if (form.type === "transfer") return [];
    return categories.filter(
      (category) =>
        category.id === preserveCategoryId ||
        (form.type === "income" ? category.type === "income" : category.type === "expense"),
    );
  }, [categories, form.type, preserveCategoryId]);
  const transferAccounts = useMemo(
    () => accounts.filter((account) => account.id !== form.accountId),
    [accounts, form.accountId],
  );
  const accountCurrency = (id?: string) => accounts.find((account) => account.id === id)?.currency || "";
  const selectedCurrency = accountCurrency(form.accountId);
  const isZeroDecimal = selectedCurrency
    ? getMoneyFractionDigits("currency-default", selectedCurrency) === 0
    : false;
  const amountColor =
    form.type === "expense"
      ? "var(--color-error-700)"
      : form.type === "income"
        ? "var(--color-success-600)"
        : "var(--color-info-700)";
  const amountSign = form.type === "expense" ? "−" : form.type === "income" ? "+" : null;
  const amountDisplay = form.amount
    ? selectedCurrency
      ? formatMoney(Number(form.amount || 0), selectedCurrency)
      : formatNumberAmount(Number(form.amount || 0))
    : "";

  const subscribeDefaults = useCallback(
    (onStoreChange: () => void) => {
      void onStoreChange;
      if (accounts.length > 0) {
        setForm((prev) => {
          const nextAccountId = prev.accountId || accounts[0]?.id || "";
          const nextToAccountId = prev.toAccountId === nextAccountId ? "" : prev.toAccountId;
          if (nextAccountId === prev.accountId && nextToAccountId === prev.toAccountId) return prev;
          return { ...prev, accountId: nextAccountId, toAccountId: nextToAccountId };
        });
      }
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
      return () => {};
    },
    [accounts, availableCategories, setForm],
  );
  useSyncExternalStore(
    subscribeDefaults,
    () => null,
    () => null,
  );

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

  const renderError = (field: TransactionFormFieldKey, id?: string) => {
    const message = errors[field];
    if (!message) return null;
    return (
      <p id={id} className="mt-2 text-xs font-medium text-[var(--color-error-700)]" role="alert">
        {message}
      </p>
    );
  };

  const renderAccountStateNotice = () => {
    if (accountsState === "error") {
      return (
        <p
          id={accountNoticeId}
          className="mt-2 text-xs font-medium text-[var(--color-error-700)]"
          role="alert"
        >
          {accountsErrorMessage || t("transactions.errors.loadRefs")}
        </p>
      );
    }
    if (noActiveAccounts) {
      return (
        <div
          id={accountNoticeId}
          role="status"
          className="mt-2 flex flex-wrap items-center justify-between gap-2 rounded-xl border border-[var(--color-border-default)] bg-[var(--color-surface-muted)] px-3 py-2.5 text-xs text-[var(--color-text-base)]"
        >
          <span>{t("transactions.errors.noAccounts")}</span>
          <Link href="/accounts?create=1" className={buttonClassName({ variant: "secondary", size: "sm" })}>
            {t("transactions.modal.createAccount")}
          </Link>
        </div>
      );
    }
    return null;
  };

  const selectClass = (field: TransactionFormFieldKey) =>
    cn(
      "h-11 w-full min-w-0 rounded-lg border bg-[var(--color-surface-default)] px-3 text-sm font-semibold text-[var(--color-text-base)] outline-none transition focus:border-[var(--color-primary-500)] focus:ring-4 focus:ring-[var(--focus-ring)] disabled:cursor-not-allowed disabled:bg-[var(--color-surface-muted)] disabled:text-[var(--color-text-muted)]",
      fieldBorder(errors[field]),
    );

  const renderAccountChoices = () => {
    const hasAccountNotice = accountsState === "error" || noActiveAccounts;
    const accountFieldError = !noActiveAccounts ? errors.accountId : undefined;
    const accountDescribedBy =
      [hasAccountNotice ? accountNoticeId : null, accountFieldError ? accountErrorId : null]
        .filter(Boolean)
        .join(" ") || undefined;
    const emptyOptionLabel =
      accountsState === "loading"
        ? t("common.loading")
        : noActiveAccounts
          ? t("transactions.modal.noAccountsOption")
          : t("transactions.modal.account");

    if (compactChoices) {
      return (
        <div className="grid gap-2 px-5 py-4 md:grid-cols-[112px_minmax(0,1fr)] md:items-start">
          <label
            className="pt-2 text-xs font-semibold text-[var(--color-text-muted)]"
            htmlFor="transaction-account"
          >
            {t("transactions.modal.account")}
          </label>
          <div>
            <select
              id="transaction-account"
              value={form.accountId}
              onChange={(event) =>
                setForm((prev) => ({
                  ...prev,
                  accountId: event.target.value,
                  toAccountId: prev.toAccountId === event.target.value ? "" : prev.toAccountId,
                }))
              }
              disabled={accountsState !== "ready" || accounts.length === 0}
              aria-busy={accountsState === "loading" || undefined}
              aria-invalid={accountFieldError ? "true" : "false"}
              aria-describedby={accountDescribedBy}
              data-error-field={accountFieldError ? "accountId" : undefined}
              className={selectClass("accountId")}
            >
              {accountsState !== "ready" || accounts.length === 0 ? (
                <option value="">{emptyOptionLabel}</option>
              ) : null}
              {accounts.map((account) => (
                <option key={account.id} value={account.id}>
                  {account.name} {account.currency ? `(${account.currency.toUpperCase()})` : ""}
                </option>
              ))}
            </select>
            {renderAccountStateNotice()}
            {!noActiveAccounts ? renderError("accountId", accountErrorId) : null}
          </div>
        </div>
      );
    }

    return (
      <div className="flex min-h-[52px] items-center px-5 py-1">
        <span className="w-[100px] shrink-0 text-xs font-semibold text-[var(--color-text-muted)]">
          {t("transactions.modal.account")}
        </span>
        <div className="flex flex-1 flex-wrap gap-2 py-2">
          {accountsState === "loading" ? (
            <span className="text-xs text-[var(--color-text-muted)]">{t("common.loading")}</span>
          ) : null}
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
                className={`min-h-9 rounded-full border px-3 py-1.5 text-xs font-semibold transition ${pillClass(selected, "transfer")}`}
              >
                {account.name}
              </button>
            );
          })}
          {renderAccountStateNotice()}
          {!noActiveAccounts ? renderError("accountId", accountErrorId) : null}
        </div>
      </div>
    );
  };

  const renderTransferChoices = () => {
    if (compactChoices) {
      return (
        <div className="grid gap-2 px-5 py-4 md:grid-cols-[112px_minmax(0,1fr)] md:items-start">
          <label
            className="pt-2 text-xs font-semibold text-[var(--color-text-muted)]"
            htmlFor="transaction-to-account"
          >
            {t("transactions.modal.toAccount")}
          </label>
          <div>
            <select
              id="transaction-to-account"
              value={form.toAccountId}
              onChange={(event) => setForm((prev) => ({ ...prev, toAccountId: event.target.value }))}
              disabled={transferAccounts.length === 0}
              aria-invalid={Boolean(errors.toAccountId) || undefined}
              data-error-field={errors.toAccountId ? "toAccountId" : undefined}
              className={selectClass("toAccountId")}
            >
              <option value="">{t("transactions.modal.toAccountPlaceholder")}</option>
              {transferAccounts.map((account) => (
                <option key={account.id} value={account.id}>
                  {account.name} {account.currency ? `(${account.currency.toUpperCase()})` : ""}
                </option>
              ))}
            </select>
            {renderError("toAccountId")}
          </div>
        </div>
      );
    }

    return (
      <div className="flex items-start px-5 py-1">
        <span className="w-[100px] shrink-0 pt-3.5 text-xs font-semibold text-[var(--color-text-muted)]">
          {t("transactions.modal.toAccount")}
        </span>
        <div className="flex flex-1 flex-wrap gap-2 py-2">
          {transferAccounts.map((account) => {
            const selected = form.toAccountId === account.id;
            return (
              <button
                key={account.id}
                type="button"
                aria-pressed={selected}
                onClick={() => setForm((prev) => ({ ...prev, toAccountId: account.id }))}
                className={`min-h-9 rounded-full border px-3 py-1.5 text-xs font-semibold transition ${pillClass(selected, "transfer")}`}
              >
                {account.name}
              </button>
            );
          })}
          {renderError("toAccountId")}
        </div>
      </div>
    );
  };

  const renderCategoryChoices = () => {
    if (compactChoices) {
      return (
        <div className="grid gap-2 px-5 py-4 md:grid-cols-[112px_minmax(0,1fr)] md:items-start">
          <label
            className="pt-2 text-xs font-semibold text-[var(--color-text-muted)]"
            htmlFor="transaction-category"
          >
            {t("transactions.modal.category")}
          </label>
          <div>
            <div className="flex gap-2">
              <select
                id="transaction-category"
                value={form.categoryId}
                onChange={(event) => setForm((prev) => ({ ...prev, categoryId: event.target.value }))}
                disabled={availableCategories.length === 0}
                aria-invalid={Boolean(errors.categoryId) || undefined}
                data-error-field={errors.categoryId ? "categoryId" : undefined}
                className={selectClass("categoryId")}
              >
                <option value="">{t("transactions.modal.categoryPlaceholder")}</option>
                {availableCategories.map((category) => (
                  <option key={category.id} value={category.id}>
                    {category.name}
                  </option>
                ))}
              </select>
              {showManageCategories ? (
                <Link
                  href="/categories"
                  className="inline-flex h-11 shrink-0 items-center justify-center rounded-lg border border-[var(--color-border-default)] px-3 text-xs font-semibold text-[var(--color-text-muted)] transition hover:bg-[var(--color-surface-muted)] focus-visible:outline-none focus-visible:ring-4 focus-visible:ring-[var(--focus-ring)]"
                >
                  {t("transactions.modal.manageCategories")}
                </Link>
              ) : null}
            </div>
            {renderError("categoryId")}
          </div>
        </div>
      );
    }

    return (
      <div className="flex items-start px-5 py-1">
        <div className="w-[100px] shrink-0 pt-3.5">
          <span className="text-xs font-semibold text-[var(--color-text-muted)]">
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
                aria-pressed={selected}
                onClick={() => setForm((prev) => ({ ...prev, categoryId: category.id }))}
                className={`min-h-9 rounded-full border px-3 py-1.5 text-xs font-semibold transition ${pillClass(selected, form.type)}`}
              >
                {category.name}
              </button>
            );
          })}
          {showManageCategories ? (
            <Link
              href="/categories"
              className="inline-flex min-h-9 items-center rounded-full border border-[var(--color-border-default)] px-3 py-1.5 text-xs font-semibold text-[var(--color-text-muted)] transition hover:bg-[var(--color-surface-muted)] focus-visible:outline-none focus-visible:ring-4 focus-visible:ring-[var(--focus-ring)]"
            >
              {t("transactions.modal.manageCategories")}
            </Link>
          ) : null}
          {renderError("categoryId")}
        </div>
      </div>
    );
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
              aria-pressed={active}
              onClick={() =>
                setForm((prev) => ({
                  ...prev,
                  type: option,
                  toAccountId: option === "transfer" ? prev.toAccountId : "",
                }))
              }
              className={`relative flex min-h-12 items-center justify-center gap-2 border-r border-[var(--color-border-subtle)] px-3 py-3 text-[13px] font-semibold transition last:border-r-0 focus-visible:outline-none focus-visible:ring-4 focus-visible:ring-[var(--focus-ring)] ${
                active
                  ? tone === "expense"
                    ? "bg-[var(--color-error-50)] text-[var(--color-error-700)]"
                    : tone === "income"
                      ? "bg-[var(--color-success-50)] text-[var(--color-success-700)]"
                      : "bg-[var(--color-info-50)] text-[var(--color-info-900)]"
                  : "bg-transparent text-[var(--color-text-muted)] hover:bg-[var(--color-surface-muted)]"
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

      <div className="border-b border-[var(--color-border-subtle)] bg-[var(--color-surface-default)] px-5 py-7 text-center sm:px-6">
        <label
          htmlFor="transaction-amount"
          className="mb-3 block text-xs font-semibold text-[var(--color-text-muted)]"
        >
          {`${t("transactions.modal.amount")}${accountCurrency(form.accountId) ? ` (${accountCurrency(form.accountId).toUpperCase()})` : ""}`}
        </label>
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
            id="transaction-amount"
            type="number"
            step={isZeroDecimal ? "1" : "0.01"}
            min="0"
            inputMode={isZeroDecimal ? "numeric" : "decimal"}
            value={form.amount}
            onChange={(event) => setForm((prev) => ({ ...prev, amount: event.target.value }))}
            onKeyDown={handleAmountKeyDown}
            placeholder="0"
            aria-invalid={Boolean(errors.amount) || undefined}
            data-error-field={errors.amount ? "amount" : undefined}
            className="w-full max-w-[340px] border-none bg-transparent text-center text-[44px] font-extrabold outline-none placeholder:text-[var(--color-border-default)] max-[420px]:text-[38px]"
            style={{ color: form.amount ? amountColor : "var(--color-border-default)" }}
          />
        </div>
        {amountDisplay ? (
          <div className="mt-1.5 text-[13px] font-medium text-[var(--color-text-muted)]">{amountDisplay}</div>
        ) : null}
        {renderError("amount")}
      </div>

      <div className="grid border-b border-[var(--color-border-subtle)] md:grid-cols-2">
        <div className="border-b border-[var(--color-border-subtle)] px-5 py-4 md:border-b-0 md:border-r">
          <label
            htmlFor="transaction-date"
            className="mb-1.5 block text-xs font-semibold text-[var(--color-text-muted)]"
          >
            {t("transactions.modal.date")}
          </label>
          <input
            id="transaction-date"
            type="date"
            value={form.txnDate}
            onChange={(event) => setForm((prev) => ({ ...prev, txnDate: event.target.value }))}
            onClick={(event) => openNativeDatePicker(event.currentTarget)}
            className="h-9 w-full cursor-pointer border-none bg-transparent text-sm font-semibold text-[var(--color-text-base)] outline-none"
          />
        </div>
        <div className="px-5 py-4">
          <label
            htmlFor="transaction-note"
            className="mb-1.5 block text-xs font-semibold text-[var(--color-text-muted)]"
          >
            {t("transactions.modal.note")}
          </label>
          <input
            id="transaction-note"
            type="text"
            value={form.note}
            onChange={(event) => setForm((prev) => ({ ...prev, note: event.target.value }))}
            placeholder={t("transactions.modal.notePlaceholder")}
            className="h-9 w-full border-none bg-transparent text-sm text-[var(--color-text-base)] outline-none placeholder:text-[var(--color-text-muted)]"
          />
        </div>
      </div>

      <div className="divide-y divide-[var(--color-border-subtle)]">
        {renderAccountChoices()}
        {form.type === "transfer" ? renderTransferChoices() : renderCategoryChoices()}
      </div>
    </div>
  );
}
