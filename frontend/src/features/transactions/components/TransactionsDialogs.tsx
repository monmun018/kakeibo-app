"use client";

import { Dialog, Transition } from "@headlessui/react";
import { Dispatch, Fragment, FormEvent, SetStateAction } from "react";
import { Trash2, X } from "lucide-react";
import { useI18n } from "../../../components/i18n-provider";
import { formatMoney, getMoneyFractionDigits } from "../../../lib/money-format";
import type { AccountOption } from "../../accounts";
import type { CategoryOption } from "../../categories";
import type { Transaction, TransactionType } from "../model";
import { TransactionsFilter, type TransactionFilterChoice } from "./TransactionsFilter";

export type TransactionLegacyFormState = {
  type: TransactionType;
  accountId: string;
  toAccountId: string;
  categoryId: string;
  amount: string;
  currency: string;
  occurredAt: string;
  note: string;
};

export type TransactionsDeleteDialogProps = {
  pendingDeleteTxn: Transaction | null;
  onClose: () => void;
  onConfirm: () => void;
  deleting: boolean;
  defaultLocale: string;
  accountName: (id?: string) => string;
  categoryName: (id?: string) => string;
  accountCurrency: (id?: string) => string;
};

export function TransactionsDeleteDialog({
  pendingDeleteTxn,
  onClose,
  onConfirm,
  deleting,
  defaultLocale,
  accountName,
  categoryName,
  accountCurrency,
}: TransactionsDeleteDialogProps) {
  const { t } = useI18n();

  return (
    <Transition show={!!pendingDeleteTxn} as={Fragment}>
      <Dialog onClose={onClose} className="relative z-50">
        <Transition.Child
          as={Fragment}
          enter="transition-opacity ease-out duration-200"
          enterFrom="opacity-0"
          enterTo="opacity-100"
          leave="transition-opacity ease-in duration-150"
          leaveFrom="opacity-100"
          leaveTo="opacity-0"
        >
          <div className="fixed inset-0 bg-black/40 backdrop-blur-xs" aria-hidden="true" />
        </Transition.Child>
        <div className="fixed inset-0 flex items-center justify-center p-4">
          <Transition.Child
            as={Fragment}
            enter="transition ease-out duration-200 transform"
            enterFrom="opacity-0 scale-95"
            enterTo="opacity-100 scale-100"
            leave="transition ease-in duration-150 transform"
            leaveFrom="opacity-100 scale-100"
            leaveTo="opacity-0 scale-95"
          >
            <Dialog.Panel className="relative w-full max-w-md rounded-2xl border border-[var(--color-border-default)] bg-[var(--color-surface-default)] p-6 shadow-xl">
              <button
                type="button"
                onClick={onClose}
                className="absolute top-5 right-5 flex h-9 w-9 items-center justify-center rounded-full border border-[var(--color-border-subtle)] bg-[var(--color-surface-muted)] text-[var(--color-text-muted)] hover:bg-[var(--color-border-default)] hover:text-[var(--color-text-strong)] transition active:scale-95"
                title={t("common.close") || "Close"}
                aria-label={t("common.close") || "Close"}
              >
                <X className="h-4 w-4 stroke-[2.5]" />
              </button>

              <div className="flex items-start gap-3.5">
                <div className="flex h-11 w-11 shrink-0 items-center justify-center rounded-2xl border border-red-200/60 bg-red-50 text-red-600">
                  <Trash2 className="h-5 w-5 stroke-[2]" />
                </div>
                <div className="flex-1 pr-8">
                  <Dialog.Title className="text-lg font-bold text-[var(--color-text-strong)]">
                    {t("transactions.confirm.deleteTitle")}
                  </Dialog.Title>
                  <Dialog.Description className="mt-1 text-sm text-[var(--color-text-muted)]">
                    {t("transactions.confirm.deleteDescription")}
                  </Dialog.Description>
                </div>
              </div>

              {pendingDeleteTxn ? (
                <div className="mt-4 rounded-xl border border-[var(--color-border-subtle)] bg-[var(--color-surface-muted)]/60 p-3.5 space-y-2">
                  <div className="flex items-baseline justify-between gap-3">
                    <span className="font-semibold text-sm text-[var(--color-text-strong)] truncate">
                      {pendingDeleteTxn.note?.trim() ||
                        pendingDeleteTxn.counterpartyName?.trim() ||
                        (pendingDeleteTxn.type === "transfer"
                          ? `${accountName(pendingDeleteTxn.accountId)} → ${accountName(pendingDeleteTxn.toAccountId)}`
                          : categoryName(pendingDeleteTxn.categoryId) ||
                            accountName(pendingDeleteTxn.accountId))}
                    </span>
                    <span
                      className={`text-base font-bold tabular-nums shrink-0 ${
                        pendingDeleteTxn.type === "income"
                          ? "text-[var(--color-success-600)]"
                          : pendingDeleteTxn.type === "transfer"
                            ? "text-[var(--color-primary-600)]"
                            : "text-[var(--color-error-700)]"
                      }`}
                    >
                      {pendingDeleteTxn.type === "income"
                        ? "+"
                        : pendingDeleteTxn.type === "transfer"
                          ? ""
                          : "-"}
                      {formatMoney(
                        Math.abs(pendingDeleteTxn.amount ?? 0),
                        pendingDeleteTxn.currency || accountCurrency(pendingDeleteTxn.accountId) || "VND",
                        { locale: defaultLocale },
                      )}
                    </span>
                  </div>
                  <div className="flex flex-wrap items-center gap-x-2.5 gap-y-1 text-xs text-[var(--color-text-muted)]">
                    <span>{pendingDeleteTxn.txnDate}</span>
                    <span>•</span>
                    <span>{accountName(pendingDeleteTxn.accountId)}</span>
                    {pendingDeleteTxn.categoryId && pendingDeleteTxn.type !== "transfer" ? (
                      <>
                        <span>•</span>
                        <span className="inline-flex items-center rounded-md bg-[var(--color-surface-default)] px-1.5 py-0.5 font-medium border border-[var(--color-border-subtle)]">
                          {categoryName(pendingDeleteTxn.categoryId)}
                        </span>
                      </>
                    ) : null}
                  </div>
                </div>
              ) : null}

              <div className="mt-5 flex justify-end gap-3">
                <button
                  type="button"
                  onClick={onClose}
                  className="rounded-lg border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-4 py-2 text-sm font-semibold text-[var(--color-text-base)] hover:bg-[var(--color-surface-muted)] transition"
                >
                  {t("common.cancel")}
                </button>
                <button
                  type="button"
                  onClick={onConfirm}
                  disabled={deleting}
                  className="inline-flex items-center gap-1.5 rounded-lg bg-[var(--color-error-700)] px-4 py-2 text-sm font-semibold text-white hover:bg-[var(--color-error-800)] disabled:opacity-50 transition shadow-xs"
                >
                  <Trash2 className="h-4 w-4" />
                  <span>{t("transactions.confirm.deleteAction")}</span>
                </button>
              </div>
            </Dialog.Panel>
          </Transition.Child>
        </div>
      </Dialog>
    </Transition>
  );
}

export type TransactionsFilterDialogProps = {
  open: boolean;
  onClose: () => void;
  initialChoice: TransactionFilterChoice;
  initialFrom: string;
  initialTo: string;
  initialType: "" | TransactionType;
  initialCategoryId: string;
  initialAccountId: string;
  onApply: (filters: {
    choice: TransactionFilterChoice;
    from: string;
    to: string;
    type: "" | TransactionType;
    categoryId: string;
    accountId: string;
  }) => void;
};

export function TransactionsFilterDialog({
  open,
  onClose,
  initialChoice,
  initialFrom,
  initialTo,
  initialType,
  initialCategoryId,
  initialAccountId,
  onApply,
}: TransactionsFilterDialogProps) {
  const { t } = useI18n();

  return (
    <Transition show={open} as={Fragment}>
      <Dialog onClose={onClose} className="relative z-50">
        <Transition.Child
          as={Fragment}
          enter="transition-opacity ease-out duration-200"
          enterFrom="opacity-0"
          enterTo="opacity-100"
          leave="transition-opacity ease-in duration-150"
          leaveFrom="opacity-100"
          leaveTo="opacity-0"
        >
          <div className="fixed inset-0 bg-black/40 backdrop-blur-xs" aria-hidden="true" />
        </Transition.Child>
        <div className="fixed inset-0 overflow-y-auto">
          <div className="flex min-h-full items-center justify-center p-4">
            <Transition.Child
              as={Fragment}
              enter="transition ease-out duration-200 transform"
              enterFrom="opacity-0 scale-95"
              enterTo="opacity-100 scale-100"
              leave="transition ease-in duration-150 transform"
              leaveFrom="opacity-100 scale-100"
              leaveTo="opacity-0 scale-95"
            >
              <Dialog.Panel className="w-full max-w-lg rounded-2xl border border-[var(--color-border-default)] bg-[var(--color-surface-default)] p-6 shadow-xl">
                <div className="flex items-start justify-between gap-4">
                  <div>
                    <Dialog.Title className="text-lg font-bold text-[var(--color-text-strong)]">
                      {t("transactions.filters.title")}
                    </Dialog.Title>
                    <Dialog.Description className="text-sm text-[var(--color-text-muted)]">
                      {t("transactions.filters.description")}
                    </Dialog.Description>
                  </div>
                  <button
                    type="button"
                    onClick={onClose}
                    aria-label={t("common.close") || "Close"}
                    title={t("common.close") || "Close"}
                    className="flex h-9 w-9 shrink-0 items-center justify-center rounded-full border border-[var(--color-border-subtle)] bg-[var(--color-surface-muted)] text-[var(--color-text-muted)] transition hover:bg-[var(--color-border-default)] hover:text-[var(--color-text-strong)] focus-visible:outline-none focus-visible:ring-4 focus-visible:ring-[var(--focus-ring)] active:scale-95"
                  >
                    <X className="h-4 w-4 stroke-[2.5]" aria-hidden="true" />
                  </button>
                </div>

                <div className="mt-4">
                  <TransactionsFilter
                    initialChoice={initialChoice}
                    initialFrom={initialFrom}
                    initialTo={initialTo}
                    initialType={initialType}
                    initialCategoryId={initialCategoryId}
                    initialAccountId={initialAccountId}
                    onApply={onApply}
                  />
                </div>
              </Dialog.Panel>
            </Transition.Child>
          </div>
        </div>
      </Dialog>
    </Transition>
  );
}

export type TransactionsFormDialogProps = {
  open: boolean;
  onClose: () => void;
  editing: Transaction | null;
  form: TransactionLegacyFormState;
  setForm: Dispatch<SetStateAction<TransactionLegacyFormState>>;
  accounts: AccountOption[];
  categories: CategoryOption[];
  accountCurrency: (id?: string) => string;
  error: string | null;
  submitting: boolean;
  onSubmit: (e: FormEvent) => void;
};

export function TransactionsFormDialog({
  open,
  onClose,
  editing,
  form,
  setForm,
  accounts,
  categories,
  accountCurrency,
  error,
  submitting,
  onSubmit,
}: TransactionsFormDialogProps) {
  const { t } = useI18n();
  const typeOptions: TransactionType[] = ["expense", "income", "transfer"];

  return (
    <Transition show={open} as={Fragment}>
      <Dialog onClose={onClose} className="relative z-50">
        <Transition.Child
          as={Fragment}
          enter="transition-opacity ease-out duration-200"
          enterFrom="opacity-0"
          enterTo="opacity-100"
          leave="transition-opacity ease-in duration-150"
          leaveFrom="opacity-100"
          leaveTo="opacity-0"
        >
          <div className="fixed inset-0 bg-black/40 backdrop-blur-xs" aria-hidden="true" />
        </Transition.Child>

        <div className="fixed inset-0 overflow-y-auto">
          <div className="flex min-h-full items-center justify-center p-4">
            <Transition.Child
              as={Fragment}
              enter="transition ease-out duration-200 transform"
              enterFrom="opacity-0 scale-95"
              enterTo="opacity-100 scale-100"
              leave="transition ease-in duration-150 transform"
              leaveFrom="opacity-100 scale-100"
              leaveTo="opacity-0 scale-95"
            >
              <Dialog.Panel className="w-full max-w-3xl rounded-2xl border border-[var(--color-border-default)] bg-[var(--color-surface-default)] p-6 shadow-xl">
                <Dialog.Title className="text-xl font-bold text-[var(--color-text-strong)]">
                  {editing ? t("transactions.editTitle") : t("transactions.new")}
                </Dialog.Title>
                <Dialog.Description className="text-sm text-[var(--color-text-muted)]">
                  {editing ? t("transactions.editDescription") : t("transactions.createDescription")}
                </Dialog.Description>

                <form className="mt-4 grid gap-4 md:grid-cols-2" onSubmit={onSubmit}>
                  <label className="flex flex-col gap-2">
                    <span className="text-sm font-semibold text-[var(--color-text-strong)]">
                      {t("transactions.type") || t("transactions.modal.type")}
                    </span>
                    <select
                      value={form.type}
                      onChange={(e) => {
                        const nextType = e.target.value as TransactionType;
                        const firstMatch = categories.find((c) =>
                          nextType === "income" ? c.type === "income" : c.type === "expense",
                        );
                        setForm((f) => ({
                          ...f,
                          type: nextType,
                          categoryId: nextType === "transfer" ? "" : firstMatch?.id || "",
                        }));
                      }}
                      className="rounded-lg border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-3 py-2 text-[var(--color-text-strong)] shadow-sm outline-none focus:border-[var(--color-primary-400)] focus:ring-2 focus:ring-[var(--focus-ring)]"
                    >
                      {typeOptions.map((tOpt) => (
                        <option key={tOpt} value={tOpt}>
                          {tOpt}
                        </option>
                      ))}
                    </select>
                  </label>

                  <label className="flex flex-col gap-2">
                    <span className="text-sm font-semibold text-[var(--color-text-strong)]">
                      {t("transactions.account") || t("transactions.modal.account")}
                    </span>
                    <select
                      value={form.accountId}
                      onChange={(e) => {
                        const nextAccountId = e.target.value;
                        setForm((f) => ({
                          ...f,
                          accountId: nextAccountId,
                          currency: accountCurrency(nextAccountId) || "",
                          toAccountId: f.toAccountId === nextAccountId ? "" : f.toAccountId,
                        }));
                      }}
                      className="rounded-lg border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-3 py-2 text-[var(--color-text-strong)] shadow-sm outline-none focus:border-[var(--color-primary-400)] focus:ring-2 focus:ring-[var(--focus-ring)]"
                      required
                    >
                      <option value="">Select account</option>
                      {accounts
                        .filter((a) => !a.archivedAt || a.id === form.accountId)
                        .map((a) => (
                          <option key={a.id} value={a.id}>
                            {a.name}
                          </option>
                        ))}
                    </select>
                  </label>

                  {form.type === "transfer" && (
                    <label className="flex flex-col gap-2">
                      <span className="text-sm font-semibold text-[var(--color-text-strong)]">
                        {t("transactions.toAccount") || t("transactions.modal.toAccount")}
                      </span>
                      <select
                        value={form.toAccountId}
                        onChange={(e) => setForm((f) => ({ ...f, toAccountId: e.target.value }))}
                        className="rounded-lg border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-3 py-2 text-[var(--color-text-strong)] shadow-sm outline-none focus:border-[var(--color-primary-400)] focus:ring-2 focus:ring-[var(--focus-ring)]"
                      >
                        <option value="">{t("transactions.modal.toAccountPlaceholder")}</option>
                        {accounts
                          .filter(
                            (a) => a.id !== form.accountId && (!a.archivedAt || a.id === form.toAccountId),
                          )
                          .map((a) => (
                            <option key={a.id} value={a.id}>
                              {a.name}
                            </option>
                          ))}
                      </select>
                    </label>
                  )}

                  {form.type !== "transfer" && (
                    <label className="flex flex-col gap-2">
                      <span className="text-sm font-semibold text-[var(--color-text-strong)]">
                        {t("transactions.category") || t("transactions.modal.category")}
                      </span>
                      <select
                        value={form.categoryId}
                        onChange={(e) => setForm((f) => ({ ...f, categoryId: e.target.value }))}
                        className="rounded-lg border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-3 py-2 text-[var(--color-text-strong)] shadow-sm outline-none focus:border-[var(--color-primary-400)] focus:ring-2 focus:ring-[var(--focus-ring)]"
                      >
                        <option value="">{t("transactions.modal.categoryPlaceholder")}</option>
                        {categories
                          .filter((c) =>
                            form.type === "income" ? c.type === "income" : c.type === "expense",
                          )
                          .map((c) => (
                            <option key={c.id} value={c.id}>
                              {c.name}
                            </option>
                          ))}
                      </select>
                    </label>
                  )}

                  <label className="flex flex-col gap-2">
                    <span className="text-sm font-semibold text-[var(--color-text-strong)]">
                      {t("transactions.amount") || t("transactions.modal.amount")}
                    </span>
                    <input
                      type="number"
                      step={
                        getMoneyFractionDigits("currency-default", accountCurrency(form.accountId)) === 0
                          ? "1"
                          : "0.01"
                      }
                      inputMode={
                        getMoneyFractionDigits("currency-default", accountCurrency(form.accountId)) === 0
                          ? "numeric"
                          : "decimal"
                      }
                      value={form.amount}
                      onChange={(e) => setForm((f) => ({ ...f, amount: e.target.value }))}
                      required
                      className="rounded-lg border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-3 py-2 text-[var(--color-text-strong)] shadow-sm outline-none focus:border-[var(--color-primary-400)] focus:ring-2 focus:ring-[var(--focus-ring)]"
                    />
                  </label>

                  <label className="flex flex-col gap-2">
                    <span className="text-sm font-semibold text-[var(--color-text-strong)]">
                      {t("transactions.currency")}
                    </span>
                    <div className="rounded-lg border border-[var(--color-border-default)] bg-[var(--color-surface-muted)] px-3 py-2 text-[var(--color-text-strong)] shadow-sm">
                      {accountCurrency(form.accountId) || "—"}
                    </div>
                  </label>

                  <label className="flex flex-col gap-2">
                    <span className="text-sm font-semibold text-[var(--color-text-strong)]">
                      {t("transactions.date") || t("transactions.modal.date")}
                    </span>
                    <input
                      type="date"
                      value={form.occurredAt}
                      onChange={(e) => setForm((f) => ({ ...f, occurredAt: e.target.value }))}
                      required
                      className="rounded-lg border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-3 py-2 text-[var(--color-text-strong)] shadow-sm outline-none focus:border-[var(--color-primary-400)] focus:ring-2 focus:ring-[var(--focus-ring)]"
                    />
                  </label>

                  <label className="flex flex-col gap-2 md:col-span-2">
                    <span className="text-sm font-semibold text-[var(--color-text-strong)]">
                      {t("transactions.note") || t("transactions.modal.note")}
                    </span>
                    <textarea
                      value={form.note}
                      onChange={(e) => setForm((f) => ({ ...f, note: e.target.value }))}
                      rows={3}
                      className="rounded-lg border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-3 py-2 text-[var(--color-text-strong)] shadow-sm outline-none focus:border-[var(--color-primary-400)] focus:ring-2 focus:ring-[var(--focus-ring)]"
                    />
                  </label>

                  {error && (
                    <div className="md:col-span-2 rounded-lg border border-[var(--color-error-200)] bg-[var(--color-error-50)] px-3 py-2 text-sm text-[var(--color-error-800)]">
                      {error}
                    </div>
                  )}

                  <div className="md:col-span-2 flex justify-end gap-3">
                    <button
                      type="button"
                      className="rounded-lg border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-4 py-2 text-sm font-semibold text-[var(--color-text-base)] hover:bg-[var(--color-surface-muted)]"
                      onClick={onClose}
                    >
                      {t("common.cancel")}
                    </button>
                    <button
                      type="submit"
                      disabled={submitting}
                      className="rounded-lg bg-[var(--color-primary-800)] px-4 py-2 text-sm font-semibold text-[var(--color-text-inverse)] shadow-sm transition hover:bg-[var(--color-primary-900)] disabled:cursor-not-allowed disabled:opacity-70"
                    >
                      {submitting
                        ? editing
                          ? t("transactions.buttons.saving")
                          : t("transactions.buttons.creating")
                        : editing
                          ? t("transactions.buttons.save")
                          : t("transactions.buttons.create")}
                    </button>
                  </div>
                </form>
              </Dialog.Panel>
            </Transition.Child>
          </div>
        </div>
      </Dialog>
    </Transition>
  );
}
