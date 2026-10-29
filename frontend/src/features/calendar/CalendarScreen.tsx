"use client";

import { Dialog, Transition } from "@headlessui/react";
import { Fragment, FormEvent, useCallback, useMemo, useState, useSyncExternalStore } from "react";
import { startOfMonth } from "date-fns";
import { Trash2, X } from "lucide-react";
import { useQueryClient } from "@tanstack/react-query";
import { AddTransactionButton } from "../../components/add-transaction-button";
import { Button } from "../../components/button";
import { MonthNavigator } from "../../components/ui/month-navigator";
import { usePageHeader } from "../../hooks/use-page-header";
import { useAccounts, type Account } from "../accounts";
import { useCategories, type Category } from "../categories";
import {
  createTransaction,
  deleteTransaction,
  updateTransaction,
  TransactionEditorForm,
  TransactionDetailView,
  TransactionScopedReviewSurface,
  type Transaction,
  type TransactionFormErrors,
  type TransactionFormModel,
} from "../transactions";
import { calendarKeys, useCalendarDay, useCalendarSummary } from "./queries";
import type { CalendarDayAggregate, CalendarDayItem } from "./model";
import { CalendarDayCell } from "./components/CalendarDayCell";
import { CalendarWeekRow } from "./components/CalendarWeekRow";
import { DayDetailPanel, type DayDetailItem } from "./components/DayDetailPanel";
import { extractErrorMessage } from "../../lib/api-error";
import { formatMoney, formatNumberAmount } from "../../lib/money-format";
import { createTransactionFormSchema } from "../../lib/form-schemas";
import { navigationState } from "../../lib/navigation-state";
import { useI18n } from "../../components/i18n-provider";
import { useNotification } from "../../components/notification-provider";
import { parseDateKey, shiftDateKey, toDateKey } from "../../lib/date-utils";
import { updateTransactionWithSourceUnlock } from "../transactions";

type ViewMode = "month" | "week" | "day";
type TypeFilter = "" | "income" | "expense" | "transfer";

const STATE_PATH = "/calendar";
const HINT_KEY = "calendar:hint:dblclick";
const DESKTOP_MEDIA_QUERY = "(min-width: 1024px)";

const EMPTY_ACCOUNTS: Account[] = [];
const EMPTY_CATEGORIES: Category[] = [];
const EMPTY_DAYS: CalendarDayAggregate[] = [];
const EMPTY_ITEMS: CalendarDayItem[] = [];

function toMonthKey(date: Date) {
  const y = date.getFullYear();
  const m = String(date.getMonth() + 1).padStart(2, "0");
  return `${y}-${m}`;
}

function shiftDate(key: string, delta: number) {
  return shiftDateKey(key, delta);
}

function formatAmount(value: number, currency?: string) {
  return currency ? formatMoney(Number(value || 0), currency) : formatNumberAmount(Number(value || 0));
}

function generateCommandKey(prefix: string) {
  if (typeof crypto !== "undefined" && typeof crypto.randomUUID === "function") {
    return `${prefix}-${crypto.randomUUID()}`;
  }
  return `${prefix}-${Date.now()}-${Math.floor(Math.random() * 1_000_000)}`;
}

function todayKey() {
  return toDateKey(new Date());
}

function weekdayNames(locale: string) {
  const start = new Date(2024, 0, 7);
  return Array.from({ length: 7 }).map((_, idx) => {
    const d = new Date(start);
    d.setDate(start.getDate() + idx);
    return d.toLocaleDateString(locale, { weekday: "short" });
  });
}

function monthGrid(monthDate: Date) {
  const start = startOfMonth(monthDate);
  const gridStart = new Date(start);
  gridStart.setDate(start.getDate() - start.getDay());
  return Array.from({ length: 42 }).map((_, idx) => {
    const d = new Date(gridStart);
    d.setDate(gridStart.getDate() + idx);
    return d;
  });
}

function weekDays(selectedKey: string) {
  const selected = parseDateKey(selectedKey);
  const start = new Date(selected);
  start.setDate(selected.getDate() - selected.getDay());
  return Array.from({ length: 7 }).map((_, idx) => {
    const d = new Date(start);
    d.setDate(start.getDate() + idx);
    return d;
  });
}

function mapCalendarDayItemToTransaction(item: CalendarDayItem | DayDetailItem): Transaction {
  return {
    transactionId: item.id,
    type: item.type,
    amount: Math.abs(item.amount),
    currency: item.currency,
    txnDate: item.txnDate,
    accountId: item.accountId,
    toAccountId: item.toAccountId,
    categoryId: item.categoryId,
    note: item.note,
    originKind: item.originKind,
    originAccountName: item.originAccountName,
    originTransferDirection: item.originTransferDirection,
    postingStatus: "postingStatus" in item ? item.postingStatus : undefined,
  };
}

export function CalendarScreen() {
  const { t, lang } = useI18n();
  const notification = useNotification();
  const queryClient = useQueryClient();
  const locale = lang === "ja" ? "ja-JP" : lang === "vi" ? "vi-VN" : "en-US";

  const { data: accounts = EMPTY_ACCOUNTS, error: accountsError } = useAccounts();
  const { data: categories = EMPTY_CATEGORIES, error: categoriesError } = useCategories();

  const [currentMonth, setCurrentMonth] = useState<Date>(() => startOfMonth(new Date()));
  const [selectedDate, setSelectedDate] = useState<string>(todayKey());
  const [viewMode, setViewMode] = useState<ViewMode>("month");
  const [accountId, setAccountId] = useState("");
  const [type, setType] = useState<TypeFilter>("");
  const [categoryId, setCategoryId] = useState("");
  const [showHint, setShowHint] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [dragOverDate, setDragOverDate] = useState<string | null>(null);
  const [pendingDeleteTxn, setPendingDeleteTxn] = useState<CalendarDayItem | null>(null);
  const [editing, setEditing] = useState<CalendarDayItem | null>(null);
  const [dayPanelOpen, setDayPanelOpen] = useState(false);
  const [reviewOpen, setReviewOpen] = useState(false);
  const [selectedReviewTxn, setSelectedReviewTxn] = useState<Transaction | null>(null);
  const [showCreateDialog, setShowCreateDialog] = useState(false);
  const [creating, setCreating] = useState(false);
  const [createForm, setCreateForm] = useState<TransactionFormModel>({
    type: "expense",
    accountId: "",
    toAccountId: "",
    categoryId: "",
    amount: "",
    txnDate: todayKey(),
    note: "",
  });
  const [editForm, setEditForm] = useState<TransactionFormModel>({
    type: "expense",
    accountId: "",
    toAccountId: "",
    categoryId: "",
    amount: "",
    txnDate: todayKey(),
    note: "",
  });
  const [editErrors, setEditErrors] = useState<TransactionFormErrors>({});
  const [editError, setEditError] = useState<string | null>(null);
  const [editingSaving, setEditingSaving] = useState(false);

  const monthKey = useMemo(() => toMonthKey(currentMonth), [currentMonth]);

  const monthFilters = useMemo(
    () => ({
      accountId: accountId || undefined,
      type: type || undefined,
      categoryId: categoryId || undefined,
    }),
    [accountId, type, categoryId],
  );

  const {
    data: monthResponse,
    isLoading: monthLoading,
    error: monthQueryError,
  } = useCalendarSummary(monthKey, monthFilters);

  const monthData = useMemo(() => {
    const mapped: Record<string, CalendarDayAggregate> = {};
    for (const day of monthResponse?.days ?? EMPTY_DAYS) {
      mapped[day.date] = day;
    }
    return mapped;
  }, [monthResponse?.days]);

  const {
    data: dayResponse,
    isLoading: dayLoading,
    error: dayQueryError,
  } = useCalendarDay(selectedDate, monthFilters);

  const subscribeMountAndMedia = useCallback((onStoreChange: () => void) => {
    void onStoreChange;
    const saved = navigationState.getFilters<{
      month?: string;
      selectedDate?: string;
      viewMode?: ViewMode;
      accountId?: string;
      type?: TypeFilter;
      categoryId?: string;
    }>(STATE_PATH);
    if (saved?.month && /^\d{4}-\d{2}$/.test(saved.month)) {
      const [y, m] = saved.month.split("-").map(Number);
      setCurrentMonth(new Date(y, m - 1, 1));
    }
    if (saved?.selectedDate && /^\d{4}-\d{2}-\d{2}$/.test(saved.selectedDate)) {
      setSelectedDate(saved.selectedDate);
    }
    if (saved?.viewMode === "month" || saved?.viewMode === "week" || saved?.viewMode === "day") {
      setViewMode(saved.viewMode);
    }
    if (saved?.accountId) setAccountId(saved.accountId);
    if (saved?.type) setType(saved.type);
    if (saved?.categoryId) setCategoryId(saved.categoryId);

    if (typeof window !== "undefined" && !localStorage.getItem(HINT_KEY)) {
      setShowHint(true);
    }

    if (typeof window === "undefined") return () => {};
    const mql = window.matchMedia(DESKTOP_MEDIA_QUERY);
    const onChange = (event: MediaQueryListEvent) => {
      if (event.matches) {
        closeEdit();
        setDayPanelOpen(false);
        setSelectedReviewTxn(null);
      }
    };
    if (mql.matches) setDayPanelOpen(false);
    mql.addEventListener("change", onChange);
    return () => mql.removeEventListener("change", onChange);
  }, []);
  useSyncExternalStore(subscribeMountAndMedia, () => null, () => null);

  const subscribeFilterPersistence = useCallback(
    (onStoreChange: () => void) => {
      void onStoreChange;
      navigationState.setFilters(STATE_PATH, {
        month: toMonthKey(currentMonth),
        selectedDate,
        viewMode,
        accountId,
        type,
        categoryId,
      });
      return () => {};
    },
    [accountId, categoryId, currentMonth, selectedDate, type, viewMode],
  );
  useSyncExternalStore(subscribeFilterPersistence, () => null, () => null);

  const addWithDate = (dateKey: string) => {
    setError(null);
    setCreateForm((prev) => {
      const nextAccountId = prev.accountId || accounts[0]?.id || "";
      return {
        ...prev,
        txnDate: dateKey,
        accountId: nextAccountId,
        toAccountId: prev.toAccountId === nextAccountId ? "" : prev.toAccountId,
      };
    });
    setShowCreateDialog(true);
  };

  const selectDay = (dateKey: string) => {
    setSelectedDate(dateKey);
    setSelectedReviewTxn(null);
    if (typeof window !== "undefined" && !window.matchMedia(DESKTOP_MEDIA_QUERY).matches) {
      setDayPanelOpen(true);
    }
  };

  const dismissHint = () => {
    setShowHint(false);
    if (typeof window !== "undefined") localStorage.setItem(HINT_KEY, "1");
  };

  const subscribeKeyboardShortcuts = useCallback(
    (onStoreChange: () => void) => {
      void onStoreChange;
      const onKeyDown = (event: KeyboardEvent) => {
        if (showCreateDialog || Boolean(editing) || Boolean(pendingDeleteTxn) || reviewOpen || dayPanelOpen)
          return;
        const target = event.target as HTMLElement | null;
        if (
          target &&
          (target.tagName === "INPUT" || target.tagName === "TEXTAREA" || target.tagName === "SELECT")
        )
          return;
        if (event.key === "ArrowLeft") {
          const next = shiftDate(selectedDate, -1);
          setSelectedDate(next);
          setCurrentMonth(startOfMonth(parseDateKey(next)));
        } else if (event.key === "ArrowRight") {
          const next = shiftDate(selectedDate, 1);
          setSelectedDate(next);
          setCurrentMonth(startOfMonth(parseDateKey(next)));
        } else if (event.key.toLowerCase() === "j") {
          const next = shiftDate(selectedDate, 7);
          setSelectedDate(next);
          setCurrentMonth(startOfMonth(parseDateKey(next)));
        } else if (event.key.toLowerCase() === "k") {
          const next = shiftDate(selectedDate, -7);
          setSelectedDate(next);
          setCurrentMonth(startOfMonth(parseDateKey(next)));
        } else if (event.key.toLowerCase() === "n") {
          addWithDate(selectedDate);
        }
      };
      window.addEventListener("keydown", onKeyDown);
      return () => window.removeEventListener("keydown", onKeyDown);
    },
    [dayPanelOpen, editing, pendingDeleteTxn, reviewOpen, selectedDate, showCreateDialog],
  );
  useSyncExternalStore(subscribeKeyboardShortcuts, () => null, () => null);

  const selectedDateObj = useMemo(() => parseDateKey(selectedDate), [selectedDate]);
  const gridDates = useMemo(() => monthGrid(currentMonth), [currentMonth]);
  const weekDates = useMemo(() => weekDays(selectedDate), [selectedDate]);
  const weekAggregates = useMemo(
    () =>
      weekDates.map((date) => {
        const key = toDateKey(date);
        const agg = monthData[key];
        return {
          date,
          key,
          income: agg?.incomeTotal ?? 0,
          expense: agg?.expenseTotal ?? 0,
          net: (agg?.incomeTotal ?? 0) - (agg?.expenseTotal ?? 0),
          count: agg?.transactionCount ?? 0,
        };
      }),
    [weekDates, monthData],
  );
  const weekTotals = useMemo(
    () =>
      weekAggregates.reduce(
        (acc, day) => ({
          income: acc.income + day.income,
          expense: acc.expense + day.expense,
          count: acc.count + day.count,
        }),
        { income: 0, expense: 0, count: 0 },
      ),
    [weekAggregates],
  );
  const weekNet = weekTotals.income - weekTotals.expense;
  const weekAvgExpense = weekTotals.expense / 7;
  const weekMaxExpense = useMemo(
    () => weekAggregates.reduce((max, day) => Math.max(max, day.expense), 0),
    [weekAggregates],
  );
  const topExpenseDayKey = useMemo(() => {
    if (weekMaxExpense === 0) return null;
    const top = weekAggregates.find((day) => day.expense === weekMaxExpense);
    return top?.key ?? null;
  }, [weekAggregates, weekMaxExpense]);
  const selectedDayAggregate = monthData[selectedDate];
  const weekdayLabels = useMemo(() => weekdayNames(locale), [locale]);
  const monthTotals = useMemo(() => {
    let income = 0;
    let expense = 0;
    let count = 0;
    for (const [dateKey, agg] of Object.entries(monthData)) {
      if (!dateKey.startsWith(monthKey)) continue;
      income += agg.incomeTotal || 0;
      expense += agg.expenseTotal || 0;
      count += agg.transactionCount || 0;
    }
    return { income, expense, count };
  }, [monthData, monthKey]);

  const topExpenseDates = useMemo(() => {
    const candidates = Object.entries(monthData)
      .filter(([dateKey, agg]) => dateKey.startsWith(monthKey) && (agg.expenseTotal || 0) > 0)
      .sort((a, b) => (b[1].expenseTotal || 0) - (a[1].expenseTotal || 0))
      .slice(0, 3)
      .map(([dateKey]) => dateKey);
    return new Set(candidates);
  }, [monthData, monthKey]);

  const categoryOptions = useMemo(() => {
    if (!type || type === "transfer") return categories;
    return categories.filter((category) => category.type === type);
  }, [categories, type]);

  const calendarCurrency = useMemo(() => {
    if (accountId) return accounts.find((account) => account.id === accountId)?.currency;
    const currencies = new Set(accounts.map((account) => account.currency).filter(Boolean));
    return currencies.size === 1 ? currencies.values().next().value : undefined;
  }, [accountId, accounts]);

  if (categoryId && !categoryOptions.some((category) => category.id === categoryId)) {
    setCategoryId("");
  }

  const accountCurrency = useCallback(
    (id?: string) => accounts.find((account) => account.id === id)?.currency || "",
    [accounts],
  );

  const transactionFormSchema = useMemo(
    () =>
      createTransactionFormSchema({
        accountRequired: t("transactions.errors.accountRequired"),
        amountInvalid: t("transactions.errors.amountInvalid"),
        categoryRequired: t("transactions.errors.categoryRequired"),
        toAccountRequired: t("transactions.errors.toAccountRequired"),
      }),
    [t],
  );

  const closeCreateDialog = () => {
    setShowCreateDialog(false);
    setCreating(false);
  };

  const clearFilters = () => {
    setAccountId("");
    setType("");
    setCategoryId("");
  };

  const saveCreate = async (event: FormEvent) => {
    event.preventDefault();
    if (creating) return;
    setCreating(true);
    setError(null);
    try {
      const amount = Number(createForm.amount || 0);
      const currency = accountCurrency(createForm.accountId).trim().toUpperCase();
      if (!createForm.accountId) throw new Error(t("transactions.errors.accountRequired"));
      if (!currency && createForm.type !== "transfer")
        throw new Error(t("transactions.errors.accountCurrencyMissing"));
      if (createForm.type === "transfer" && !createForm.toAccountId)
        throw new Error(t("transactions.errors.toAccountRequired"));
      if (createForm.type !== "transfer" && !createForm.categoryId)
        throw new Error(t("transactions.errors.categoryRequired"));
      if (!Number.isFinite(amount) || amount <= 0) throw new Error(t("transactions.errors.amountInvalid"));

      if (createForm.type === "transfer") {
        await createTransaction({
          commandKey: generateCommandKey("transfer"),
          type: "transfer",
          accountId: createForm.accountId,
          toAccountId: createForm.toAccountId,
          amount,
          txnDate: createForm.txnDate || null,
          note: createForm.note || null,
        });
      } else {
        await createTransaction({
          commandKey: generateCommandKey("record"),
          type: createForm.type,
          accountId: createForm.accountId,
          categoryId: createForm.categoryId || null,
          amount,
          currency,
          txnDate: createForm.txnDate || null,
          note: createForm.note || null,
        });
      }

      const createdDate = createForm.txnDate || selectedDate;
      const createdMonth = startOfMonth(parseDateKey(createdDate));
      setCreateForm((prev) => ({ ...prev, amount: "", note: "" }));
      setShowCreateDialog(false);
      setSelectedDate(createdDate);
      setCurrentMonth(createdMonth);
      await queryClient.invalidateQueries({ queryKey: calendarKeys.all });
      await queryClient.invalidateQueries({ queryKey: ["analytics"] });
      await queryClient.invalidateQueries({ queryKey: ["accounts"] });
      await queryClient.invalidateQueries({ queryKey: ["budgets"] });
      await queryClient.invalidateQueries({ queryKey: ["transactions"] });
      notification.success(t("transactions.created"));
    } catch (err: any) {
      setError(extractErrorMessage(err, t) || t("transactions.errors.saveFailed"));
    } finally {
      setCreating(false);
    }
  };

  const openEdit = (item: CalendarDayItem) => {
    setEditing(item);
    setEditForm({
      type: item.type,
      accountId: item.accountId,
      toAccountId: item.toAccountId || "",
      categoryId: item.categoryId || "",
      amount: String(Math.abs(item.amount || 0)),
      txnDate: item.txnDate || selectedDate,
      note: item.note || "",
    });
    setEditErrors({});
    setEditError(null);
  };

  const closeEdit = () => {
    setEditing(null);
    setEditErrors({});
    setEditError(null);
    setEditingSaving(false);
  };

  const saveEdit = async (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    if (!editing || editingSaving) return;
    setEditError(null);
    setEditErrors({});

    const validation = transactionFormSchema.safeParse(editForm);
    if (!validation.success) {
      const nextErrors: TransactionFormErrors = {};
      for (const issue of validation.error.issues) {
        const field = issue.path[0];
        if (
          field === "amount" ||
          field === "accountId" ||
          field === "toAccountId" ||
          field === "categoryId"
        ) {
          nextErrors[field] = issue.message;
        }
      }
      setEditErrors(nextErrors);
      setEditError(t("transactions.errors.saveFailed"));
      return;
    }

    setEditingSaving(true);
    try {
      const amount = Number(editForm.amount);
      const account = accounts.find((item) => item.id === editForm.accountId);
      if (!account) throw new Error(t("transactions.errors.accountCurrencyMissing"));
      await updateTransactionWithSourceUnlock(
        (data) => updateTransaction(editing.id, data),
        {
          commandKey: generateCommandKey("update"),
          type: editForm.type,
          accountId: editForm.accountId,
          toAccountId: editForm.type === "transfer" ? editForm.toAccountId : null,
          categoryId: editForm.type === "transfer" ? null : editForm.categoryId || null,
          currency: account.currency,
          amount,
          txnDate: editForm.txnDate,
          note: editForm.note || null,
        },
        (message) => window.confirm(message),
      );
      closeEdit();
      setSelectedReviewTxn(null);
      await queryClient.invalidateQueries({ queryKey: calendarKeys.all });
      await queryClient.invalidateQueries({ queryKey: ["analytics"] });
      await queryClient.invalidateQueries({ queryKey: ["accounts"] });
      await queryClient.invalidateQueries({ queryKey: ["budgets"] });
      await queryClient.invalidateQueries({ queryKey: ["transactions"] });
      notification.success(t("calendar.status.updated"));
    } catch (err: any) {
      setEditError(extractErrorMessage(err, t) || t("calendar.errors.update"));
    } finally {
      setEditingSaving(false);
    }
  };

  const confirmDeleteTxn = async () => {
    const deletingTxn = pendingDeleteTxn;
    if (!deletingTxn) return;
    setPendingDeleteTxn(null);
    setError(null);
    try {
      await deleteTransaction(deletingTxn.id, generateCommandKey("delete"));
      await queryClient.invalidateQueries({ queryKey: calendarKeys.all });
      await queryClient.invalidateQueries({ queryKey: ["analytics"] });
      await queryClient.invalidateQueries({ queryKey: ["accounts"] });
      await queryClient.invalidateQueries({ queryKey: ["budgets"] });
      await queryClient.invalidateQueries({ queryKey: ["transactions"] });
      notification.success(t("calendar.status.deleted"));
    } catch (err: any) {
      setError(extractErrorMessage(err, t) || t("calendar.errors.delete"));
    }
  };

  const moveTxnDate = async (txnId: string, toDate: string) => {
    setError(null);
    try {
      const sourceItem = dayResponse?.items?.find((item) => item.id === txnId);
      if (!sourceItem) throw new Error("Transaction not found in current day snapshot");
      await updateTransactionWithSourceUnlock(
        (data) => updateTransaction(txnId, data),
        {
          commandKey: generateCommandKey("update"),
          accountId: sourceItem.accountId,
          toAccountId: sourceItem.type === "transfer" ? sourceItem.toAccountId || null : null,
          categoryId: sourceItem.categoryId || null,
          type: sourceItem.type,
          currency: sourceItem.currency,
          amount: Math.abs(sourceItem.amount),
          txnDate: toDate,
          note: sourceItem.note || null,
        },
        (message) => window.confirm(message),
      );
      notification.success(`${t("calendar.status.movedTo")} ${toDate}.`);
      await queryClient.invalidateQueries({ queryKey: calendarKeys.all });
      await queryClient.invalidateQueries({ queryKey: ["analytics"] });
      await queryClient.invalidateQueries({ queryKey: ["accounts"] });
      await queryClient.invalidateQueries({ queryKey: ["budgets"] });
      await queryClient.invalidateQueries({ queryKey: ["transactions"] });
      return true;
    } catch (err: any) {
      setError(extractErrorMessage(err, t) || t("calendar.errors.move"));
      return false;
    }
  };

  const dayItems = dayResponse?.items ?? EMPTY_ITEMS;
  const dayDetailItems: DayDetailItem[] = useMemo(
    () =>
      dayItems.map((item) => ({
        id: item.id,
        type: item.type,
        accountId: item.accountId,
        accountName: item.accountName,
        toAccountId: item.toAccountId,
        toAccountName: item.toAccountName,
        categoryId: item.categoryId,
        categoryName: item.categoryName,
        amount: item.amount,
        currency: item.currency,
        txnDate: item.txnDate,
        note: item.note,
    originKind: item.originKind,
    originAccountName: item.originAccountName,
    originTransferDirection: item.originTransferDirection,
        postingStatus: item.postingStatus,
      })),
    [dayItems],
  );
  const dayDetailIncome = dayResponse?.incomeTotal ?? selectedDayAggregate?.incomeTotal ?? 0;
  const dayDetailExpense = dayResponse?.expenseTotal ?? selectedDayAggregate?.expenseTotal ?? 0;
  const dayDetailTransferCount = dayResponse?.transferCount ?? selectedDayAggregate?.transferCount ?? 0;
  const dayDetailNet = dayResponse?.net ?? selectedDayAggregate?.net ?? 0;

  const dayTransactions: Transaction[] = useMemo(
    () => dayItems.map(mapCalendarDayItemToTransaction),
    [dayItems],
  );

  const openReview = useCallback(
    (item: DayDetailItem | CalendarDayItem) => {
      const dayItem = dayItems.find((i) => i.id === item.id) || item;
      setSelectedReviewTxn(mapCalendarDayItemToTransaction(dayItem));
      if (typeof window !== "undefined" && !window.matchMedia(DESKTOP_MEDIA_QUERY).matches) {
        setDayPanelOpen(true);
        setReviewOpen(false);
      } else {
        setDayPanelOpen(false);
        setReviewOpen(true);
      }
    },
    [dayItems],
  );

  const calendarViewAllHref = useMemo(() => {
    const params = new URLSearchParams();
    params.set("from", selectedDate);
    params.set("to", selectedDate);
    if (accountId) params.set("accountId", accountId);
    if (type) params.set("type", type);
    if (categoryId && type !== "transfer") params.set("categoryId", categoryId);
    return `/transactions?${params.toString()}`;
  }, [selectedDate, accountId, type, categoryId]);

  const resolveAccountName = useCallback(
    (id?: string) => {
      if (!id) return "—";
      return (
        accounts.find((a) => a.id === id)?.name ||
        dayItems.find((i) => i.accountId === id)?.accountName ||
        dayItems.find((i) => i.toAccountId === id)?.toAccountName ||
        id
      );
    },
    [accounts, dayItems],
  );

  const resolveCategoryName = useCallback(
    (id?: string) => {
      if (!id) return "—";
      return (
        categories.find((c) => c.id === id)?.name ||
        dayItems.find((i) => i.categoryId === id)?.categoryName ||
        id
      );
    },
    [categories, dayItems],
  );

  const resolveAccountCurrency = useCallback(
    (id?: string) => {
      if (!id) return "";
      return (
        accounts.find((a) => a.id === id)?.currency ||
        dayItems.find((i) => i.accountId === id)?.currency ||
        ""
      );
    },
    [accounts, dayItems],
  );

  const dayDetailLabels = {
    income: t("calendar.labels.income"),
    expense: t("calendar.labels.expense"),
    transfer: t("calendar.labels.transfer"),
    net: t("calendar.labels.net"),
    txns: t("calendar.labels.txns"),
    uncategorized: t("calendar.labels.uncategorized"),
    noTransactions: t("calendar.labels.noTransactions"),
    loading: t("calendar.loading.day"),
    hint: t("calendar.hint.doubleClick"),
    addLabel: t("nav.addTransaction"),
    editLabel: t("calendar.actions.edit"),
    deleteLabel: t("calendar.actions.delete"),
    transferLabel: t("calendar.type.transfer"),
    dragToAnother: t("calendar.actions.dragToAnotherDay"),
  };

  usePageHeader(
    {
      title: t("nav.calendar"),
      controls: (
        <div className="flex flex-wrap items-center gap-2">
          <MonthNavigator
            value={monthKey}
            onChange={(newMonth) => {
              const [y, m] = newMonth.split("-").map(Number);
              const nextMonthDate = new Date(y, m - 1, 1);
              setCurrentMonth(nextMonthDate);
              setSelectedDate(toDateKey(nextMonthDate));
            }}
          />
          <Button
            type="button"
            variant="secondary"
            size="sm"
            className="hidden h-8 px-2.5 text-xs sm:inline-flex"
            onClick={() => {
              const tKey = todayKey();
              setSelectedDate(tKey);
              setCurrentMonth(startOfMonth(parseDateKey(tKey)));
            }}
          >
            {t("calendar.actions.today")}
          </Button>
        </div>
      ),
      actions: <AddTransactionButton />,
    },
    [monthKey, t],
  );

  const refQueryError = accountsError || categoriesError;

  const displayError =
    error ||
    (refQueryError ? extractErrorMessage(refQueryError, t) || t("calendar.errors.loadRefs") : null) ||
    (monthQueryError ? extractErrorMessage(monthQueryError, t) || t("calendar.errors.loadMonth") : null) ||
    (dayQueryError ? extractErrorMessage(dayQueryError, t) || t("calendar.errors.loadDay") : null);

  const renderDayDetail = (className?: string) => (
    <DayDetailPanel
      selectedDate={selectedDateObj}
      locale={locale}
      items={dayDetailItems}
      income={dayDetailIncome}
      expense={dayDetailExpense}
      transferCount={dayDetailTransferCount}
      net={dayDetailNet}
      loading={dayLoading}
      currency={calendarCurrency}
      labels={dayDetailLabels}
      onAdd={() => addWithDate(selectedDate)}
      onSelect={openReview}
      onEdit={openReview}
      onDeleteRequest={(item) => setPendingDeleteTxn(item)}
      className={className}
      onDragStart={(event, item) => {
        event.dataTransfer.setData(
          "application/kakeibo-txn",
          JSON.stringify({ id: item.id, fromDate: item.txnDate }),
        );
      }}
    />
  );

  return (
    <div className="mx-auto w-full max-w-7xl space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-3 rounded-[16px] border border-[var(--color-border-subtle)] bg-[var(--color-surface-default)] p-3 shadow-[var(--shadow-soft)]">
        <div className="flex flex-wrap items-center gap-2">
          <div className="inline-flex rounded-[10px] bg-[var(--color-bg-subtle)] p-0.5">
            <button
              type="button"
              onClick={() => setViewMode("month")}
              className={`rounded-[8px] px-2.5 py-1 text-xs font-semibold transition ${
                viewMode === "month"
                  ? "bg-white text-[var(--color-text-strong)] shadow-xs"
                  : "text-[var(--color-text-muted)] hover:text-[var(--color-text-strong)]"
              }`}
            >
              {t("calendar.view.month")}
            </button>
            <button
              type="button"
              onClick={() => setViewMode("week")}
              className={`rounded-[8px] px-2.5 py-1 text-xs font-semibold transition ${
                viewMode === "week"
                  ? "bg-white text-[var(--color-text-strong)] shadow-xs"
                  : "text-[var(--color-text-muted)] hover:text-[var(--color-text-strong)]"
              }`}
            >
              {t("calendar.view.week")}
            </button>
            <button
              type="button"
              onClick={() => setViewMode("day")}
              className={`rounded-[8px] px-2.5 py-1 text-xs font-semibold transition ${
                viewMode === "day"
                  ? "bg-white text-[var(--color-text-strong)] shadow-xs"
                  : "text-[var(--color-text-muted)] hover:text-[var(--color-text-strong)]"
              }`}
            >
              {t("calendar.view.day")}
            </button>
          </div>

          <select
            value={accountId}
            onChange={(e) => setAccountId(e.target.value)}
            className="h-9 rounded-[10px] border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-3 text-[13px] text-[var(--color-text-strong)] outline-none transition focus:border-[var(--color-primary-400)] focus:ring-4 focus:ring-[var(--focus-ring)]"
          >
            <option value="">{t("calendar.filters.allAccounts")}</option>
            {accounts.map((acct) => (
              <option key={acct.id} value={acct.id}>
                {acct.name}
              </option>
            ))}
          </select>

          <select
            value={type}
            onChange={(e) => setType(e.target.value as TypeFilter)}
            className="h-9 rounded-[10px] border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-3 text-[13px] text-[var(--color-text-strong)] outline-none transition focus:border-[var(--color-primary-400)] focus:ring-4 focus:ring-[var(--focus-ring)]"
          >
            <option value="">{t("calendar.filters.allTypes")}</option>
            <option value="expense">{t("calendar.type.expense")}</option>
            <option value="income">{t("calendar.type.income")}</option>
            <option value="transfer">{t("calendar.type.transfer")}</option>
          </select>

          <select
            value={categoryId}
            onChange={(e) => setCategoryId(e.target.value)}
            disabled={type === "transfer"}
            className="h-9 rounded-[10px] border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-3 text-[13px] text-[var(--color-text-strong)] outline-none transition focus:border-[var(--color-primary-400)] focus:ring-4 focus:ring-[var(--focus-ring)] disabled:opacity-50"
          >
            <option value="">{t("calendar.filters.allCategories")}</option>
            {categoryOptions.map((cat) => (
              <option key={cat.id} value={cat.id}>
                {cat.name}
              </option>
            ))}
          </select>

          {(accountId || type || categoryId) && (
            <Button type="button" variant="ghost" size="sm" onClick={clearFilters}>
              {t("calendar.filters.clear")}
            </Button>
          )}
        </div>

        <div className="ml-auto flex items-center gap-4 text-[13px] font-bold">
          {monthTotals.income > 0 ? (
            <span className="text-[var(--color-success-600)]">
              +{formatAmount(monthTotals.income, calendarCurrency)}
            </span>
          ) : null}
          {monthTotals.expense > 0 ? (
            <span className="text-[var(--color-error-700)]">
              -{formatAmount(monthTotals.expense, calendarCurrency)}
            </span>
          ) : null}
          <span className="text-[12px] font-medium text-[var(--color-text-muted)]">
            {monthTotals.count} {t("calendar.labels.txns")}
          </span>
        </div>
      </div>

      {showHint ? (
        <div className="flex items-center justify-between rounded-[14px] border border-[var(--color-primary-200)] bg-[var(--color-primary-50)] px-4 py-2.5 text-[13px] text-[var(--color-primary-900)]">
          <span>{t("calendar.hint.doubleClick")}</span>
          <button
            type="button"
            aria-label={t("calendar.actions.dismiss")}
            onClick={dismissHint}
            className="inline-flex h-6 w-6 items-center justify-center rounded-md text-[var(--color-primary-700)] hover:bg-[var(--color-primary-100)]"
          >
            <X className="h-4 w-4" />
          </button>
        </div>
      ) : null}

      {displayError ? (
        <div className="rounded-[14px] border border-[var(--color-error-200)] bg-[var(--color-error-50)] p-3 text-[13px] text-[var(--color-error-800)]">
          {displayError}
        </div>
      ) : null}

      {viewMode === "month" ? (
        <div
          data-ui="calendar-desktop-layout"
          className="grid grid-cols-1 items-start gap-4 lg:grid-cols-[minmax(0,1fr)_minmax(320px,420px)]"
        >
          <section className="min-w-0 overflow-hidden rounded-[18px] border border-[var(--color-border-subtle)] bg-[var(--color-surface-default)] shadow-[var(--shadow-soft)]">
            <div className="grid min-w-0 grid-cols-7 border-b border-[var(--color-border-subtle)] bg-[var(--color-surface-muted)]/50 text-center">
              {weekdayLabels.map((name) => (
                <div
                  key={name}
                  className="py-2.5 text-[11px] font-bold uppercase tracking-[0.08em] text-[var(--color-text-muted)]"
                >
                  {name}
                </div>
              ))}
            </div>

            {monthLoading ? (
              <div className="p-12 text-center text-[13px] text-[var(--color-text-muted)]">
                {t("calendar.loading.month")}
              </div>
            ) : (
              <div data-ui="calendar-month-grid" className="grid min-w-0 grid-cols-7">
                {gridDates.map((date, index) => {
                  const dateKey = toDateKey(date);
                  const agg = monthData[dateKey];
                  const isCurrent = date.getMonth() === currentMonth.getMonth();
                  const isSelected = dateKey === selectedDate;
                  const isTodayDate = dateKey === todayKey();
                  const isTopExp = topExpenseDates.has(dateKey);
                  const isIncomePos = (agg?.incomeTotal || 0) > (agg?.expenseTotal || 0);

                  const totalCells = gridDates.length;
                  const isFirstCol = index % 7 === 0;
                  const isLastCol = index % 7 === 6;
                  const isLastRow = index >= totalCells - 7;
                  const isBottomLeft = isLastRow && isFirstCol;
                  const isBottomRight = isLastRow && isLastCol;

                  return (
                    <CalendarDayCell
                      key={dateKey}
                      date={date}
                      dateKey={dateKey}
                      aggregate={agg}
                      isCurrentMonth={isCurrent}
                      isToday={isTodayDate}
                      isSelected={isSelected}
                      isTopExpense={isTopExp}
                      isIncomePositive={isIncomePos}
                      isDragOver={dragOverDate === dateKey}
                      isBottomLeft={isBottomLeft}
                      isBottomRight={isBottomRight}
                      isLastRow={isLastRow}
                      isLastCol={isLastCol}
                      currency={calendarCurrency}
                      locale={locale}
                      ariaLabel={`${date.toLocaleDateString(locale, { month: "long", day: "numeric" })}, ${agg?.expenseCount ?? 0} ${t("calendar.type.expense")}, ${agg?.incomeCount ?? 0} ${t("calendar.type.income")}`}
                      addLabel={t("nav.addTransaction")}
                      onSelect={() => selectDay(dateKey)}
                      onAdd={() => addWithDate(dateKey)}
                      onDragOver={(e) => {
                        e.preventDefault();
                        setDragOverDate(dateKey);
                      }}
                      onDragLeave={() => setDragOverDate(null)}
                      onDrop={async (e) => {
                        e.preventDefault();
                        setDragOverDate(null);
                        const raw = e.dataTransfer.getData("application/kakeibo-txn");
                        if (!raw) return;
                        try {
                          const payload = JSON.parse(raw);
                          if (payload?.id && payload?.fromDate !== dateKey) {
                            await moveTxnDate(payload.id, dateKey);
                          }
                        } catch {
                          // ignore invalid payloads
                        }
                      }}
                      onKeyDown={(e) => {
                        if (e.key === "Enter" || e.key === " ") {
                          e.preventDefault();
                          selectDay(dateKey);
                        }
                      }}
                    />
                  );
                })}
              </div>
            )}
          </section>

          <div data-ui="calendar-desktop-selected-day" className="hidden lg:block">
            {renderDayDetail()}
          </div>
        </div>
      ) : viewMode === "week" ? (
        <div
          data-ui="calendar-desktop-layout"
          className="grid grid-cols-1 items-start gap-4 lg:grid-cols-[minmax(0,1fr)_minmax(320px,420px)]"
        >
          <section className="overflow-hidden rounded-[18px] border border-[var(--color-border-subtle)] bg-[var(--color-surface-default)] shadow-[var(--shadow-soft)]">
            <header className="flex flex-wrap items-center justify-between gap-4 border-b border-[var(--color-border-subtle)] bg-[var(--color-surface-muted)]/50 px-4 py-3 md:px-6">
              <div>
                <h3 className="title-md text-[var(--color-text-strong)]">
                  {weekDates[0].toLocaleDateString(locale, { month: "short", day: "numeric" })} -{" "}
                  {weekDates[6].toLocaleDateString(locale, { month: "short", day: "numeric" })}
                </h3>
                <p className="supporting-text mt-0.5 text-[var(--color-text-muted)]">
                  {weekTotals.count} {t("calendar.labels.txns")} · {t("calendar.labels.net")}{" "}
                  <span
                    className={
                      weekNet >= 0 ? "text-[var(--color-success-600)]" : "text-[var(--color-error-700)]"
                    }
                  >
                    {weekNet >= 0 ? "+" : "-"}
                    {formatAmount(Math.abs(weekNet), calendarCurrency)}
                  </span>
                </p>
              </div>
              <div className="flex flex-wrap items-center gap-4 text-[12px] font-bold">
                {weekTotals.income > 0 ? (
                  <span className="text-[var(--color-success-600)]">
                    +{formatAmount(weekTotals.income, calendarCurrency)}
                  </span>
                ) : null}
                {weekTotals.expense > 0 ? (
                  <span className="text-[var(--color-error-700)]">
                    -{formatAmount(weekTotals.expense, calendarCurrency)}
                  </span>
                ) : null}
                <span className="font-normal text-[var(--color-text-muted)]">
                  Avg/day: -{formatAmount(weekAvgExpense, calendarCurrency)}
                </span>
              </div>
            </header>

            <div>
              {weekAggregates.map((day, idx) => {
                const weekdayLabel = weekdayLabels[day.date.getDay()];
                const isSelected = day.key === selectedDate;
                const isTodayDate = day.key === todayKey();
                const barWidth =
                  weekMaxExpense > 0 ? Math.min(100, Math.round((day.expense / weekMaxExpense) * 100)) : 0;
                const isTopExp = topExpenseDayKey === day.key;

                return (
                  <CalendarWeekRow
                    key={day.key}
                    date={day.date}
                    dateKey={day.key}
                    weekdayLabel={weekdayLabel}
                    income={day.income}
                    expense={day.expense}
                    count={day.count}
                    barWidth={barWidth}
                    showBar={weekMaxExpense > 0}
                    isSelected={isSelected}
                    isToday={isTodayDate}
                    isTopExpense={isTopExp}
                    isFirst={idx === 0}
                    isLast={idx === weekAggregates.length - 1}
                    hasDivider={idx > 0}
                    txnsLabel={t("calendar.labels.txns")}
                    currency={calendarCurrency}
                    onSelect={() => selectDay(day.key)}
                  />
                );
              })}
            </div>
          </section>

          <div data-ui="calendar-desktop-selected-day" className="hidden lg:block">
            {renderDayDetail()}
          </div>
        </div>
      ) : (
        <div className="mx-auto w-full max-w-2xl">{renderDayDetail()}</div>
      )}

      <Transition show={dayPanelOpen} as={Fragment}>
        <Dialog
          as="div"
          className="relative z-50 lg:hidden"
          onClose={() => {
            closeEdit();
            setDayPanelOpen(false);
            setSelectedReviewTxn(null);
          }}
        >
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
                      onClick={() => {
                        closeEdit();
                        setDayPanelOpen(false);
                        setSelectedReviewTxn(null);
                      }}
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
                        onSubmit={saveEdit}
                        onCancel={closeEdit}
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
                        onBack={() => setSelectedReviewTxn(null)}
                        onEdit={(txn) => {
                          const item = dayItems.find((i) => i.id === txn.transactionId);
                          if (item) openEdit(item);
                        }}
                        onDelete={(txn) => {
                          setDayPanelOpen(false);
                          setSelectedReviewTxn(null);
                          const item = dayItems.find((i) => i.id === txn.transactionId);
                          if (item) setPendingDeleteTxn(item);
                        }}
                      />
                    ) : (
                      renderDayDetail("h-full max-h-none rounded-none border-0 shadow-none")
                    )}
                  </div>
                </Dialog.Panel>
              </Transition.Child>
            </div>
          </div>
        </Dialog>
      </Transition>

      <Transition show={showCreateDialog} as={Fragment}>
        <Dialog as="div" className="relative z-50" onClose={closeCreateDialog}>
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
                      {t("nav.addTransaction")} ({createForm.txnDate})
                    </Dialog.Title>
                    <button
                      type="button"
                      onClick={closeCreateDialog}
                      className="inline-flex h-8 w-8 items-center justify-center rounded-[10px] text-[var(--color-text-muted)] hover:bg-[var(--color-surface-muted)]"
                    >
                      <X className="h-4 w-4" />
                    </button>
                  </div>

                  <TransactionEditorForm
                    form={createForm}
                    setForm={setCreateForm}
                    accounts={accounts}
                    categories={categories}
                    onSubmit={saveCreate}
                    onCancel={closeCreateDialog}
                    submitting={creating}
                    errorMessage={error}
                    submitLabel={t("common.save")}
                    submittingLabel={t("common.saving")}
                  />
                </Dialog.Panel>
              </Transition.Child>
            </div>
          </div>
        </Dialog>
      </Transition>

      <Transition show={Boolean(pendingDeleteTxn)} as={Fragment}>
        <Dialog as="div" className="relative z-50" onClose={() => setPendingDeleteTxn(null)}>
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
                    onClick={() => setPendingDeleteTxn(null)}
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
                              : resolveCategoryName(pendingDeleteTxn.categoryId) || resolveAccountName(pendingDeleteTxn.accountId))}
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
                          {pendingDeleteTxn.type === "income" ? "+" : pendingDeleteTxn.type === "transfer" ? "" : "-"}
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
                    <Button type="button" variant="secondary" onClick={() => setPendingDeleteTxn(null)}>
                      {t("common.cancel")}
                    </Button>
                    <Button type="button" variant="danger" leftIcon={<Trash2 className="h-4 w-4" />} onClick={confirmDeleteTxn}>
                      {t("transactions.confirm.deleteAction")}
                    </Button>
                  </div>
                </Dialog.Panel>
              </Transition.Child>
            </div>
          </div>
        </Dialog>
      </Transition>

      <TransactionScopedReviewSurface
        isOpen={reviewOpen}
        onClose={() => {
          closeEdit();
          setReviewOpen(false);
          setSelectedReviewTxn(null);
        }}
        title={selectedDateObj.toLocaleDateString(locale, {
          weekday: "long",
          day: "numeric",
          month: "long",
          year: "numeric",
        })}
        transactions={dayTransactions}
        selectedTransaction={selectedReviewTxn}
        onSelectTransaction={(txn) => setSelectedReviewTxn(txn)}
        editingTransaction={editing ? mapCalendarDayItemToTransaction(editing) : null}
        editContent={
          editing ? (
            <TransactionEditorForm
              form={editForm}
              setForm={setEditForm}
              accounts={accounts}
              categories={categories}
              preserveCategoryId={editing.categoryId}
              errors={editErrors}
              errorMessage={editError}
              submitting={editingSaving}
              onSubmit={saveEdit}
              onCancel={closeEdit}
              submitLabel={t("transactions.buttons.save")}
              submittingLabel={t("common.saving")}
            />
          ) : null
        }
        accountName={resolveAccountName}
        categoryName={resolveCategoryName}
        accountCurrency={resolveAccountCurrency}
        currency={calendarCurrency}
        locale={locale}
        isLoading={dayLoading}
        isError={Boolean(dayQueryError)}
        errorMessage={dayQueryError ? extractErrorMessage(dayQueryError, t) : null}
        onRetry={() => {
          queryClient.invalidateQueries({ queryKey: calendarKeys.day(selectedDate, monthFilters) });
        }}
        viewAllHref={calendarViewAllHref}
        onEdit={(txn) => {
          const item = dayItems.find((i) => i.id === txn.transactionId);
          if (item) {
            openEdit(item);
          }
        }}
        onDelete={(txn) => {
          setReviewOpen(false);
          const item = dayItems.find((i) => i.id === txn.transactionId);
          if (item) {
            setPendingDeleteTxn(item);
          }
        }}
      />
    </div>
  );
}
