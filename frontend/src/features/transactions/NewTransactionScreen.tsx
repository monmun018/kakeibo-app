"use client";

import { extractErrorMessage } from "../../lib/api-error";

import { Dispatch, FormEvent, SetStateAction, useCallback, useMemo, useState } from "react";
import { AlertTriangle, CheckCircle2, Info, Loader2, RotateCcw, Sparkles, X } from "lucide-react";
import { Button } from "../../components/button";
import { ProtectedShell } from "../../components/protected-shell";
import { useI18n } from "../../components/i18n-provider";
import { useNotification } from "../../components/notification-provider";
import { usePageHeader } from "../../hooks/use-page-header";
import { useAccounts, type AccountOption } from "../accounts";
import { useCategories, type CategoryOption } from "../categories";
import {
  TransactionFormFields,
  type TransactionAccountsState,
  type TransactionFormErrors,
  type TransactionFormFieldKey,
  type TransactionFormModel,
} from "./components/TransactionFormFields";
import type { TransactionType } from "./model";
import { useCreateTransactionMutation } from "./queries";
import { formatMoney, getMoneyFractionDigits } from "../../lib/money-format";
import { getTransactionTypeIcon } from "../../lib/transaction-type-icon";
import { toDateInputValue } from "../../lib/date-utils";
import { createTransactionFormSchema } from "../../lib/form-schemas";

type RapidCaptureState = "processing" | "saved" | "error";

type RapidCaptureItem = {
  id: string;
  type: TransactionType;
  accountId: string;
  toAccountId: string;
  categoryId: string;
  amount: number;
  currency: string;
  note: string;
  txnDate: string;
  saveState: RapidCaptureState;
  error: string | null;
  createdAt: number;
};

type TxnInput = Pick<
  TransactionFormModel,
  "type" | "accountId" | "toAccountId" | "categoryId" | "amount" | "txnDate" | "note"
>;

const RECENT_CAPTURE_LIMIT = 10;
const FIELD_FOCUS_ORDER: TransactionFormFieldKey[] = ["amount", "accountId", "toAccountId", "categoryId"];
const EMPTY_ACCOUNTS: AccountOption[] = [];
const EMPTY_CATEGORIES: CategoryOption[] = [];

function currentDateInput() {
  return toDateInputValue();
}

function createRowId() {
  if (typeof crypto !== "undefined" && typeof crypto.randomUUID === "function") {
    return crypto.randomUUID();
  }
  return `${Date.now()}-${Math.random().toString(16).slice(2)}`;
}

function generateCommandKey(prefix: string) {
  if (typeof crypto !== "undefined" && typeof crypto.randomUUID === "function") {
    return `${prefix}-${crypto.randomUUID()}`;
  }
  return `${prefix}-${Date.now()}-${Math.random().toString(16).slice(2)}`;
}

function formatDisplayDate(value: string, locale: string) {
  const parsed = new Date(`${value}T00:00:00`);
  if (Number.isNaN(parsed.getTime())) return value;
  return new Intl.DateTimeFormat(locale, {
    weekday: "long",
    year: "numeric",
    month: "long",
    day: "numeric",
  }).format(parsed);
}

function formatCompactDate(value: string, locale: string) {
  const parsed = new Date(`${value}T00:00:00`);
  if (Number.isNaN(parsed.getTime())) return value;
  return new Intl.DateTimeFormat(locale, { month: "short", day: "numeric" }).format(parsed);
}

function hasErrors(errors: TransactionFormErrors) {
  return Object.values(errors).some(Boolean);
}

function focusFirstError(errors: TransactionFormErrors) {
  if (typeof window === "undefined") return;
  const first = FIELD_FOCUS_ORDER.find((field) => errors[field]);
  if (!first) return;
  window.requestAnimationFrame(() => {
    const target = document.querySelector<HTMLElement>(`[data-error-field="${first}"]`);
    target?.focus();
  });
}

export function NewTransactionScreen() {
  const { t, lang } = useI18n();
  const notification = useNotification();

  const { data: rawAccounts, isLoading: loadingAccounts, error: accountsError } = useAccounts();
  const {
    data: rawCategories = EMPTY_CATEGORIES,
    isLoading: loadingCategories,
    error: categoriesError,
  } = useCategories();
  const createMutation = useCreateTransactionMutation();

  const accountsState: TransactionAccountsState = accountsError
    ? "error"
    : loadingAccounts || rawAccounts === undefined
      ? "loading"
      : "ready";

  const accounts: AccountOption[] = useMemo(
    () =>
      (rawAccounts ?? EMPTY_ACCOUNTS)
        .filter((a) => !a.archivedAt)
        .map((a) => ({
          id: a.id,
          name: a.name,
          currency: a.currency,
          icon: a.icon,
          color: a.color,
          archivedAt: a.archivedAt,
        })),
    [rawAccounts],
  );
  const categories: CategoryOption[] = useMemo(
    () => rawCategories.map((c) => ({ id: c.id, name: c.name, type: c.type, icon: c.icon, color: c.color })),
    [rawCategories],
  );

  const loadingRefs = loadingAccounts || loadingCategories;
  const accountsErrorMessage = accountsError
    ? extractErrorMessage(accountsError, t) || t("transactions.errors.loadRefs")
    : null;

  usePageHeader(
    {
      title: t("transactions.new"),
    },
    [t],
  );

  const [rapidForm, setRapidForm] = useState<TransactionFormModel>(() => {
    let initialTxnDate = currentDateInput();
    if (typeof window !== "undefined") {
      const params = new URLSearchParams(window.location.search);
      const date = params.get("date");
      if (date && /^\d{4}-\d{2}-\d{2}$/.test(date)) {
        initialTxnDate = date;
      }
    }
    return {
      type: "expense",
      accountId: "",
      toAccountId: "",
      categoryId: "",
      amount: "",
      txnDate: initialTxnDate,
      note: "",
    };
  });
  const [rapidSaving, setRapidSaving] = useState(false);
  const [rapidError, setRapidError] = useState<string | null>(null);
  const [rapidFieldErrors, setRapidFieldErrors] = useState<TransactionFormErrors>({});
  const [recentCaptures, setRecentCaptures] = useState<RapidCaptureItem[]>([]);
  const [showHint, setShowHint] = useState(false);

  const updateRapidForm: Dispatch<SetStateAction<TransactionFormModel>> = useCallback((next) => {
    setRapidFieldErrors({});
    setRapidError(null);
    setRapidForm(next);
  }, []);

  const accountCurrency = useCallback(
    (id?: string) => accounts.find((account) => account.id === id)?.currency || "",
    [accounts],
  );

  const transactionSchema = useMemo(
    () =>
      createTransactionFormSchema({
        accountRequired: t("transactions.errors.accountRequired"),
        amountInvalid: t("transactions.errors.amountInvalid"),
        categoryRequired: t("transactions.errors.categoryRequired"),
        toAccountRequired: t("transactions.errors.toAccountRequired"),
      }),
    [t],
  );

  const validateInput = useCallback(
    (input: TxnInput) => {
      const next: TransactionFormErrors = {};
      const result = transactionSchema.safeParse(input);
      if (!result.success) {
        for (const issue of result.error.issues) {
          const field = issue.path[0];
          if (
            field === "amount" ||
            field === "accountId" ||
            field === "toAccountId" ||
            field === "categoryId"
          ) {
            next[field] = issue.message;
          }
        }
      }
      if (input.type !== "transfer" && input.accountId && !accountCurrency(input.accountId)) {
        next.accountId = t("transactions.errors.accountCurrencyMissing");
      }
      const numAmount = Number(input.amount || 0);
      const currency = accountCurrency(input.accountId);
      if (currency && numAmount > 0) {
        const isZeroDecimal = getMoneyFractionDigits("currency-default", currency) === 0;
        if (isZeroDecimal && !Number.isInteger(numAmount)) {
          next.amount = t("transactions.errors.amountInvalid");
        }
      }
      return next;
    },
    [accountCurrency, t, transactionSchema],
  );

  const submitTransaction = useCallback(
    async (input: TxnInput, dateKey: string) => {
      const amount = Number(input.amount || 0);
      if (input.type === "transfer") {
        await createMutation.mutateAsync({
          commandKey: generateCommandKey("transfer"),
          type: "transfer",
          accountId: input.accountId,
          toAccountId: input.toAccountId,
          amount,
          txnDate: dateKey,
          note: input.note || null,
        });
        return;
      }

      const currency = accountCurrency(input.accountId).trim().toUpperCase();
      await createMutation.mutateAsync({
        commandKey: generateCommandKey("record"),
        type: input.type,
        accountId: input.accountId,
        categoryId: input.categoryId || null,
        amount,
        currency,
        txnDate: dateKey,
        note: input.note || null,
      });
    },
    [accountCurrency, createMutation],
  );

  const clearRapidDraft = () => {
    setRapidFieldErrors({});
    setRapidError(null);
    setRapidForm((prev) => ({
      ...prev,
      amount: "",
      note: "",
      categoryId: prev.type === "transfer" ? "" : prev.categoryId,
      toAccountId: prev.type === "transfer" ? "" : prev.toAccountId,
    }));
  };

  const restoreCaptureAsDraft = (item: RapidCaptureItem) => {
    setRapidFieldErrors({});
    setRapidError(null);
    setRapidForm({
      type: item.type,
      accountId: item.accountId,
      toAccountId: item.toAccountId,
      categoryId: item.categoryId,
      amount: item.amount > 0 ? String(item.amount) : "",
      txnDate: item.txnDate,
      note: item.note,
    });
    if (typeof window !== "undefined") {
      window.requestAnimationFrame(() =>
        document.querySelector<HTMLInputElement>('input[type="number"]')?.focus(),
      );
    }
  };

  const canSubmitRapid = !rapidSaving && !loadingRefs && accountsState === "ready" && accounts.length > 0;

  const handleRapidSubmit = async (event: FormEvent) => {
    event.preventDefault();
    if (!canSubmitRapid) return;

    setRapidError(null);
    setRapidFieldErrors({});

    const issues = validateInput(rapidForm);
    if (hasErrors(issues)) {
      setRapidFieldErrors(issues);
      setRapidError(t("transactions.rapid.fixFields"));
      focusFirstError(issues);
      return;
    }

    const itemId = createRowId();
    const amount = Number(rapidForm.amount || 0);
    const currency = accountCurrency(rapidForm.accountId).trim().toUpperCase();

    setRapidSaving(true);
    const nextCapture: RapidCaptureItem = {
      id: itemId,
      type: rapidForm.type,
      accountId: rapidForm.accountId,
      toAccountId: rapidForm.toAccountId,
      categoryId: rapidForm.categoryId,
      amount,
      currency,
      note: rapidForm.note,
      txnDate: rapidForm.txnDate,
      saveState: "processing",
      error: null,
      createdAt: Date.now(),
    };
    setRecentCaptures((prev) => [nextCapture, ...prev].slice(0, RECENT_CAPTURE_LIMIT));

    try {
      await submitTransaction(rapidForm, rapidForm.txnDate);
      setRecentCaptures((prev) =>
        prev.map((item) => (item.id === itemId ? { ...item, saveState: "saved", error: null } : item)),
      );
      notification.success(t("transactions.rapid.saved"));
      setRapidForm((prev) => ({ ...prev, amount: "", note: "" }));
    } catch (err: any) {
      const message = extractErrorMessage(err, t) || t("transactions.errors.saveFailed");
      setRapidError(message);
      setRecentCaptures((prev) =>
        prev.map((item) => (item.id === itemId ? { ...item, saveState: "error", error: message } : item)),
      );
    } finally {
      setRapidSaving(false);
    }
  };

  const typeLabel = (value: TransactionType) => t(`calendar.type.${value}`);
  const accountName = (id: string) => accounts.find((account) => account.id === id)?.name || id;
  const categoryName = (id: string) =>
    categories.find((category) => category.id === id)?.name || t("calendar.labels.uncategorized");
  const locale = lang === "vi" ? "vi-VN" : lang === "ja" ? "ja-JP" : "en-US";
  const displayDate = formatDisplayDate(rapidForm.txnDate, locale);
  const hintCards = [
    {
      title: `${t("calendar.type.expense")} / ${t("calendar.type.income")} / ${t("calendar.type.transfer")}`,
      description: t("transactions.rapid.habit1"),
    },
    {
      title: t("transactions.rapid.hintEnter"),
      description: t("transactions.rapid.habit2"),
    },
    {
      title: t("transactions.rapid.trailTitle"),
      description: t("transactions.rapid.habit3"),
    },
  ];
  const summaryIncome = recentCaptures
    .filter((item) => item.type === "income")
    .reduce((sum, item) => sum + item.amount, 0);
  const summaryExpense = recentCaptures
    .filter((item) => item.type === "expense")
    .reduce((sum, item) => sum + item.amount, 0);
  const summaryTransferCount = recentCaptures.filter((item) => item.type === "transfer").length;
  const summaryNet = summaryIncome - summaryExpense;
  const savedCount = recentCaptures.filter((item) => item.saveState === "saved").length;
  const errorCount = recentCaptures.filter((item) => item.saveState === "error").length;
  const referenceErrorMessage =
    !accountsError && categoriesError
      ? extractErrorMessage(categoriesError, t) || t("transactions.errors.loadRefs")
      : null;

  const rapidStateBadge = (item: RapidCaptureItem) => {
    if (item.saveState === "processing") {
      return (
        <span className="inline-flex items-center gap-1 rounded-full bg-[var(--color-info-50)] px-2 py-1 text-[11px] font-semibold text-[var(--color-info-700)]">
          <Loader2 className="h-3.5 w-3.5 animate-spin" />
          {t("transactions.rapid.state.processing")}
        </span>
      );
    }
    if (item.saveState === "saved") {
      return (
        <span className="inline-flex items-center gap-1 rounded-full bg-[var(--color-success-50)] px-2 py-1 text-[11px] font-semibold text-[var(--color-success-700)]">
          <CheckCircle2 className="h-3.5 w-3.5" />
          {t("transactions.rapid.state.saved")}
        </span>
      );
    }
    return (
      <span className="inline-flex items-center gap-1 rounded-full bg-[var(--color-error-50)] px-2 py-1 text-[11px] font-semibold text-[var(--color-error-700)]">
        <AlertTriangle className="h-3.5 w-3.5" />
        {t("transactions.rapid.state.error")}
      </span>
    );
  };

  return (
    <ProtectedShell title={t("transactions.new")} showRouteBreadcrumb={false} hideContentHeader>
      <div className="grid min-h-[calc(100vh-73px)] gap-5 xl:grid-cols-[minmax(0,1fr)_340px]">
        <div className="min-w-0 space-y-4">
          <div className="flex items-start justify-between gap-4">
            <div>
              <h1 className="text-lg font-extrabold text-[var(--color-text-strong)]">
                {t("transactions.new")}
              </h1>
              <p className="mt-1 text-sm text-[var(--color-text-muted)]">{displayDate}</p>
            </div>
            <button
              type="button"
              onClick={() => setShowHint((value) => !value)}
              className={`inline-flex min-h-10 items-center gap-1.5 rounded-full border px-3 text-xs font-semibold transition focus-visible:outline-none focus-visible:ring-4 focus-visible:ring-[var(--focus-ring)] ${
                showHint
                  ? "border-[var(--color-border-default)] bg-[var(--color-bg-subtle)] text-[var(--color-text-base)]"
                  : "border-[var(--color-border-default)] bg-transparent text-[var(--color-text-muted)] hover:bg-[var(--color-surface-muted)]"
              }`}
            >
              <Info className="h-3.5 w-3.5" />
              {t("transactions.rapid.help")}
            </button>
          </div>

          {showHint ? (
            <div className="relative grid gap-4 rounded-xl border border-[var(--color-primary-100)] bg-[var(--color-primary-50)] px-5 py-4 md:grid-cols-3">
              <button
                type="button"
                onClick={() => setShowHint(false)}
                aria-label={t("transactions.rapid.dismissHelp")}
                className="absolute right-2 top-2 inline-flex h-8 w-8 items-center justify-center rounded-md text-[var(--color-text-muted)] transition hover:bg-white/70 focus-visible:outline-none focus-visible:ring-4 focus-visible:ring-[var(--focus-ring)]"
              >
                <X className="h-3.5 w-3.5" />
              </button>
              {hintCards.map((item) => (
                <div key={item.title}>
                  <div className="mb-1 text-xs font-bold text-[var(--color-primary-900)]">{item.title}</div>
                  <p className="text-xs leading-5 text-[var(--color-text-muted)]">{item.description}</p>
                </div>
              ))}
            </div>
          ) : null}

          {loadingRefs ? (
            <div className="rounded-xl border border-[var(--color-border-default)] bg-white px-4 py-3 text-sm text-slate-500">
              {t("common.loading")}
            </div>
          ) : null}
          {referenceErrorMessage ? (
            <div className="rounded-xl border border-[var(--color-error-200)] bg-[var(--color-error-50)] px-4 py-3 text-sm text-[var(--color-error-700)]">
              {referenceErrorMessage}
            </div>
          ) : null}
          {rapidError ? (
            <div className="rounded-xl border border-[var(--color-error-200)] bg-[var(--color-error-50)] px-4 py-3 text-sm text-[var(--color-error-700)]">
              {rapidError}
            </div>
          ) : null}

          <form onSubmit={handleRapidSubmit}>
            <section className="overflow-hidden rounded-2xl border border-[var(--color-border-default)] bg-[var(--color-surface-default)] shadow-[0_8px_24px_rgba(17,19,18,0.05)]">
              <TransactionFormFields
                form={rapidForm}
                setForm={updateRapidForm}
                accounts={accounts}
                accountsState={accountsState}
                accountsErrorMessage={accountsErrorMessage}
                categories={categories}
                showManageCategories={false}
                errors={rapidFieldErrors}
                variant="entry"
              />

              <div className="flex flex-col gap-2 px-5 py-4 sm:flex-row">
                <Button
                  type="submit"
                  variant="primary"
                  size="lg"
                  className="h-12 flex-1 rounded-xl text-sm font-bold"
                  loading={rapidSaving}
                  loadingLabel={t("transactions.rapid.state.processing")}
                  disabled={!canSubmitRapid}
                  leftIcon={<Sparkles className="h-4 w-4" />}
                >
                  {t("transactions.rapid.saveNext")}
                </Button>
                <button
                  type="button"
                  onClick={clearRapidDraft}
                  className="inline-flex h-12 items-center justify-center rounded-xl border border-[var(--color-border-default)] px-5 text-sm font-semibold text-[var(--color-text-muted)] transition hover:bg-[var(--color-surface-muted)] focus-visible:outline-none focus-visible:ring-4 focus-visible:ring-[var(--focus-ring)]"
                >
                  {t("transactions.rapid.clearDraft")}
                </button>
              </div>
            </section>
          </form>
        </div>

        <aside className="flex min-h-[520px] flex-col overflow-hidden rounded-2xl border border-[var(--color-border-subtle)] bg-[var(--color-surface-default)] xl:min-h-[calc(100vh-73px)] xl:rounded-none xl:border-y-0 xl:border-r-0">
          <div className="border-b border-[var(--color-border-subtle)] px-4 py-4">
            <div className="flex items-center justify-between">
              <div className="flex items-center gap-2">
                <Sparkles className="h-3.5 w-3.5 text-[var(--color-primary-600)]" />
                <span className="text-xs font-bold text-[var(--color-text-base)]">
                  {t("transactions.rapid.recentTitle")}
                </span>
              </div>
              <span className="rounded-full border border-[var(--color-primary-100)] bg-[var(--color-primary-50)] px-2 py-0.5 text-[11px] font-bold text-[var(--color-primary-900)]">
                {recentCaptures.length}
              </span>
            </div>
            <p className="mt-2 text-xs leading-5 text-[var(--color-text-muted)]">
              {t("transactions.rapid.reviewHint")}
            </p>
          </div>

          <div className="flex flex-1 flex-col gap-2 overflow-y-auto px-3 py-3">
            {recentCaptures.length === 0 ? (
              <div className="flex flex-1 flex-col items-center justify-center px-5 py-10 text-center text-[var(--color-text-muted)]">
                <div className="mb-3 inline-flex h-11 w-11 items-center justify-center rounded-xl border border-[var(--color-border-default)] bg-[var(--color-bg-subtle)]">
                  <Sparkles className="h-4.5 w-4.5 text-[var(--color-primary-400)]" />
                </div>
                <div className="text-sm font-bold text-[var(--color-text-base)]">
                  {t("transactions.rapid.recentEmptyTitle")}
                </div>
                <div className="mt-1 text-xs leading-5">{t("transactions.rapid.recentEmpty")}</div>
              </div>
            ) : (
              recentCaptures.map((item) => {
                const subtitle =
                  item.type === "transfer"
                    ? `${accountName(item.accountId)} -> ${accountName(item.toAccountId)}`
                    : `${categoryName(item.categoryId)} / ${accountName(item.accountId)}`;
                const TypeIcon = getTransactionTypeIcon(item.type);
                const amountPrefix = item.type === "income" ? "+" : item.type === "expense" ? "-" : "";
                const amountClass =
                  item.type === "income"
                    ? "text-[var(--color-success-700)]"
                    : item.type === "expense"
                      ? "text-[var(--color-error-700)]"
                      : "text-[var(--color-info-700)]";
                return (
                  <div
                    key={item.id}
                    className={`flex items-start gap-3 rounded-xl border px-3 py-3 ${
                      item.saveState === "saved"
                        ? "border-[var(--color-border-subtle)] bg-[var(--color-surface-muted)]"
                        : item.saveState === "error"
                          ? "border-[var(--color-error-200)] bg-[var(--color-error-50)]"
                          : "border-[var(--color-info-200)] bg-[var(--color-info-50)]"
                    }`}
                  >
                    <div
                      className={`inline-flex h-8 w-8 shrink-0 items-center justify-center rounded-lg border ${
                        item.type === "expense"
                          ? "border-[var(--color-error-300)] bg-[var(--color-error-50)] text-[var(--color-error-700)]"
                          : item.type === "income"
                            ? "border-[var(--color-success-200)] bg-[var(--color-success-50)] text-[var(--color-success-700)]"
                            : "border-[var(--color-info-300)] bg-[var(--color-info-50)] text-[var(--color-info-700)]"
                      }`}
                    >
                      <TypeIcon className="h-3.5 w-3.5" strokeWidth={2.25} />
                    </div>
                    <div className="min-w-0 flex-1">
                      <div className="flex items-start justify-between gap-3">
                        <div className="min-w-0">
                          <p className="truncate text-sm font-semibold text-[var(--color-text-strong)]">
                            {item.note || typeLabel(item.type)}
                          </p>
                          <p className="truncate text-xs text-[var(--color-text-muted)]">{subtitle}</p>
                          <p className="mt-1 text-[11px] text-[var(--color-text-muted)]">
                            {formatCompactDate(item.txnDate, locale)}
                          </p>
                        </div>
                        <div className="shrink-0 text-right">
                          <p className={`text-sm font-semibold ${amountClass}`}>
                            {amountPrefix}
                            {formatMoney(item.amount, item.currency || "VND")}
                          </p>
                          <div className="mt-1">{rapidStateBadge(item)}</div>
                        </div>
                      </div>
                      {item.error ? (
                        <div className="mt-3 rounded-lg bg-white/70 px-2.5 py-2">
                          <p className="text-xs text-[var(--color-error-700)]">{item.error}</p>
                          <button
                            type="button"
                            onClick={() => restoreCaptureAsDraft(item)}
                            className="mt-2 inline-flex min-h-8 items-center gap-1.5 rounded-md border border-[var(--color-error-200)] px-2 text-xs font-semibold text-[var(--color-error-700)] transition hover:bg-[var(--color-error-50)] focus-visible:outline-none focus-visible:ring-4 focus-visible:ring-[var(--focus-ring)]"
                          >
                            <RotateCcw className="h-3.5 w-3.5" />
                            {t("transactions.rapid.retryDraft")}
                          </button>
                        </div>
                      ) : null}
                    </div>
                  </div>
                );
              })
            )}
          </div>

          <div className="border-t border-[var(--color-border-subtle)] bg-[var(--color-surface-muted)] p-3">
            <div className="rounded-xl border border-[var(--color-border-subtle)] bg-[var(--color-surface-default)] px-4 py-4">
              <div className="flex items-start justify-between gap-3">
                <div>
                  <p className="text-xs font-semibold text-[var(--color-text-base)]">
                    {t("transactions.rapid.sessionTitle")}
                  </p>
                  <p className="mt-1 text-xs leading-5 text-[var(--color-text-muted)]">
                    {t("transactions.rapid.sessionDescription")}
                  </p>
                </div>
                <span className="rounded-full bg-[var(--color-bg-subtle)] px-2 py-1 text-[11px] font-bold text-[var(--color-text-muted)]">
                  {savedCount}/{recentCaptures.length}
                </span>
              </div>
              <div className="mt-4 grid grid-cols-2 gap-3">
                <div>
                  <p className="text-xs text-[var(--color-text-muted)]">{t("calendar.type.expense")}</p>
                  <p className="mt-1 text-[15px] font-bold text-[var(--color-error-700)]">
                    -
                    {formatMoney(
                      summaryExpense,
                      recentCaptures[0]?.currency || accounts[0]?.currency || "VND",
                    )}
                  </p>
                </div>
                <div>
                  <p className="text-xs text-[var(--color-text-muted)]">{t("calendar.type.income")}</p>
                  <p className="mt-1 text-[15px] font-bold text-[var(--color-success-700)]">
                    +
                    {formatMoney(
                      summaryIncome,
                      recentCaptures[0]?.currency || accounts[0]?.currency || "VND",
                    )}
                  </p>
                </div>
              </div>
              <div className="mt-4 flex items-center justify-between border-t border-[var(--color-border-subtle)] pt-3 text-xs">
                <span className="text-[var(--color-text-muted)]">{t("transactions.rapid.sessionNet")}</span>
                <span
                  className={`font-bold ${summaryNet >= 0 ? "text-[var(--color-success-700)]" : "text-[var(--color-error-700)]"}`}
                >
                  {summaryNet >= 0 ? "+" : "-"}
                  {formatMoney(
                    Math.abs(summaryNet),
                    recentCaptures[0]?.currency || accounts[0]?.currency || "VND",
                  )}
                </span>
              </div>
              <div className="mt-2 flex items-center justify-between text-xs text-[var(--color-text-muted)]">
                <span>
                  {t("calendar.type.transfer")}: {summaryTransferCount}
                </span>
                <span>
                  {t("transactions.rapid.state.error")}: {errorCount}
                </span>
              </div>
            </div>
          </div>
        </aside>
      </div>
    </ProtectedShell>
  );
}
