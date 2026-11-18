"use client";

import { Dialog, Transition } from "@headlessui/react";
import { Dispatch, Fragment, FormEvent, ReactNode, SetStateAction } from "react";
import { Trash2, X } from "lucide-react";
import { Button } from "../../../components/button";
import { useI18n } from "../../../components/i18n-provider";
import { formatMoney } from "../../../lib/money-format";
import type { Account } from "../../accounts";
import type { Category } from "../../categories";
import {
  TransactionDetailView,
  TransactionEditorForm,
  type Transaction,
  type TransactionAccountsState,
  type TransactionFormErrors,
  type TransactionFormModel,
} from "../../transactions";
import type { CalendarDayItem } from "../model";

export type CalendarMobileReviewDialogProps = {
  open: boolean;
  onClose: () => void;
  editing: CalendarDayItem | null;
  editForm: TransactionFormModel;
  setEditForm: Dispatch<SetStateAction<TransactionFormModel>>;
  editErrors: TransactionFormErrors;
  editError: string | null;
  editingSaving: boolean;
  onSubmitEdit: (event: FormEvent<HTMLFormElement>) => void;
  onCancelEdit: () => void;
  selectedReviewTxn: Transaction | null;
  onClearSelectedReviewTxn: () => void;
  selectedDateObj: Date;
  locale: string;
  accounts: Account[];
  categories: Category[];
  calendarCurrency?: string;
  resolveAccountName: (id?: string) => string;
  resolveCategoryName: (id?: string) => string;
  resolveAccountCurrency: (id?: string) => string;
  onEditFromDetail: (txn: Transaction) => void;
  onDeleteFromDetail: (txn: Transaction) => void;
  dayDetailNode: ReactNode;
};

export function CalendarMobileReviewDialog({
  open,
  onClose,
  editing,
  editForm,
  setEditForm,
  editErrors,
  editError,
  editingSaving,
  onSubmitEdit,
  onCancelEdit,
  selectedReviewTxn,
  onClearSelectedReviewTxn,
  selectedDateObj,
  locale,
  accounts,
  categories,
  calendarCurrency,
  resolveAccountName,
  resolveCategoryName,
  resolveAccountCurrency,
  onEditFromDetail,
  onDeleteFromDetail,
  dayDetailNode,
}: CalendarMobileReviewDialogProps) {
  const { t } = useI18n();

  return (
    <Transition show={open} as={Fragment}>
      <Dialog as="div" className="relative z-50" onClose={onClose}>
        <Transition.Child
          as={Fragment}
          enter="ease-out duration-200"
          enterFrom="opacity-0"
          enterTo="opacity-100"
          leave="ease-in duration-150"
          leaveFrom="opacity-100"
          leaveTo="opacity-0"
        >
          <div className="fixed inset-0 bg-black/40 backdrop-blur-xs" />
        </Transition.Child>

        <div className="fixed inset-0 overflow-hidden">
          <div className="flex min-h-full items-stretch justify-center">
            <Transition.Child
              as={Fragment}
              enter="ease-out duration-200"
              enterFrom="opacity-0 translate-y-4 sm:translate-y-0 sm:scale-95"
              enterTo="opacity-100 translate-y-0 sm:scale-100"
              leave="ease-in duration-150"
              leaveFrom="opacity-100 translate-y-0 sm:scale-100"
              leaveTo="opacity-0 translate-y-4 sm:translate-y-0 sm:scale-95"
            >
              <Dialog.Panel
                data-ui="calendar-mobile-review-surface"
                className="flex min-h-dvh w-full max-w-full flex-col overflow-hidden bg-[var(--color-surface-default)] shadow-xl"
              >
                <div
                  data-ui="calendar-mobile-review-header"
                  className="calendar-mobile-review-header flex items-center justify-between border-b border-[var(--color-border-subtle)]"
                >
                  <Dialog.Title className="text-[15px] font-bold text-[var(--color-text-strong)]">
                    {editing
                      ? t("calendar.edit.title") || t("transactions.review.edit")
                      : selectedReviewTxn
                        ? t("transactions.review.title") || "Transaction details"
                        : selectedDateObj.toLocaleDateString(locale, {
                            weekday: "short",
                            month: "short",
                            day: "numeric",
                          })}
                  </Dialog.Title>
                  <button
                    type="button"
                    onClick={onClose}
                    className="inline-flex h-11 w-11 items-center justify-center rounded-[10px] text-[var(--color-text-muted)] hover:bg-[var(--color-surface-muted)] focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[var(--focus-ring)]"
                    aria-label={t("common.close") || "Close"}
                  >
                    <X className="h-4 w-4" />
                  </button>
                </div>
                <div
                  data-ui="calendar-mobile-review-content"
                  className="calendar-mobile-review-content min-h-0 flex-1 overflow-hidden"
                >
                  {editing ? (
                    <TransactionEditorForm
                      form={editForm}
                      setForm={setEditForm}
                      accounts={accounts}
                      categories={categories}
                      preserveCategoryId={editing.categoryId}
                      errors={editErrors}
                      errorMessage={editError}
                      submitting={editingSaving}
                      onSubmit={onSubmitEdit}
                      onCancel={onCancelEdit}
                      submitLabel={t("transactions.buttons.save")}
                      submittingLabel={t("common.saving")}
                      className="h-full overflow-y-auto pb-4"
                    />
                  ) : selectedReviewTxn ? (
                    <TransactionDetailView
                      transaction={selectedReviewTxn}
                      accountName={resolveAccountName}
                      categoryName={resolveCategoryName}
                      accountCurrency={resolveAccountCurrency}
                      currency={calendarCurrency}
                      locale={locale}
                      onBack={onClearSelectedReviewTxn}
                      onEdit={onEditFromDetail}
                      onDelete={onDeleteFromDetail}
                    />
                  ) : (
                    dayDetailNode
                  )}
                </div>
              </Dialog.Panel>
            </Transition.Child>
          </div>
        </div>
      </Dialog>
    </Transition>
  );
}

export type CalendarCreateDialogProps = {
  open: boolean;
  onClose: () => void;
  form: TransactionFormModel;
  setForm: Dispatch<SetStateAction<TransactionFormModel>>;
  accounts: Account[];
  accountsState?: TransactionAccountsState;
  accountsErrorMessage?: string | null;
  categories: Category[];
  submitting: boolean;
  errorMessage: string | null;
  onSubmit: (event: FormEvent) => void;
};

export function CalendarCreateDialog({
  open,
  onClose,
  form,
  setForm,
  accounts,
  accountsState = "ready",
  accountsErrorMessage,
  categories,
  submitting,
  errorMessage,
  onSubmit,
}: CalendarCreateDialogProps) {
  const { t } = useI18n();

  return (
    <Transition show={open} as={Fragment}>
      <Dialog as="div" className="relative z-50" onClose={onClose}>
        <Transition.Child
          as={Fragment}
          enter="ease-out duration-200"
          enterFrom="opacity-0"
          enterTo="opacity-100"
          leave="ease-in duration-150"
          leaveFrom="opacity-100"
          leaveTo="opacity-0"
        >
          <div className="fixed inset-0 bg-black/40 backdrop-blur-xs" />
        </Transition.Child>

        <div className="fixed inset-0 overflow-y-auto p-4 sm:p-6">
          <div className="flex min-h-full items-end justify-center sm:items-center">
            <Transition.Child
              as={Fragment}
              enter="ease-out duration-200"
              enterFrom="opacity-0 translate-y-4 sm:translate-y-0 sm:scale-95"
              enterTo="opacity-100 translate-y-0 sm:scale-100"
              leave="ease-in duration-150"
              leaveFrom="opacity-100 translate-y-0 sm:scale-100"
              leaveTo="opacity-0 translate-y-4 sm:translate-y-0 sm:scale-95"
            >
              <Dialog.Panel className="w-full max-w-lg overflow-hidden rounded-[24px] border border-[var(--color-border-default)] bg-[var(--color-surface-default)] p-6 shadow-xl">
                <div className="flex items-center justify-between border-b border-[var(--color-border-subtle)] pb-4">
                  <Dialog.Title className="text-[17px] font-bold text-[var(--color-text-strong)]">
                    {t("nav.addTransaction")} ({form.txnDate})
                  </Dialog.Title>
                  <button
                    type="button"
                    onClick={onClose}
                    className="inline-flex h-8 w-8 items-center justify-center rounded-[10px] text-[var(--color-text-muted)] hover:bg-[var(--color-surface-muted)]"
                  >
                    <X className="h-4 w-4" />
                  </button>
                </div>

                <TransactionEditorForm
                  form={form}
                  setForm={setForm}
                  accounts={accounts}
                  accountsState={accountsState}
                  accountsErrorMessage={accountsErrorMessage}
                  categories={categories}
                  onSubmit={onSubmit}
                  onCancel={onClose}
                  submitting={submitting}
                  errorMessage={errorMessage}
                  submitLabel={t("common.save")}
                  submittingLabel={t("common.saving")}
                />
              </Dialog.Panel>
            </Transition.Child>
          </div>
        </div>
      </Dialog>
    </Transition>
  );
}

export type CalendarDeleteDialogProps = {
  pendingDeleteTxn: CalendarDayItem | null;
  onClose: () => void;
  onConfirm: () => void;
  locale: string;
  resolveAccountName: (id?: string) => string;
  resolveCategoryName: (id?: string) => string;
};

export function CalendarDeleteDialog({
  pendingDeleteTxn,
  onClose,
  onConfirm,
  locale,
  resolveAccountName,
  resolveCategoryName,
}: CalendarDeleteDialogProps) {
  const { t } = useI18n();

  return (
    <Transition show={Boolean(pendingDeleteTxn)} as={Fragment}>
      <Dialog as="div" className="relative z-50" onClose={onClose}>
        <Transition.Child
          as={Fragment}
          enter="ease-out duration-200"
          enterFrom="opacity-0"
          enterTo="opacity-100"
          leave="ease-in duration-150"
          leaveFrom="opacity-100"
          leaveTo="opacity-0"
        >
          <div className="fixed inset-0 bg-black/40 backdrop-blur-xs" />
        </Transition.Child>

        <div className="fixed inset-0 overflow-y-auto p-4 sm:p-6">
          <div className="flex min-h-full items-end justify-center sm:items-center">
            <Transition.Child
              as={Fragment}
              enter="ease-out duration-200"
              enterFrom="opacity-0 translate-y-4 sm:translate-y-0 sm:scale-95"
              enterTo="opacity-100 translate-y-0 sm:scale-100"
              leave="ease-in duration-150"
              leaveFrom="opacity-100 translate-y-0 sm:scale-100"
              leaveTo="opacity-0 translate-y-4 sm:translate-y-0 sm:scale-95"
            >
              <Dialog.Panel className="relative w-full max-w-md overflow-hidden rounded-[24px] border border-[var(--color-border-default)] bg-[var(--color-surface-default)] p-6 shadow-xl">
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
                    <p className="mt-1 text-sm text-[var(--color-text-muted)]">
                      {t("transactions.confirm.deleteDescription")}
                    </p>
                  </div>
                </div>

                {pendingDeleteTxn ? (
                  <div className="mt-4 rounded-xl border border-[var(--color-border-subtle)] bg-[var(--color-surface-muted)]/60 p-3.5 space-y-2">
                    <div className="flex items-baseline justify-between gap-3">
                      <span className="font-semibold text-sm text-[var(--color-text-strong)] truncate">
                        {pendingDeleteTxn.note?.trim() ||
                          (pendingDeleteTxn.type === "transfer"
                            ? `${resolveAccountName(pendingDeleteTxn.accountId)} → ${resolveAccountName(pendingDeleteTxn.toAccountId)}`
                            : resolveCategoryName(pendingDeleteTxn.categoryId) ||
                              resolveAccountName(pendingDeleteTxn.accountId))}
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
                          pendingDeleteTxn.currency || "VND",
                          { locale },
                        )}
                      </span>
                    </div>
                    <div className="flex flex-wrap items-center gap-x-2.5 gap-y-1 text-xs text-[var(--color-text-muted)]">
                      <span>{pendingDeleteTxn.txnDate}</span>
                      <span>•</span>
                      <span>{resolveAccountName(pendingDeleteTxn.accountId)}</span>
                      {pendingDeleteTxn.categoryId && pendingDeleteTxn.type !== "transfer" ? (
                        <>
                          <span>•</span>
                          <span className="inline-flex items-center rounded-md bg-[var(--color-surface-default)] px-1.5 py-0.5 font-medium border border-[var(--color-border-subtle)]">
                            {resolveCategoryName(pendingDeleteTxn.categoryId)}
                          </span>
                        </>
                      ) : null}
                    </div>
                  </div>
                ) : null}

                <div className="mt-6 flex items-center justify-end gap-2">
                  <Button type="button" variant="secondary" onClick={onClose}>
                    {t("common.cancel")}
                  </Button>
                  <Button
                    type="button"
                    variant="danger"
                    leftIcon={<Trash2 className="h-4 w-4" />}
                    onClick={onConfirm}
                  >
                    {t("transactions.confirm.deleteAction")}
                  </Button>
                </div>
              </Dialog.Panel>
            </Transition.Child>
          </div>
        </div>
      </Dialog>
    </Transition>
  );
}
