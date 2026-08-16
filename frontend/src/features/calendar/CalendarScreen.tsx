"use client";

import { Dialog, Popover, Transition } from "@headlessui/react";
import { Fragment, FormEvent, useCallback, useEffect, useMemo, useState } from "react";
import { ChevronDown, ChevronLeft, ChevronRight, Plus, X } from "lucide-react";
import { Button } from "../../components/button";
import { ProtectedShell } from "../../components/protected-shell";
import { listAccounts, type Account } from "../accounts";
import { listCategories, type Category } from "../categories";
import {
  createTransaction,
  deleteTransaction,
  updateTransaction,
  TransactionFormFields,
  type TransactionFormModel,
} from "../transactions";
import { listCalendarDay, listCalendarMonth } from "./api";
import type {
  CalendarDayAggregate,
  CalendarDayItem,
  CalendarDayResponse,
} from "./model";
import { CalendarDayCell } from "./components/CalendarDayCell";
import { CalendarWeekRow } from "./components/CalendarWeekRow";
import { DayDetailPanel, type DayDetailItem } from "./components/DayDetailPanel";
import { CompactHeader } from "../../components/ui/page-header";
import { extractErrorMessage } from "../../lib/api-error";
import { formatCalendarCompactAmount } from "../../lib/calendar-compact-amount";
import { formatNumberAmount } from "../../lib/money-format";
import { navigationState } from "../../lib/navigation-state";
import { useI18n } from "../../components/i18n-provider";
import { useNotification } from "../../components/notification-provider";

type ViewMode = "month" | "week" | "day";
type TypeFilter = "" | "income" | "expense" | "transfer";

const STATE_PATH = "/calendar";
const HINT_KEY = "calendar:hint:dblclick";

function toMonthKey(date: Date) {
  const y = date.getFullYear();
  const m = String(date.getMonth() + 1).padStart(2, "0");
  return `${y}-${m}`;
}

function toDateKey(date: Date) {
  const y = date.getFullYear();
  const m = String(date.getMonth() + 1).padStart(2, "0");
  const d = String(date.getDate()).padStart(2, "0");
  return `${y}-${m}-${d}`;
}

function parseDateKey(key: string) {
  const [y, m, d] = key.split("-").map(Number);
  return new Date(y, m - 1, d);
}

function monthStart(date: Date) {
  return new Date(date.getFullYear(), date.getMonth(), 1);
}

function monthEnd(date: Date) {
  return new Date(date.getFullYear(), date.getMonth() + 1, 0);
}

function shiftDate(key: string, delta: number) {
  const d = parseDateKey(key);
  d.setDate(d.getDate() + delta);
  return toDateKey(d);
}

function formatAmount(value: number) {
  return formatNumberAmount(Number(value || 0));
}

function summarizeDayItems(items: CalendarDayItem[]) {
  const incomeTotal = items
    .filter((item) => item.type === "income")
    .reduce((sum, item) => sum + Math.abs(Number(item.amount || 0)), 0);
  const expenseTotal = items
    .filter((item) => item.type === "expense")
    .reduce((sum, item) => sum + Math.abs(Number(item.amount || 0)), 0);
  const transferCount = items.filter((item) => item.type === "transfer").length;
  const incomeCount = items.filter((item) => item.type === "income").length;
  const expenseCount = items.filter((item) => item.type === "expense").length;
  return {
    incomeTotal,
    expenseTotal,
    transferCount,
    incomeCount,
    expenseCount,
    transactionCount: items.length,
    net: incomeTotal - expenseTotal,
  };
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
  const start = monthStart(monthDate);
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

type MonthYearPickerPanelProps = {
  currentMonth: Date;
  monthShortNames: string[];
  onPick: (year: number, month: number) => void;
  locale: string;
};

function MonthYearPickerPanel({ currentMonth, monthShortNames, onPick, locale }: MonthYearPickerPanelProps) {
  const [viewYear, setViewYear] = useState(currentMonth.getFullYear());
  const currentYear = currentMonth.getFullYear();
  const currentMonthIdx = currentMonth.getMonth();
  const today = new Date();
  const thisYear = today.getFullYear();
  const thisMonthIdx = today.getMonth();
  const yearLabel = new Date(viewYear, 0, 1).toLocaleDateString(locale, { year: "numeric" });

  return (
    <div className="p-3">
      <div className="mb-2 flex items-center justify-between">
        <button
          type="button"
          aria-label={String(viewYear - 1)}
          onClick={() => setViewYear((y) => y - 1)}
          className="inline-flex h-8 w-8 items-center justify-center rounded-[10px] text-[var(--color-text-muted)] transition hover:bg-[var(--color-surface-muted)] hover:text-[var(--color-text-strong)]"
        >
          <ChevronLeft className="h-4 w-4" />
        </button>
        <p className="text-[14px] font-bold tracking-[var(--tracking-medium)] text-[var(--color-text-strong)]">
          {yearLabel}
        </p>
        <button
          type="button"
          aria-label={String(viewYear + 1)}
          onClick={() => setViewYear((y) => y + 1)}
          className="inline-flex h-8 w-8 items-center justify-center rounded-[10px] text-[var(--color-text-muted)] transition hover:bg-[var(--color-surface-muted)] hover:text-[var(--color-text-strong)]"
        >
          <ChevronRight className="h-4 w-4" />
        </button>
      </div>
      <div className="grid grid-cols-3 gap-1.5">
        {monthShortNames.map((name, idx) => {
          const isCurrent = viewYear === currentYear && idx === currentMonthIdx;
          const isThisMonth = viewYear === thisYear && idx === thisMonthIdx;
          return (
            <button
              key={name}
              type="button"
              onClick={() => onPick(viewYear, idx)}
              className={`inline-flex h-10 items-center justify-center rounded-[10px] text-[13px] font-semibold transition ${
                isCurrent
                  ? "bg-[linear-gradient(135deg,var(--color-primary-800)_0%,var(--color-primary-500)_100%)] text-white shadow-[var(--shadow-button-primary)]"
                  : isThisMonth
                    ? "border border-[var(--color-primary-300)] bg-[var(--color-primary-50)] text-[var(--color-primary-900)]"
                    : "text-[var(--color-text-base)] hover:bg-[var(--color-surface-muted)]"
              }`}
            >
              {name}
            </button>
          );
        })}
      </div>
    </div>
  );
}

export function CalendarScreen() {
  const { t, lang } = useI18n();
  const notification = useNotification();
  const locale = lang === "ja" ? "ja-JP" : lang === "vi" ? "vi-VN" : "en-US";
  const [accounts, setAccounts] = useState<Account[]>([]);
  const [categories, setCategories] = useState<Category[]>([]);
  const [currentMonth, setCurrentMonth] = useState<Date>(() => monthStart(new Date()));
  const [selectedDate, setSelectedDate] = useState<string>(todayKey());
  const [viewMode, setViewMode] = useState<ViewMode>("month");
  const [accountId, setAccountId] = useState("");
  const [type, setType] = useState<TypeFilter>("");
  const [categoryId, setCategoryId] = useState("");
  const [showHint, setShowHint] = useState(false);
  const [monthData, setMonthData] = useState<Record<string, CalendarDayAggregate>>({});
  const [dayData, setDayData] = useState<CalendarDayResponse | null>(null);
  const [monthLoading, setMonthLoading] = useState(false);
  const [dayLoading, setDayLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [dragOverDate, setDragOverDate] = useState<string | null>(null);
  const [pendingDeleteTxn, setPendingDeleteTxn] = useState<CalendarDayItem | null>(null);
  const [editing, setEditing] = useState<CalendarDayItem | null>(null);
  const [dayPanelOpen, setDayPanelOpen] = useState(false);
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
  const [editAmount, setEditAmount] = useState("");
  const [editDate, setEditDate] = useState("");
  const [editNote, setEditNote] = useState("");

  const loadRefs = useCallback(async () => {
    try {
      const [acctRes, catRes] = await Promise.all([
        listAccounts(),
        listCategories(),
      ]);
      setAccounts(acctRes);
      setCategories(catRes);
    } catch (err: any) {
      setError(extractErrorMessage(err, t) || t("calendar.errors.loadRefs"));
    }
  }, [t]);

  const loadMonthForDate = useCallback(
    async (monthDate: Date) => {
      setMonthLoading(true);
      setError(null);
      try {
        const data = await listCalendarMonth({
          month: toMonthKey(monthDate),
          accountId: accountId || undefined,
          type: type || undefined,
          categoryId: categoryId || undefined,
        });
        const mapped = Object.fromEntries(data.days.map((day) => [day.date, day]));
        setMonthData(mapped);
      } catch (err: any) {
        setError(extractErrorMessage(err, t) || t("calendar.errors.loadMonth"));
      } finally {
        setMonthLoading(false);
      }
    },
    [accountId, categoryId, t, type],
  );

  const loadMonth = useCallback(async () => loadMonthForDate(currentMonth), [currentMonth, loadMonthForDate]);

  const loadDayForDate = useCallback(
    async (dateKey: string) => {
      setDayLoading(true);
      setError(null);
      try {
        const data = await listCalendarDay({
          date: dateKey,
          accountId: accountId || undefined,
          type: type || undefined,
          categoryId: categoryId || undefined,
        });
        setDayData({
          ...data,
          items: data.items.map((item) => ({
            ...item,
            toAccountId: item.toAccountId,
          })),
        });
      } catch (err: any) {
        setError(extractErrorMessage(err, t) || t("calendar.errors.loadDay"));
      } finally {
        setDayLoading(false);
      }
    },
    [accountId, categoryId, t, type],
  );

  const loadDay = useCallback(async () => loadDayForDate(selectedDate), [loadDayForDate, selectedDate]);

  useEffect(() => {
    loadRefs();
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
  }, [loadRefs]);

  useEffect(() => {
    navigationState.setFilters(STATE_PATH, {
      month: toMonthKey(currentMonth),
      selectedDate,
      viewMode,
      accountId,
      type,
      categoryId,
    });
  }, [accountId, categoryId, currentMonth, selectedDate, type, viewMode]);

  useEffect(() => {
    loadMonth();
  }, [loadMonth]);

  useEffect(() => {
    loadDay();
  }, [loadDay]);

  useEffect(() => {
    if (typeof window === "undefined") return;
    const mql = window.matchMedia("(min-width: 1280px)");
    const onChange = (event: MediaQueryListEvent) => {
      if (event.matches) setDayPanelOpen(false);
    };
    if (mql.matches) setDayPanelOpen(false);
    mql.addEventListener("change", onChange);
    return () => mql.removeEventListener("change", onChange);
  }, []);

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
    if (typeof window !== "undefined" && !window.matchMedia("(min-width: 1280px)").matches) {
      setDayPanelOpen(true);
    }
  };

  const dismissHint = () => {
    setShowHint(false);
    if (typeof window !== "undefined") localStorage.setItem(HINT_KEY, "1");
  };

  useEffect(() => {
    const onKeyDown = (event: KeyboardEvent) => {
      if (showCreateDialog || Boolean(editing) || Boolean(pendingDeleteTxn)) return;
      const target = event.target as HTMLElement | null;
      if (target && (target.tagName === "INPUT" || target.tagName === "TEXTAREA" || target.tagName === "SELECT"))
        return;
      if (event.key === "ArrowLeft") {
        const next = shiftDate(selectedDate, -1);
        setSelectedDate(next);
        setCurrentMonth(monthStart(parseDateKey(next)));
      } else if (event.key === "ArrowRight") {
        const next = shiftDate(selectedDate, 1);
        setSelectedDate(next);
        setCurrentMonth(monthStart(parseDateKey(next)));
      } else if (event.key.toLowerCase() === "j") {
        const next = shiftDate(selectedDate, 7);
        setSelectedDate(next);
        setCurrentMonth(monthStart(parseDateKey(next)));
      } else if (event.key.toLowerCase() === "k") {
        const next = shiftDate(selectedDate, -7);
        setSelectedDate(next);
        setCurrentMonth(monthStart(parseDateKey(next)));
      } else if (event.key.toLowerCase() === "n") {
        addWithDate(selectedDate);
      }
    };
    window.addEventListener("keydown", onKeyDown);
    return () => window.removeEventListener("keydown", onKeyDown);
  }, [editing, pendingDeleteTxn, selectedDate, showCreateDialog]);

  const selectedDateObj = useMemo(() => parseDateKey(selectedDate), [selectedDate]);
  const monthLabel = currentMonth.toLocaleDateString(locale, { year: "numeric", month: "long" });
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
  const monthShortNames = useMemo(
    () =>
      Array.from({ length: 12 }).map((_, idx) => new Date(2024, idx, 1).toLocaleDateString(locale, { month: "short" })),
    [locale],
  );
  const monthTotals = useMemo(() => {
    const monthKey = toMonthKey(currentMonth);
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
  }, [monthData, currentMonth]);

  const topExpenseDates = useMemo(() => {
    const monthKey = toMonthKey(currentMonth);
    const candidates = Object.entries(monthData)
      .filter(([dateKey, agg]) => dateKey.startsWith(monthKey) && (agg.expenseTotal || 0) > 0)
      .sort((a, b) => (b[1].expenseTotal || 0) - (a[1].expenseTotal || 0))
      .slice(0, 3)
      .map(([dateKey]) => dateKey);
    return new Set(candidates);
  }, [monthData, currentMonth]);

  const categoryOptions = useMemo(() => {
    if (!type || type === "transfer") return categories;
    return categories.filter((category) => category.type === type);
  }, [categories, type]);

  const calendarCurrency = useMemo(() => {
    if (accountId) return accounts.find((account) => account.id === accountId)?.currency;
    const currencies = new Set(accounts.map((account) => account.currency).filter(Boolean));
    return currencies.size === 1 ? currencies.values().next().value : undefined;
  }, [accountId, accounts]);

  useEffect(() => {
    if (!categoryId) return;
    const exists = categoryOptions.some((category) => category.id === categoryId);
    if (!exists) setCategoryId("");
  }, [categoryId, categoryOptions]);

  const accountCurrency = useCallback(
    (id?: string) => accounts.find((account) => account.id === id)?.currency || "",
    [accounts],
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
      if (!currency && createForm.type !== "transfer") throw new Error(t("transactions.errors.accountCurrencyMissing"));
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
      const createdMonth = monthStart(parseDateKey(createdDate));
      setCreateForm((prev) => ({ ...prev, amount: "", note: "" }));
      setShowCreateDialog(false);
      setSelectedDate(createdDate);
      setCurrentMonth(createdMonth);
      await Promise.all([loadMonthForDate(createdMonth), loadDayForDate(createdDate)]);
      notification.success(t("transactions.created"));
    } catch (err: any) {
      setError(extractErrorMessage(err, t) || t("transactions.errors.saveFailed"));
    } finally {
      setCreating(false);
    }
  };

  const openEdit = (item: CalendarDayItem) => {
    setEditing(item);
    setEditAmount(String(Math.abs(item.amount || 0)));
    setEditDate(item.txnDate || selectedDate);
    setEditNote(item.note || "");
  };

  const closeEdit = () => {
    setEditing(null);
    setEditAmount("");
    setEditDate("");
    setEditNote("");
  };

  const saveEdit = async (event: FormEvent) => {
    event.preventDefault();
    if (!editing) return;
    setError(null);
    try {
      if (editing.type === "transfer") {
        throw new Error(
          "Transfer entry cannot be edited from calendar detail. Move it directly on calendar or recreate it.",
        );
      }
      const amount = Number(editAmount || 0);
      if (!Number.isFinite(amount) || amount <= 0) throw new Error(t("calendar.errors.amountInvalid"));
      const account = accounts.find((item) => item.id === editing.accountId);
      if (!account) throw new Error(t("transactions.errors.accountCurrencyMissing"));
      await updateTransaction(editing.id, {
        commandKey: generateCommandKey("update"),
        type: editing.type,
        accountId: editing.accountId,
        categoryId: editing.categoryId || null,
        currency: account.currency,
        amount,
        txnDate: editDate,
        note: editNote || null,
      });
      closeEdit();
      await Promise.all([loadDay(), loadMonth()]);
      notification.success(t("calendar.status.updated"));
    } catch (err: any) {
      setError(extractErrorMessage(err, t) || t("calendar.errors.update"));
    }
  };

  const confirmDeleteTxn = async () => {
    const deletingTxn = pendingDeleteTxn;
    if (!deletingTxn) return;
    setPendingDeleteTxn(null);
    setError(null);
    try {
      await deleteTransaction(deletingTxn.id, generateCommandKey("delete"));
      setDayData((prev) => {
        if (!prev) return prev;
        const nextItems = prev.items.filter((item) => item.id !== deletingTxn.id);
        if (nextItems.length === prev.items.length) return prev;
        const summary = summarizeDayItems(nextItems);
        setMonthData((prevMonth) => {
          if (!prevMonth[prev.date]) return prevMonth;
          return {
            ...prevMonth,
            [prev.date]: {
              ...prevMonth[prev.date],
              ...summary,
            },
          };
        });
        return {
          ...prev,
          ...summary,
          items: nextItems,
        };
      });
      notification.success(t("calendar.status.deleted"));
    } catch (err: any) {
      setError(extractErrorMessage(err, t) || t("calendar.errors.delete"));
    }
  };

  const moveTxnDate = async (txnId: string, toDate: string) => {
    setError(null);
    try {
      const sourceItem = dayData?.items.find((item) => item.id === txnId);
      if (!sourceItem) throw new Error("Transaction not found in current day snapshot");
      await updateTransaction(txnId, {
        commandKey: generateCommandKey("update"),
        accountId: sourceItem.accountId,
        toAccountId: sourceItem.type === "transfer" ? sourceItem.toAccountId || null : null,
        categoryId: sourceItem.categoryId || null,
        type: sourceItem.type,
        currency: sourceItem.currency,
        amount: Math.abs(sourceItem.amount),
        txnDate: toDate,
        note: sourceItem.note || null,
      });
      notification.success(`${t("calendar.status.movedTo")} ${toDate}.`);
      await Promise.all([loadDay(), loadMonth()]);
      return true;
    } catch (err: any) {
      setError(extractErrorMessage(err, t) || t("calendar.errors.move"));
      return false;
    }
  };

  const dayDetailItems: DayDetailItem[] = (dayData?.items ?? []).map((item) => ({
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
  }));
  const dayDetailIncome = dayData?.incomeTotal ?? selectedDayAggregate?.incomeTotal ?? 0;
  const dayDetailExpense = dayData?.expenseTotal ?? selectedDayAggregate?.expenseTotal ?? 0;
  const dayDetailTransferCount = dayData?.transferCount ?? selectedDayAggregate?.transferCount ?? 0;
  const dayDetailNet = dayData?.net ?? selectedDayAggregate?.net ?? 0;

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
    addLabel: t("calendar.actions.add"),
    editLabel: t("calendar.actions.edit"),
    deleteLabel: t("calendar.actions.delete"),
    transferLabel: t("calendar.type.transfer"),
    dragToAnother: t("calendar.actions.dragToAnotherDay"),
  };

  const renderDayDetail = () => (
    <DayDetailPanel
      selectedDate={selectedDateObj}
      locale={locale}
      items={dayDetailItems}
      income={dayDetailIncome}
      expense={dayDetailExpense}
      transferCount={dayDetailTransferCount}
      net={dayDetailNet}
      loading={dayLoading}
      labels={dayDetailLabels}
      onAdd={() => addWithDate(selectedDate)}
      onEdit={openEdit}
      onDeleteRequest={(item) => setPendingDeleteTxn(item)}
      onDragStart={(event, item) => {
        event.dataTransfer.setData("application/kakeibo-txn", JSON.stringify({ id: item.id, fromDate: item.txnDate }));
      }}
    />
  );

  return (
    <ProtectedShell title={t("calendar.title")} hideContentHeader>
      <div className="mx-auto w-full max-w-7xl space-y-4">
        <CompactHeader
          title={t("calendar.title")}
          controls={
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

              <div className="flex items-center gap-0.5 rounded-[10px] border border-[var(--color-border-default)] bg-[var(--color-surface-default)] p-0.5 shadow-xs">
                <button
                  type="button"
                  aria-label={t("calendar.actions.prev")}
                  onClick={() => {
                    if (viewMode === "month") {
                      setCurrentMonth((prev) => new Date(prev.getFullYear(), prev.getMonth() - 1, 1));
                    } else if (viewMode === "week") {
                      const next = shiftDate(selectedDate, -7);
                      setSelectedDate(next);
                      setCurrentMonth(monthStart(parseDateKey(next)));
                    } else {
                      const next = shiftDate(selectedDate, -1);
                      setSelectedDate(next);
                      setCurrentMonth(monthStart(parseDateKey(next)));
                    }
                  }}
                  className="inline-flex h-7 w-7 items-center justify-center rounded-[7px] text-[var(--color-text-muted)] transition hover:bg-[var(--color-surface-muted)] hover:text-[var(--color-text-strong)]"
                >
                  <ChevronLeft className="h-3.5 w-3.5" />
                </button>

                <Popover className="relative">
                  <Popover.Button className="inline-flex h-7 items-center gap-1 rounded-[7px] px-2 text-xs font-bold text-[var(--color-text-strong)] transition hover:bg-[var(--color-surface-muted)] focus:outline-none">
                    <span className="whitespace-nowrap">{monthLabel}</span>
                    <ChevronDown className="h-3 w-3 text-[var(--color-text-muted)]" />
                  </Popover.Button>
                  <Transition
                    as={Fragment}
                    enter="transition ease-out duration-100"
                    enterFrom="transform opacity-0 scale-95"
                    enterTo="transform opacity-100 scale-100"
                    leave="transition ease-in duration-75"
                    leaveFrom="transform opacity-100 scale-100"
                    leaveTo="transform opacity-0 scale-95"
                  >
                    <Popover.Panel className="absolute left-1/2 z-30 mt-2 w-72 -translate-x-1/2 rounded-[16px] border border-[var(--color-border-subtle)] bg-[var(--color-surface-default)] shadow-[var(--shadow-raised)]">
                      {({ close }) => (
                        <MonthYearPickerPanel
                          currentMonth={currentMonth}
                          monthShortNames={monthShortNames}
                          locale={locale}
                          onPick={(year, monthIdx) => {
                            const pickedMonth = new Date(year, monthIdx, 1);
                            setCurrentMonth(pickedMonth);
                            setSelectedDate(toDateKey(pickedMonth));
                            close();
                          }}
                        />
                      )}
                    </Popover.Panel>
                  </Transition>
                </Popover>

                <button
                  type="button"
                  aria-label={t("calendar.actions.next")}
                  onClick={() => {
                    if (viewMode === "month") {
                      setCurrentMonth((prev) => new Date(prev.getFullYear(), prev.getMonth() + 1, 1));
                    } else if (viewMode === "week") {
                      const next = shiftDate(selectedDate, 7);
                      setSelectedDate(next);
                      setCurrentMonth(monthStart(parseDateKey(next)));
                    } else {
                      const next = shiftDate(selectedDate, 1);
                      setSelectedDate(next);
                      setCurrentMonth(monthStart(parseDateKey(next)));
                    }
                  }}
                  className="inline-flex h-7 w-7 items-center justify-center rounded-[7px] text-[var(--color-text-muted)] transition hover:bg-[var(--color-surface-muted)] hover:text-[var(--color-text-strong)]"
                >
                  <ChevronRight className="h-3.5 w-3.5" />
                </button>
              </div>

              <Button
                type="button"
                variant="secondary"
                size="sm"
                className="hidden h-8 px-2.5 text-xs sm:inline-flex"
                onClick={() => {
                  const tKey = todayKey();
                  setSelectedDate(tKey);
                  setCurrentMonth(monthStart(parseDateKey(tKey)));
                }}
              >
                {t("calendar.actions.today")}
              </Button>
            </div>
          }
          actions={
            <button
              type="button"
              onClick={() => addWithDate(selectedDate)}
              className="inline-flex h-10 w-10 shrink-0 items-center justify-center gap-1.5 whitespace-nowrap rounded-[12px] bg-[linear-gradient(135deg,var(--color-primary-800)_0%,var(--color-primary-500)_100%)] text-sm font-semibold text-white shadow-[var(--shadow-button-primary)] transition hover:brightness-[0.98] sm:w-auto sm:px-4"
            >
              <Plus className="h-4 w-4 shrink-0" />
              <span className="hidden sm:inline">{t("calendar.actions.add")}</span>
            </button>
          }
        />

        <div className="flex flex-wrap items-center gap-3 rounded-[16px] border border-[var(--color-border-subtle)] bg-[var(--color-surface-default)] p-3 shadow-[var(--shadow-soft)]">
          <div className="flex flex-wrap items-center gap-2">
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
              <span className="text-[var(--color-success-600)]">+{formatAmount(monthTotals.income)}</span>
            ) : null}
            {monthTotals.expense > 0 ? (
              <span className="text-[var(--color-error-700)]">-{formatAmount(monthTotals.expense)}</span>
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

        {error ? (
          <div className="rounded-[14px] border border-[var(--color-error-200)] bg-[var(--color-error-50)] p-3 text-[13px] text-[var(--color-error-800)]">
            {error}
          </div>
        ) : null}

        {viewMode === "month" ? (
          <div className="grid grid-cols-1 items-start gap-4 xl:grid-cols-[1fr,360px]">
            <section className="min-w-0 overflow-hidden rounded-[18px] border border-[var(--color-border-subtle)] bg-[var(--color-surface-default)] shadow-[var(--shadow-soft)]">
              <div className="grid min-w-0 grid-cols-7 border-b border-[var(--color-border-subtle)] bg-[var(--color-surface-muted)]/50 text-center">
                {weekdayLabels.map((name) => (
                  <div key={name} className="py-2.5 text-[11px] font-bold uppercase tracking-[0.08em] text-[var(--color-text-muted)]">
                    {name}
                  </div>
                ))}
              </div>

              {monthLoading ? (
                <div className="p-12 text-center text-[13px] text-[var(--color-text-muted)]">{t("calendar.loading.month")}</div>
              ) : (
                <div data-ui="calendar-month-grid" className="grid min-w-0 grid-cols-7">
                  {gridDates.map((date) => {
                    const dateKey = toDateKey(date);
                    const agg = monthData[dateKey];
                    const isCurrent = date.getMonth() === currentMonth.getMonth();
                    const isSelected = dateKey === selectedDate;
                    const isTodayDate = dateKey === todayKey();
                    const isTopExp = topExpenseDates.has(dateKey);
                    const isIncomePos = (agg?.incomeTotal || 0) > (agg?.expenseTotal || 0);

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
                        locale={locale}
                        currency={calendarCurrency}
                        ariaLabel={`${date.toLocaleDateString(locale, { month: "long", day: "numeric" })}, ${agg?.expenseCount ?? 0} ${t("calendar.type.expense")}, ${agg?.incomeCount ?? 0} ${t("calendar.type.income")}`}
                        addLabel={t("calendar.actions.add")}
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

            <div className="hidden xl:block">{renderDayDetail()}</div>
          </div>
        ) : viewMode === "week" ? (
          <div className="grid grid-cols-1 items-start gap-4 xl:grid-cols-[1fr,360px]">
            <section className="overflow-hidden rounded-[18px] border border-[var(--color-border-subtle)] bg-[var(--color-surface-default)] shadow-[var(--shadow-soft)]">
              <header className="flex flex-wrap items-center justify-between gap-4 border-b border-[var(--color-border-subtle)] bg-[var(--color-surface-muted)]/50 px-4 py-3 md:px-6">
                <div>
                  <h3 className="title-md text-[var(--color-text-strong)]">
                    {weekDates[0].toLocaleDateString(locale, { month: "short", day: "numeric" })} -{" "}
                    {weekDates[6].toLocaleDateString(locale, { month: "short", day: "numeric" })}
                  </h3>
                  <p className="supporting-text mt-0.5 text-[var(--color-text-muted)]">
                    {weekTotals.count} {t("calendar.labels.txns")} · {t("calendar.labels.net")}{" "}
                    <span className={weekNet >= 0 ? "text-[var(--color-success-600)]" : "text-[var(--color-error-700)]"}>
                      {weekNet >= 0 ? "+" : "-"}
                      {formatAmount(Math.abs(weekNet))}
                    </span>
                  </p>
                </div>
                <div className="flex flex-wrap items-center gap-4 text-[12px] font-bold">
                  {weekTotals.income > 0 ? (
                    <span className="text-[var(--color-success-600)]">+{formatAmount(weekTotals.income)}</span>
                  ) : null}
                  {weekTotals.expense > 0 ? (
                    <span className="text-[var(--color-error-700)]">-{formatAmount(weekTotals.expense)}</span>
                  ) : null}
                  <span className="font-normal text-[var(--color-text-muted)]">
                    Avg/day: -{formatAmount(weekAvgExpense)}
                  </span>
                </div>
              </header>

              <div>
                {weekAggregates.map((day, idx) => {
                  const weekdayLabel = weekdayLabels[day.date.getDay()];
                  const isSelected = day.key === selectedDate;
                  const isTodayDate = day.key === todayKey();
                  const barWidth = weekMaxExpense > 0 ? Math.min(100, Math.round((day.expense / weekMaxExpense) * 100)) : 0;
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
                      onSelect={() => selectDay(day.key)}
                    />
                  );
                })}
              </div>
            </section>

            <div className="hidden xl:block">{renderDayDetail()}</div>
          </div>
        ) : (
          <div className="mx-auto w-full max-w-2xl">{renderDayDetail()}</div>
        )}
      </div>

      <Transition show={dayPanelOpen} as={Fragment}>
        <Dialog as="div" className="relative z-50 xl:hidden" onClose={() => setDayPanelOpen(false)}>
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

          <div className="fixed inset-0 overflow-y-auto p-4">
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
                <Dialog.Panel className="w-full max-w-lg overflow-hidden rounded-[24px] border border-[var(--color-border-default)] bg-[var(--color-surface-default)] shadow-xl">
                  <div className="flex items-center justify-between border-b border-[var(--color-border-subtle)] px-4 py-3">
                    <Dialog.Title className="text-[15px] font-bold text-[var(--color-text-strong)]">
                      {selectedDateObj.toLocaleDateString(locale, { weekday: "short", month: "short", day: "numeric" })}
                    </Dialog.Title>
                    <button
                      type="button"
                      onClick={() => setDayPanelOpen(false)}
                      className="inline-flex h-8 w-8 items-center justify-center rounded-[10px] text-[var(--color-text-muted)] hover:bg-[var(--color-surface-muted)]"
                    >
                      <X className="h-4 w-4" />
                    </button>
                  </div>
                  <div className="p-4">{renderDayDetail()}</div>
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
                      {t("calendar.actions.add")} ({createForm.txnDate})
                    </Dialog.Title>
                    <button
                      type="button"
                      onClick={closeCreateDialog}
                      className="inline-flex h-8 w-8 items-center justify-center rounded-[10px] text-[var(--color-text-muted)] hover:bg-[var(--color-surface-muted)]"
                    >
                      <X className="h-4 w-4" />
                    </button>
                  </div>

                  <form onSubmit={saveCreate} className="mt-4 space-y-4">
                    <TransactionFormFields
                      form={createForm}
                      setForm={setCreateForm}
                      accounts={accounts}
                      categories={categories}
                    />

                    <div className="flex items-center justify-end gap-2 pt-2">
                      <Button type="button" variant="secondary" onClick={closeCreateDialog} disabled={creating}>
                        {t("common.cancel")}
                      </Button>
                      <Button type="submit" disabled={creating}>
                        {creating ? t("common.saving") : t("common.save")}
                      </Button>
                    </div>
                  </form>
                </Dialog.Panel>
              </Transition.Child>
            </div>
          </div>
        </Dialog>
      </Transition>

      <Transition show={Boolean(editing)} as={Fragment}>
        <Dialog as="div" className="relative z-50" onClose={closeEdit}>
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
                <Dialog.Panel className="w-full max-w-md overflow-hidden rounded-[24px] border border-[var(--color-border-default)] bg-[var(--color-surface-default)] p-6 shadow-xl">
                  <div className="flex items-center justify-between border-b border-[var(--color-border-subtle)] pb-4">
                    <Dialog.Title className="text-[17px] font-bold text-[var(--color-text-strong)]">
                      {t("calendar.actions.edit")} {editing?.categoryName || editing?.type}
                    </Dialog.Title>
                    <button
                      type="button"
                      onClick={closeEdit}
                      className="inline-flex h-8 w-8 items-center justify-center rounded-[10px] text-[var(--color-text-muted)] hover:bg-[var(--color-surface-muted)]"
                    >
                      <X className="h-4 w-4" />
                    </button>
                  </div>

                  <form onSubmit={saveEdit} className="mt-4 space-y-4">
                    <div>
                      <label className="block text-[12px] font-semibold text-[var(--color-text-muted)]">
                        {t("transactions.amount")}
                      </label>
                      <input
                        type="number"
                        step="any"
                        value={editAmount}
                        onChange={(e) => setEditAmount(e.target.value)}
                        className="mt-1 w-full rounded-[10px] border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-3 py-2 text-[14px] text-[var(--color-text-strong)] outline-none transition focus:border-[var(--color-primary-400)] focus:ring-4 focus:ring-[var(--focus-ring)]"
                      />
                    </div>

                    <div>
                      <label className="block text-[12px] font-semibold text-[var(--color-text-muted)]">
                        {t("transactions.date")}
                      </label>
                      <input
                        type="date"
                        value={editDate}
                        onChange={(e) => setEditDate(e.target.value)}
                        className="mt-1 w-full rounded-[10px] border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-3 py-2 text-[14px] text-[var(--color-text-strong)] outline-none transition focus:border-[var(--color-primary-400)] focus:ring-4 focus:ring-[var(--focus-ring)]"
                      />
                    </div>

                    <div>
                      <label className="block text-[12px] font-semibold text-[var(--color-text-muted)]">
                        {t("transactions.note")}
                      </label>
                      <input
                        type="text"
                        value={editNote}
                        onChange={(e) => setEditNote(e.target.value)}
                        className="mt-1 w-full rounded-[10px] border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-3 py-2 text-[14px] text-[var(--color-text-strong)] outline-none transition focus:border-[var(--color-primary-400)] focus:ring-4 focus:ring-[var(--focus-ring)]"
                      />
                    </div>

                    <div className="flex items-center justify-end gap-2 pt-2">
                      <Button type="button" variant="secondary" onClick={closeEdit}>
                        {t("common.cancel")}
                      </Button>
                      <Button type="submit">{t("common.save")}</Button>
                    </div>
                  </form>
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
                <Dialog.Panel className="w-full max-w-sm overflow-hidden rounded-[24px] border border-[var(--color-border-default)] bg-[var(--color-surface-default)] p-6 shadow-xl">
                  <Dialog.Title className="text-[17px] font-bold text-[var(--color-text-strong)]">
                    {t("calendar.actions.delete")}
                  </Dialog.Title>
                  <p className="mt-2 text-[14px] text-[var(--color-text-muted)]">
                    {t("transactions.deleteConfirm")}
                  </p>
                  <div className="mt-6 flex items-center justify-end gap-2">
                    <Button type="button" variant="secondary" onClick={() => setPendingDeleteTxn(null)}>
                      {t("common.cancel")}
                    </Button>
                    <Button type="button" variant="danger" onClick={confirmDeleteTxn}>
                      {t("calendar.actions.delete")}
                    </Button>
                  </div>
                </Dialog.Panel>
              </Transition.Child>
            </div>
          </div>
        </Dialog>
      </Transition>
    </ProtectedShell>
  );
}
