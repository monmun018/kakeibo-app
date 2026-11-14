"use client";

import { FormEvent, useCallback, useMemo, useState, useSyncExternalStore } from "react";
import { startOfMonth } from "date-fns";
import { X } from "lucide-react";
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
  TransactionScopedReviewSurface,
  type Transaction,
  type TransactionFormErrors,
  type TransactionFormModel,
  updateTransactionWithSourceUnlock,
} from "../transactions";
import { calendarKeys, useCalendarDay, useCalendarSummary } from "./queries";
import type { CalendarDayAggregate, CalendarDayItem } from "./model";
import {
  CalendarCreateDialog,
  CalendarDeleteDialog,
  CalendarMobileReviewDialog,
} from "./components/CalendarDialogs";
import { CalendarFilterBar, CalendarMonthSection, CalendarWeekSection } from "./components/CalendarViews";
import { DayDetailPanel, type DayDetailItem } from "./components/DayDetailPanel";
import {
  CALENDAR_DESKTOP_MEDIA_QUERY,
  CALENDAR_HINT_KEY,
  CALENDAR_STATE_PATH,
  type CalendarTypeFilter,
  type CalendarViewMode,
  formatCalendarAmount,
  generateCalendarCommandKey,
  mapCalendarDayItemToTransaction,
  monthGrid,
  shiftDate,
  todayKey,
  toMonthKey,
  weekDays,
  weekdayNames,
} from "./calendar-helpers";
import { extractErrorMessage } from "../../lib/api-error";
import { createTransactionFormSchema } from "../../lib/form-schemas";
import { navigationState } from "../../lib/navigation-state";
import { useI18n } from "../../components/i18n-provider";
import { useNotification } from "../../components/notification-provider";
import { parseDateKey, toDateKey } from "../../lib/date-utils";

const EMPTY_ACCOUNTS: Account[] = [];
const EMPTY_CATEGORIES: Category[] = [];
const EMPTY_DAYS: CalendarDayAggregate[] = [];
const EMPTY_ITEMS: CalendarDayItem[] = [];

export function CalendarScreen() {
  const { t, lang } = useI18n();
  const notification = useNotification();
  const queryClient = useQueryClient();
  const locale = lang === "ja" ? "ja-JP" : lang === "vi" ? "vi-VN" : "en-US";

  const { data: accounts = EMPTY_ACCOUNTS, error: accountsError } = useAccounts();
  const { data: categories = EMPTY_CATEGORIES, error: categoriesError } = useCategories();

  const [currentMonth, setCurrentMonth] = useState<Date>(() => startOfMonth(new Date()));
  const [selectedDate, setSelectedDate] = useState<string>(todayKey());
  const [viewMode, setViewMode] = useState<CalendarViewMode>("month");
  const [accountId, setAccountId] = useState("");
  const [type, setType] = useState<CalendarTypeFilter>("");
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
      viewMode?: CalendarViewMode;
      accountId?: string;
      type?: CalendarTypeFilter;
      categoryId?: string;
    }>(CALENDAR_STATE_PATH);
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

    if (typeof window !== "undefined" && !localStorage.getItem(CALENDAR_HINT_KEY)) {
      setShowHint(true);
    }

    if (typeof window === "undefined") return () => {};
    const mql = window.matchMedia(CALENDAR_DESKTOP_MEDIA_QUERY);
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
  useSyncExternalStore(
    subscribeMountAndMedia,
    () => null,
    () => null,
  );

  const subscribeFilterPersistence = useCallback(
    (onStoreChange: () => void) => {
      void onStoreChange;
      navigationState.setFilters(CALENDAR_STATE_PATH, {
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
  useSyncExternalStore(
    subscribeFilterPersistence,
    () => null,
    () => null,
  );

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
    if (typeof window !== "undefined" && !window.matchMedia(CALENDAR_DESKTOP_MEDIA_QUERY).matches) {
      setDayPanelOpen(true);
    }
  };

  const dismissHint = () => {
    setShowHint(false);
    if (typeof window !== "undefined") localStorage.setItem(CALENDAR_HINT_KEY, "1");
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
  useSyncExternalStore(
    subscribeKeyboardShortcuts,
    () => null,
    () => null,
  );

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
          commandKey: generateCalendarCommandKey("transfer"),
          type: "transfer",
          accountId: createForm.accountId,
          toAccountId: createForm.toAccountId,
          amount,
          txnDate: createForm.txnDate || null,
          note: createForm.note || null,
        });
      } else {
        await createTransaction({
          commandKey: generateCalendarCommandKey("record"),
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
          commandKey: generateCalendarCommandKey("update"),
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
      await deleteTransaction(deletingTxn.id, generateCalendarCommandKey("delete"));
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
          commandKey: generateCalendarCommandKey("update"),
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
      if (typeof window !== "undefined" && !window.matchMedia(CALENDAR_DESKTOP_MEDIA_QUERY).matches) {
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
      <CalendarFilterBar
        viewMode={viewMode}
        onViewModeChange={setViewMode}
        accountId={accountId}
        onAccountIdChange={setAccountId}
        type={type}
        onTypeChange={setType}
        categoryId={categoryId}
        onCategoryIdChange={setCategoryId}
        accounts={accounts}
        categoryOptions={categoryOptions}
        onClearFilters={clearFilters}
        monthTotals={monthTotals}
        calendarCurrency={calendarCurrency}
      />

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
          <CalendarMonthSection
            weekdayLabels={weekdayLabels}
            monthLoading={monthLoading}
            gridDates={gridDates}
            monthData={monthData}
            currentMonth={currentMonth}
            selectedDate={selectedDate}
            topExpenseDates={topExpenseDates}
            dragOverDate={dragOverDate}
            setDragOverDate={setDragOverDate}
            calendarCurrency={calendarCurrency}
            locale={locale}
            onSelectDay={selectDay}
            onAddWithDate={addWithDate}
            onMoveTxnDate={moveTxnDate}
          />

          <div data-ui="calendar-desktop-selected-day" className="hidden lg:block">
            {renderDayDetail()}
          </div>
        </div>
      ) : viewMode === "week" ? (
        <div
          data-ui="calendar-desktop-layout"
          className="grid grid-cols-1 items-start gap-4 lg:grid-cols-[minmax(0,1fr)_minmax(320px,420px)]"
        >
          <CalendarWeekSection
            weekDates={weekDates}
            weekAggregates={weekAggregates}
            weekTotals={weekTotals}
            weekNet={weekNet}
            weekAvgExpense={weekAvgExpense}
            weekMaxExpense={weekMaxExpense}
            topExpenseDayKey={topExpenseDayKey}
            weekdayLabels={weekdayLabels}
            selectedDate={selectedDate}
            calendarCurrency={calendarCurrency}
            locale={locale}
            onSelectDay={selectDay}
          />

          <div data-ui="calendar-desktop-selected-day" className="hidden lg:block">
            {renderDayDetail()}
          </div>
        </div>
      ) : (
        <div className="mx-auto w-full max-w-2xl">{renderDayDetail()}</div>
      )}

      <CalendarMobileReviewDialog
        open={dayPanelOpen}
        onClose={() => {
          closeEdit();
          setDayPanelOpen(false);
          setSelectedReviewTxn(null);
        }}
        editing={editing}
        editForm={editForm}
        setEditForm={setEditForm}
        editErrors={editErrors}
        editError={editError}
        editingSaving={editingSaving}
        onSubmitEdit={saveEdit}
        onCancelEdit={closeEdit}
        selectedReviewTxn={selectedReviewTxn}
        onClearSelectedReviewTxn={() => setSelectedReviewTxn(null)}
        selectedDateObj={selectedDateObj}
        locale={locale}
        accounts={accounts}
        categories={categories}
        calendarCurrency={calendarCurrency}
        resolveAccountName={resolveAccountName}
        resolveCategoryName={resolveCategoryName}
        resolveAccountCurrency={resolveAccountCurrency}
        onEditFromDetail={(txn) => {
          const item = dayItems.find((i) => i.id === txn.transactionId);
          if (item) openEdit(item);
        }}
        onDeleteFromDetail={(txn) => {
          setDayPanelOpen(false);
          setSelectedReviewTxn(null);
          const item = dayItems.find((i) => i.id === txn.transactionId);
          if (item) setPendingDeleteTxn(item);
        }}
        dayDetailNode={renderDayDetail("h-full max-h-none rounded-none border-0 shadow-none")}
      />

      <CalendarCreateDialog
        open={showCreateDialog}
        onClose={closeCreateDialog}
        form={createForm}
        setForm={setCreateForm}
        accounts={accounts}
        categories={categories}
        submitting={creating}
        errorMessage={error}
        onSubmit={saveCreate}
      />

      <CalendarDeleteDialog
        pendingDeleteTxn={pendingDeleteTxn}
        onClose={() => setPendingDeleteTxn(null)}
        onConfirm={confirmDeleteTxn}
        locale={locale}
        resolveAccountName={resolveAccountName}
        resolveCategoryName={resolveCategoryName}
      />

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
