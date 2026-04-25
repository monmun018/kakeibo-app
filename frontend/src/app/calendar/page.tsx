"use client";

import { Dialog, Popover, Transition } from "@headlessui/react";
import { Fragment, FormEvent, useCallback, useEffect, useMemo, useState } from "react";
import { ArrowLeftRight, ChevronDown, ChevronLeft, ChevronRight, Plus, Trash2 } from "lucide-react";
import { Button } from "../../components/button";
import { ProtectedShell } from "../../components/protected-shell";
import {
  TransactionFormFields,
  TransactionFormModel,
} from "../../components/transaction-form-fields";
import { navigationState } from "../../lib/navigation-state";
import { useI18n } from "../../components/i18n-provider";
import { useNotification } from "../../components/notification-provider";
import { formatNumberAmount } from "../../lib/money-format";
import { getTransactionTypeIcon } from "../../lib/transaction-type-icon";

type Account = { id: string; name: string; currency: string };
type Category = { id: string; name: string; type: "income" | "expense"; icon?: string; color?: string };
type ApiListResponse<T> = { items?: T[] };
type ApiError = { error?: { code?: string; message?: string }; code?: string; message?: string };
type ViewMode = "month" | "week" | "day";
type TypeFilter = "" | "income" | "expense" | "transfer";

type CalendarDayAggregate = {
  date: string;
  incomeTotal: number;
  expenseTotal: number;
  net: number;
  transferCount: number;
  transactionCount: number;
};

type CalendarMonthResponse = {
  month: string;
  days: CalendarDayAggregate[];
};

type CalendarDayItem = {
  id: string;
  type: "income" | "expense" | "transfer";
  accountId: string;
  accountName: string;
  toAccountId?: string;
  toAccountName?: string;
  categoryId?: string;
  categoryName?: string;
  amount: number;
  currency: string;
  txnDate: string;
  note?: string;
  postingStatus?: string;
};

type CalendarDayResponse = {
  date: string;
  incomeTotal: number;
  expenseTotal: number;
  net: number;
  transferCount: number;
  items: CalendarDayItem[];
};

const API_BASE_URL = (process.env.NEXT_PUBLIC_API_BASE_URL ?? "/api").trim().replace(/\/+$/, "");
const STATE_PATH = "/calendar";
const HINT_KEY = "calendar:hint:dblclick";

function extractErrorMessage(payload: unknown): string {
  if (!payload) return "Request failed. The server did not return a response.";
  if (typeof payload === "string") return payload;
  if (typeof payload === "object") {
    const err = payload as ApiError;
    if (err.error) return [err.error.code, err.error.message].filter(Boolean).join(" — ") || "Request failed.";
    return [err.code, err.message].filter(Boolean).join(" — ") || "Request failed.";
  }
  return "Request failed.";
}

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
  return {
    incomeTotal,
    expenseTotal,
    transferCount,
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

function MonthYearPickerPanel({
  currentMonth,
  monthShortNames,
  onPick,
  locale,
}: MonthYearPickerPanelProps) {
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

export default function CalendarPage() {
  const { t, lang } = useI18n();
  const notification = useNotification();
  const token = useMemo(() => (typeof window !== "undefined" ? localStorage.getItem("accessToken") || "" : ""), []);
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

  const request = useCallback(
    async <T,>(path: string, options?: RequestInit): Promise<T> => {
      const headers = new Headers(options?.headers || {});
      if (token) headers.set("Authorization", `Bearer ${token}`);
      if (!(options?.body instanceof FormData) && !headers.has("Content-Type")) headers.set("Content-Type", "application/json");
      const res = await fetch(`${API_BASE_URL}${path}`, { ...options, headers });
      const text = await res.text();
      let payload: unknown = null;
      try {
        payload = text ? JSON.parse(text) : null;
      } catch {
        payload = text;
      }
      if (!res.ok) throw new Error(extractErrorMessage(payload));
      return payload as T;
    },
    [token],
  );

  const loadRefs = useCallback(async () => {
    try {
      const [acctRes, catRes] = await Promise.all([
        request<ApiListResponse<Account> | Account[]>("/accounts"),
        request<ApiListResponse<Category> | Category[]>("/categories"),
      ]);
      setAccounts(Array.isArray(acctRes) ? acctRes : acctRes.items || []);
      const catItems = (Array.isArray(catRes) ? catRes : catRes.items || []) as Category[];
      setCategories(catItems);
    } catch (err: any) {
      setError(err?.message || t("calendar.errors.loadRefs"));
    }
  }, [request, t]);

  const loadMonthForDate = useCallback(async (monthDate: Date) => {
    setMonthLoading(true);
    setError(null);
    try {
      const params = new URLSearchParams({ month: toMonthKey(monthDate) });
      if (accountId) params.set("accountId", accountId);
      if (type) params.set("type", type);
      if (categoryId) params.set("categoryId", categoryId);
      const data = await request<CalendarMonthResponse>(`/reports/calendar-month?${params.toString()}`);
      const mapped = Object.fromEntries(data.days.map((day) => [day.date, day]));
      setMonthData(mapped);
    } catch (err: any) {
      setError(err?.message || t("calendar.errors.loadMonth"));
    } finally {
      setMonthLoading(false);
    }
  }, [accountId, categoryId, request, t, type]);

  const loadMonth = useCallback(async () => loadMonthForDate(currentMonth), [currentMonth, loadMonthForDate]);

  const loadDayForDate = useCallback(async (dateKey: string) => {
    setDayLoading(true);
    setError(null);
    try {
      const params = new URLSearchParams({ date: dateKey });
      if (accountId) params.set("accountId", accountId);
      if (type) params.set("type", type);
      if (categoryId) params.set("categoryId", categoryId);
      const data = await request<CalendarDayResponse>(`/reports/calendar-day?${params.toString()}`);
      setDayData({
        ...data,
        items: data.items.map((item) => ({
          ...item,
          toAccountId: item.toAccountId,
        })),
      });
    } catch (err: any) {
      setError(err?.message || t("calendar.errors.loadDay"));
    } finally {
      setDayLoading(false);
    }
  }, [accountId, categoryId, request, t, type]);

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
    if (saved?.viewMode) setViewMode(saved.viewMode);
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

  const dismissHint = () => {
    setShowHint(false);
    if (typeof window !== "undefined") localStorage.setItem(HINT_KEY, "1");
  };

  useEffect(() => {
    const onKeyDown = (event: KeyboardEvent) => {
      if (showCreateDialog || Boolean(editing) || Boolean(pendingDeleteTxn)) return;
      const target = event.target as HTMLElement | null;
      if (target && (target.tagName === "INPUT" || target.tagName === "TEXTAREA" || target.tagName === "SELECT")) return;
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
  const selectedDayAggregate = monthData[selectedDate];
  const weekdayLabels = useMemo(() => weekdayNames(locale), [locale]);
  const monthShortNames = useMemo(
    () =>
      Array.from({ length: 12 }).map((_, idx) =>
        new Date(2024, idx, 1).toLocaleDateString(locale, { month: "short" }),
      ),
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

  const categoryOptions = useMemo(() => {
    if (!type || type === "transfer") return categories;
    return categories.filter((category) => category.type === type);
  }, [categories, type]);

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
      if (createForm.type === "transfer" && !createForm.toAccountId) throw new Error(t("transactions.errors.toAccountRequired"));
      if (createForm.type !== "transfer" && !createForm.categoryId) throw new Error(t("transactions.errors.categoryRequired"));
      if (!Number.isFinite(amount) || amount <= 0) throw new Error(t("transactions.errors.amountInvalid"));

      if (createForm.type === "transfer") {
        await request("/transactions", {
          method: "POST",
          body: JSON.stringify({
            commandKey: generateCommandKey("transfer"),
            type: "transfer",
            accountId: createForm.accountId,
            toAccountId: createForm.toAccountId,
            amount,
            txnDate: createForm.txnDate || null,
            note: createForm.note || null,
          }),
        });
      } else {
        await request("/transactions", {
          method: "POST",
          body: JSON.stringify({
            commandKey: generateCommandKey("record"),
            type: createForm.type,
            accountId: createForm.accountId,
            categoryId: createForm.categoryId || null,
            amount,
            currency,
            txnDate: createForm.txnDate || null,
            note: createForm.note || null,
          }),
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
      setError(err?.message || t("transactions.errors.saveFailed"));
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
        throw new Error("Transfer entry cannot be edited from calendar detail. Move it directly on calendar or recreate it.");
      }
      const amount = Number(editAmount || 0);
      if (!Number.isFinite(amount) || amount <= 0) throw new Error(t("calendar.errors.amountInvalid"));
      const account = accounts.find((item) => item.id === editing.accountId);
      if (!account) throw new Error(t("transactions.errors.accountCurrencyMissing"));
      await request(`/transactions/${editing.id}`, {
        method: "PATCH",
        body: JSON.stringify({
          commandKey: generateCommandKey("update"),
          type: editing.type,
          accountId: editing.accountId,
          categoryId: editing.categoryId || null,
          currency: account.currency,
          amount,
          txnDate: editDate,
          note: editNote || null,
        }),
      });
      closeEdit();
      await Promise.all([loadDay(), loadMonth()]);
      notification.success(t("calendar.status.updated"));
    } catch (err: any) {
      setError(err?.message || t("calendar.errors.update"));
    }
  };

  const confirmDeleteTxn = async () => {
    const deletingTxn = pendingDeleteTxn;
    if (!deletingTxn) return;
    setPendingDeleteTxn(null);
    setError(null);
    try {
      await request(`/transactions/${deletingTxn.id}/delete`, {
        method: "POST",
        body: JSON.stringify({
          commandKey: generateCommandKey("delete"),
        }),
      });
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
      setError(err?.message || t("calendar.errors.delete"));
    }
  };

  const moveTxnDate = async (txnId: string, toDate: string) => {
    setError(null);
    try {
      const sourceItem = dayData?.items.find((item) => item.id === txnId);
      if (!sourceItem) throw new Error("Transaction not found in current day snapshot");
      await request(`/transactions/${txnId}`, {
        method: "PATCH",
        body: JSON.stringify({
          commandKey: generateCommandKey("update"),
          accountId: sourceItem.accountId,
          toAccountId: sourceItem.type === "transfer" ? sourceItem.toAccountId || null : null,
          categoryId: sourceItem.categoryId || null,
          type: sourceItem.type,
          currency: sourceItem.currency,
          amount: Math.abs(sourceItem.amount),
          txnDate: toDate,
          note: sourceItem.note || null,
        }),
      });
      notification.success(`${t("calendar.status.movedTo")} ${toDate}.`);
      await Promise.all([loadDay(), loadMonth()]);
      return true;
    } catch (err: any) {
      setError(err?.message || t("calendar.errors.move"));
      return false;
    }
  };

  const renderDayDetail = () => {
    const items = dayData?.items || [];
    const income = dayData?.incomeTotal ?? selectedDayAggregate?.incomeTotal ?? 0;
    const expense = dayData?.expenseTotal ?? selectedDayAggregate?.expenseTotal ?? 0;
    const transferCount = dayData?.transferCount ?? selectedDayAggregate?.transferCount ?? 0;
    const net = dayData?.net ?? selectedDayAggregate?.net ?? 0;
    const hasSummary = income > 0 || expense > 0 || transferCount > 0;

    return (
      <aside className="overflow-hidden rounded-[18px] border border-[var(--color-border-subtle)] bg-[var(--color-surface-default)] shadow-[var(--shadow-soft)]">
        <header className="flex flex-wrap items-center justify-between gap-x-8 gap-y-2 border-b border-[var(--color-border-subtle)] px-4 py-3 md:px-6">
          <div className="flex items-baseline gap-3">
            <h3 className="text-[15px] font-extrabold tracking-[var(--tracking-medium)] text-[var(--color-text-strong)]">
              {selectedDateObj.toLocaleDateString(locale, {
                weekday: "long",
                day: "numeric",
                month: "short",
              })}
            </h3>
            <span className="text-[13px] font-medium text-[var(--color-text-muted)]">
              {items.length} {t("calendar.labels.txns")}
            </span>
          </div>
          {hasSummary ? (
            <div className="flex flex-wrap items-center gap-3 text-[13px] font-bold">
              {income > 0 ? (
                <span className="text-[var(--color-success-600)]">+{formatAmount(income)}</span>
              ) : null}
              {expense > 0 ? (
                <span className="text-[var(--color-error-700)]">-{formatAmount(expense)}</span>
              ) : null}
              {transferCount > 0 ? (
                <span className="inline-flex items-center gap-1 text-[var(--color-info-700)]">
                  <ArrowLeftRight className="h-3.5 w-3.5" strokeWidth={2.25} />
                  {transferCount}
                </span>
              ) : null}
              {income > 0 || expense > 0 ? (
                <span className="text-[var(--color-text-muted)]">
                  · {t("calendar.labels.net")}{" "}
                  <span
                    className={
                      net >= 0 ? "text-[var(--color-success-600)]" : "text-[var(--color-error-700)]"
                    }
                  >
                    {net >= 0 ? "+" : "-"}
                    {formatAmount(Math.abs(net))}
                  </span>
                </span>
              ) : null}
            </div>
          ) : null}
        </header>

        {dayLoading ? (
          <p className="body-md px-4 py-8 text-center text-[var(--color-text-muted)]">
            {t("calendar.loading.day")}
          </p>
        ) : items.length === 0 ? (
          <div className="flex flex-col items-center justify-center gap-2 px-4 py-10 text-center md:px-6">
            <p className="text-[14px] font-semibold text-[var(--color-text-strong)]">
              {t("calendar.labels.noTransactions")}
            </p>
            <p className="text-[13px] text-[var(--color-text-muted)]">
              {t("calendar.hint.doubleClick")}
            </p>
          </div>
        ) : (
          <div>
            {items.map((item) => {
              const iconTone =
                item.type === "income"
                  ? "bg-[var(--color-success-50)] text-[var(--color-success-700)]"
                  : item.type === "transfer"
                    ? "bg-[var(--color-info-50)] text-[var(--color-info-700)]"
                    : "bg-[var(--color-error-50)] text-[var(--color-error-700)]";
              const amountClass =
                item.type === "income"
                  ? "text-[var(--color-success-600)]"
                  : item.type === "transfer"
                    ? "text-[var(--color-info-700)]"
                    : "text-[var(--color-error-700)]";
              const amountPrefix =
                item.type === "income" ? "+" : item.type === "transfer" ? "" : "-";
              const TypeIcon = getTransactionTypeIcon(item.type);
              const title =
                item.type === "transfer"
                  ? item.toAccountName
                    ? `${item.accountName} → ${item.toAccountName}`
                    : t("calendar.type.transfer")
                  : item.categoryName || t("calendar.labels.uncategorized");
              const subtitle =
                item.type === "transfer"
                  ? `${t("calendar.type.transfer")}${item.note ? ` · ${item.note}` : ""}`
                  : `${item.accountName}${item.note ? ` · ${item.note}` : ""}`;
              return (
                <div
                  key={item.id}
                  draggable
                  onDragStart={(event) => {
                    event.dataTransfer.setData(
                      "application/kakeibo-txn",
                      JSON.stringify({ id: item.id, fromDate: item.txnDate }),
                    );
                    event.dataTransfer.effectAllowed = "move";
                  }}
                  title={t("calendar.actions.dragToAnotherDay")}
                  className="grid grid-cols-[auto,1fr,auto,auto] items-center gap-4 border-b border-[var(--color-border-subtle)] px-4 py-3 transition last:border-b-0 hover:bg-[var(--color-surface-muted)] md:px-6"
                >
                  <button
                    type="button"
                    onClick={() => openEdit(item)}
                    className={`inline-flex h-12 w-12 items-center justify-center rounded-[14px] ${iconTone}`}
                    aria-label={title}
                  >
                    <TypeIcon className="h-5 w-5" strokeWidth={2.25} />
                  </button>

                  <button
                    type="button"
                    onClick={() => openEdit(item)}
                    className="min-w-0 text-left"
                  >
                    <p className="truncate text-[15px] font-bold tracking-[var(--tracking-medium)] text-[var(--color-text-strong)]">
                      {title}
                    </p>
                    <p className="mt-1 truncate text-[13px] text-[var(--color-text-muted)]">
                      {subtitle}
                    </p>
                  </button>

                  <button
                    type="button"
                    onClick={() => openEdit(item)}
                    className="text-right"
                  >
                    <p
                      className={`text-[15px] font-extrabold tracking-[var(--tracking-medium)] ${amountClass}`}
                    >
                      {amountPrefix}
                      {formatAmount(Math.abs(item.amount))}
                    </p>
                    <p className="mt-1 text-[12px] text-[var(--color-text-muted)]">
                      {item.currency}
                    </p>
                  </button>

                  <button
                    type="button"
                    onClick={() => setPendingDeleteTxn(item)}
                    className="inline-flex h-9 w-9 items-center justify-center rounded-[10px] text-[var(--color-text-muted)] transition hover:bg-[var(--color-surface-muted)] hover:text-[var(--color-error-700)]"
                    aria-label={t("calendar.actions.delete")}
                  >
                    <Trash2 className="h-4 w-4" />
                  </button>
                </div>
              );
            })}
          </div>
        )}

        <div className="border-t border-[var(--color-border-subtle)] px-4 py-3 md:px-6">
          <Button
            type="button"
            variant="secondary"
            size="sm"
            fullWidth
            onClick={() => addWithDate(selectedDate)}
          >
            <Plus className="mr-1 h-4 w-4" />
            {t("calendar.actions.add")}
          </Button>
        </div>
      </aside>
    );
  };

  return (
    <ProtectedShell title={t("calendar.title")} hideContentHeader>
      <div className="mx-auto w-full max-w-6xl rounded-[18px] border border-[var(--color-border-subtle)] bg-[var(--color-surface-default)] shadow-[var(--shadow-soft)]">
        <div className="border-b border-[var(--color-border-subtle)] px-4 py-4 md:px-6">
          <div className="flex flex-col gap-3 md:flex-row md:items-center md:justify-between">
            <div className="flex items-center gap-2">
              <button
                type="button"
                aria-label={t("calendar.actions.prev")}
                onClick={() => setCurrentMonth((prev) => new Date(prev.getFullYear(), prev.getMonth() - 1, 1))}
                className="inline-flex h-10 w-10 items-center justify-center rounded-[12px] border border-[var(--color-border-default)] bg-white text-[var(--color-text-base)] transition hover:border-[var(--color-border-strong)] hover:bg-[var(--color-surface-muted)]"
              >
                <ChevronLeft className="h-4 w-4" />
              </button>
              <Popover className="relative">
                {({ open, close }) => (
                  <>
                    <Popover.Button
                      aria-label={monthLabel}
                      className="inline-flex h-10 min-w-[160px] items-center justify-center gap-1.5 rounded-[12px] px-3 text-[18px] font-extrabold tracking-[var(--tracking-medium)] text-[var(--color-text-strong)] transition hover:bg-[var(--color-surface-muted)] focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[var(--color-primary-400)] md:text-[20px]"
                    >
                      {monthLabel}
                      <ChevronDown
                        className={`h-4 w-4 text-[var(--color-text-muted)] transition-transform ${open ? "rotate-180" : ""}`}
                      />
                    </Popover.Button>
                    <Transition
                      as={Fragment}
                      enter="transition ease-out duration-150"
                      enterFrom="opacity-0 translate-y-1"
                      enterTo="opacity-100 translate-y-0"
                      leave="transition ease-in duration-100"
                      leaveFrom="opacity-100 translate-y-0"
                      leaveTo="opacity-0 translate-y-1"
                    >
                      <Popover.Panel className="absolute left-1/2 top-full z-50 mt-2 w-[296px] -translate-x-1/2 overflow-hidden rounded-[16px] border border-[var(--color-border-subtle)] bg-[var(--color-surface-default)] shadow-[var(--shadow-raised)]">
                        <MonthYearPickerPanel
                          currentMonth={currentMonth}
                          monthShortNames={monthShortNames}
                          onPick={(year, month) => {
                            setCurrentMonth(new Date(year, month, 1));
                            close();
                          }}
                          locale={locale}
                        />
                      </Popover.Panel>
                    </Transition>
                  </>
                )}
              </Popover>
              <button
                type="button"
                aria-label={t("calendar.actions.next")}
                onClick={() => setCurrentMonth((prev) => new Date(prev.getFullYear(), prev.getMonth() + 1, 1))}
                className="inline-flex h-10 w-10 items-center justify-center rounded-[12px] border border-[var(--color-border-default)] bg-white text-[var(--color-text-base)] transition hover:border-[var(--color-border-strong)] hover:bg-[var(--color-surface-muted)]"
              >
                <ChevronRight className="h-4 w-4" />
              </button>
              <button
                type="button"
                onClick={() => {
                  const now = new Date();
                  setCurrentMonth(monthStart(now));
                  setSelectedDate(toDateKey(now));
                }}
                className="ml-1 inline-flex h-10 items-center rounded-[12px] border border-[var(--color-border-default)] bg-white px-3.5 text-[13px] font-semibold text-[var(--color-text-base)] transition hover:border-[var(--color-border-strong)] hover:bg-[var(--color-surface-muted)]"
              >
                {t("calendar.actions.today")}
              </button>
            </div>
            <div className="flex items-center gap-2 self-start md:self-auto">
              <div className="inline-flex rounded-[12px] border border-[var(--color-border-default)] bg-white p-1">
                {(["month", "week", "day"] as ViewMode[]).map((mode) => (
                  <button
                    key={mode}
                    type="button"
                    onClick={() => setViewMode(mode)}
                    className={`rounded-[10px] px-3 py-1.5 text-[13px] font-semibold transition ${
                      viewMode === mode
                        ? "bg-[var(--color-primary-50)] text-[var(--color-primary-900)]"
                        : "text-[var(--color-text-muted)] hover:bg-[var(--color-surface-muted)]"
                    }`}
                  >
                    {t(`calendar.view.${mode}`)}
                  </button>
                ))}
              </div>
              <button
                type="button"
                onClick={() => addWithDate(selectedDate)}
                className="inline-flex h-10 items-center gap-2 rounded-[12px] bg-[linear-gradient(135deg,var(--color-primary-800)_0%,var(--color-primary-500)_100%)] px-4 text-[14px] font-semibold text-white shadow-[var(--shadow-button-primary)] transition hover:brightness-[0.98]"
              >
                <Plus className="h-4 w-4" />
                {t("calendar.actions.add")}
              </button>
            </div>
          </div>

          <div className="mt-3 flex flex-wrap items-center gap-2">
            {[
              { value: "", label: t("calendar.filters.allTypes") },
              { value: "expense", label: t("calendar.type.expense") },
              { value: "income", label: t("calendar.type.income") },
              { value: "transfer", label: t("calendar.type.transfer") },
            ].map((item) => {
              const active = type === item.value;
              return (
                <button
                  key={item.label}
                  type="button"
                  onClick={() => setType(item.value as TypeFilter)}
                  className={`inline-flex items-center rounded-full border px-3.5 py-1.5 text-[13px] font-semibold transition ${
                    active
                      ? "border-[var(--color-primary-300)] bg-[var(--color-primary-50)] text-[var(--color-primary-900)]"
                      : "border-[var(--color-border-default)] bg-white text-[var(--color-text-base)] hover:border-[var(--color-border-strong)] hover:bg-[var(--color-surface-muted)]"
                  }`}
                >
                  {item.label}
                </button>
              );
            })}
            <select
              value={accountId}
              onChange={(e) => setAccountId(e.target.value)}
              className="h-9 rounded-[12px] border border-[var(--color-border-default)] bg-white px-3 text-[13px] font-medium text-[var(--color-text-base)] transition hover:border-[var(--color-border-strong)] focus:border-[var(--color-primary-400)] focus:outline-none"
            >
              <option value="">{t("calendar.filters.allAccounts")}</option>
              {accounts.map((account) => (
                <option key={account.id} value={account.id}>
                  {account.name}
                </option>
              ))}
            </select>
            <select
              value={categoryId}
              onChange={(e) => setCategoryId(e.target.value)}
              className="h-9 rounded-[12px] border border-[var(--color-border-default)] bg-white px-3 text-[13px] font-medium text-[var(--color-text-base)] transition hover:border-[var(--color-border-strong)] focus:border-[var(--color-primary-400)] focus:outline-none"
            >
              <option value="">{t("calendar.filters.allCategories")}</option>
              {categoryOptions.map((category) => (
                <option key={category.id} value={category.id}>
                  {category.name}
                </option>
              ))}
            </select>
            {(accountId || type || categoryId) ? (
              <button
                type="button"
                onClick={clearFilters}
                className="text-[12px] font-semibold text-[var(--color-text-muted)] transition hover:text-[var(--color-text-base)]"
              >
                {t("calendar.filters.clear")}
              </button>
            ) : null}
          </div>
        </div>

        <div className="flex flex-wrap items-center gap-x-8 gap-y-2 px-4 py-4 md:px-6">
          <span className="text-[13px] font-medium text-[var(--color-text-muted)]">
            {monthTotals.count} {t("calendar.labels.txns")}
          </span>
          {monthTotals.income > 0 ? (
            <span className="text-[14px] font-bold text-[var(--color-success-600)]">
              +{formatAmount(monthTotals.income)}
            </span>
          ) : null}
          {monthTotals.expense > 0 ? (
            <span className="text-[14px] font-bold text-[var(--color-error-700)]">
              -{formatAmount(monthTotals.expense)}
            </span>
          ) : null}
        </div>
      </div>

      {showHint ? (
        <div className="mx-auto mt-4 w-full max-w-6xl rounded-[16px] border border-[var(--color-info-200)] bg-[var(--color-info-50)] px-4 py-3 text-[var(--color-info-800)]">
          <div className="flex items-center justify-between gap-3">
            <p className="body-md">{t("calendar.hint.doubleClick")}</p>
            <button
              type="button"
              onClick={dismissHint}
              className="label-sm underline underline-offset-2"
            >
              {t("calendar.actions.dismiss")}
            </button>
          </div>
        </div>
      ) : null}

      {error ? (
        <div className="mx-auto mt-4 w-full max-w-6xl rounded-[16px] border border-[var(--color-error-200)] bg-[var(--color-error-50)] px-4 py-3 text-[var(--color-error-800)]">
          <p className="body-md">{error}</p>
        </div>
      ) : null}

      <div className="mx-auto mt-4 w-full max-w-6xl space-y-4">

        {viewMode === "month" && (
          <div className="grid gap-4 xl:grid-cols-[minmax(0,1fr)_360px]">
            <div className="overflow-hidden rounded-[18px] border border-[var(--color-border-subtle)] bg-[var(--color-surface-default)] shadow-[var(--shadow-soft)]">
              <div className="grid grid-cols-7 border-b border-[var(--color-border-subtle)] bg-[var(--color-surface-muted)]">
                {weekdayLabels.map((name) => (
                  <p key={name} className="px-3 py-2 text-[11px] font-semibold uppercase tracking-[0.08em] text-[var(--color-text-muted)]">
                    {name}
                  </p>
                ))}
              </div>
              <div className="grid grid-cols-7">
                {gridDates.map((date) => {
                  const key = toDateKey(date);
                  const isCurrentMonth = date.getMonth() === currentMonth.getMonth();
                  const isToday = key === todayKey();
                  const isSelected = key === selectedDate;
                  const aggregate = monthData[key];
                  const hasActivity = Boolean(aggregate && aggregate.transactionCount > 0);
                  return (
                    <div
                      key={key}
                      role="button"
                      tabIndex={0}
                      onClick={() => setSelectedDate(key)}
                      onDoubleClick={() => addWithDate(key)}
                      onKeyDown={(event) => {
                        if (event.key === "Enter" || event.key === " ") {
                          event.preventDefault();
                          setSelectedDate(key);
                        }
                      }}
                      onDragOver={(event) => {
                        event.preventDefault();
                        setDragOverDate(key);
                      }}
                      onDragLeave={() => setDragOverDate((prev) => (prev === key ? null : prev))}
                      onDrop={async (event) => {
                        event.preventDefault();
                        setDragOverDate(null);
                        const raw = event.dataTransfer.getData("application/kakeibo-txn");
                        if (!raw) return;
                        try {
                          const data = JSON.parse(raw) as { id: string; fromDate: string };
                          if (!data.id || !data.fromDate || data.fromDate === key) return;
                          await moveTxnDate(data.id, key);
                        } catch {
                          // ignore invalid drag payload
                        }
                      }}
                      className={`group relative min-h-[108px] border-b border-r border-[var(--color-border-subtle)] px-2 py-2 text-left transition ${
                        isSelected
                          ? "bg-[var(--color-primary-50)] ring-1 ring-inset ring-[var(--color-primary-200)]"
                          : "hover:bg-[var(--color-surface-muted)]"
                      } ${dragOverDate === key ? "ring-2 ring-[var(--color-primary-300)] ring-inset" : ""} ${
                        isCurrentMonth ? "" : "opacity-40"
                      }`}
                    >
                      <div className="flex items-start justify-between">
                        <span
                          className={`inline-flex h-7 min-w-7 items-center justify-center rounded-full px-1.5 text-[13px] font-bold tracking-[var(--tracking-medium)] ${
                            isToday
                              ? "bg-[linear-gradient(135deg,var(--color-primary-800)_0%,var(--color-primary-500)_100%)] text-white shadow-[var(--shadow-button-primary)]"
                              : "text-[var(--color-text-strong)]"
                          }`}
                        >
                          {date.getDate()}
                        </span>
                        <button
                          type="button"
                          aria-label={t("calendar.actions.add")}
                          onClick={(event) => {
                            event.stopPropagation();
                            addWithDate(key);
                          }}
                          className="inline-flex h-6 w-6 items-center justify-center rounded-full border border-[var(--color-border-default)] bg-white text-[var(--color-text-muted)] opacity-0 shadow-sm transition hover:border-[var(--color-primary-300)] hover:text-[var(--color-primary-700)] group-hover:opacity-100"
                        >
                          <Plus className="h-3 w-3" />
                        </button>
                      </div>
                      {hasActivity ? (
                        <div className="mt-2 space-y-0.5">
                          {aggregate!.incomeTotal > 0 ? (
                            <p className="text-[12px] font-bold text-[var(--color-success-600)]">
                              +{formatAmount(aggregate!.incomeTotal)}
                            </p>
                          ) : null}
                          {aggregate!.expenseTotal > 0 ? (
                            <p className="text-[12px] font-bold text-[var(--color-error-700)]">
                              -{formatAmount(aggregate!.expenseTotal)}
                            </p>
                          ) : null}
                          <p className="text-[11px] font-medium text-[var(--color-text-muted)]">
                            {aggregate!.transactionCount} {t("calendar.labels.txns")}
                          </p>
                        </div>
                      ) : null}
                    </div>
                  );
                })}
              </div>
            </div>
            {renderDayDetail()}
          </div>
        )}

        {viewMode === "week" && (
          <div className="space-y-4">
            <div className="grid gap-2 md:grid-cols-7">
              {weekDates.map((date) => {
                const key = toDateKey(date);
                const aggregate = monthData[key];
                const selected = key === selectedDate;
                const isToday = key === todayKey();
                return (
                  <button
                    key={key}
                    type="button"
                    onClick={() => setSelectedDate(key)}
                    className={`rounded-[14px] border px-3 py-3 text-left transition ${
                      selected
                        ? "border-[var(--color-primary-300)] bg-[var(--color-primary-50)] shadow-[var(--shadow-soft)]"
                        : "border-[var(--color-border-subtle)] bg-[var(--color-surface-default)] hover:border-[var(--color-border-strong)] hover:bg-[var(--color-surface-muted)]"
                    }`}
                  >
                    <p className="text-[11px] font-semibold uppercase tracking-[0.08em] text-[var(--color-text-muted)]">
                      {date.toLocaleDateString(locale, { weekday: "short" })}
                    </p>
                    <p
                      className={`mt-1 text-[20px] font-extrabold tracking-[var(--tracking-medium)] ${
                        isToday ? "text-[var(--color-primary-700)]" : "text-[var(--color-text-strong)]"
                      }`}
                    >
                      {date.getDate()}
                    </p>
                    {aggregate && aggregate.expenseTotal > 0 ? (
                      <p className="mt-2 text-[12px] font-bold text-[var(--color-error-700)]">
                        -{formatAmount(aggregate.expenseTotal)}
                      </p>
                    ) : null}
                    <p className="mt-0.5 text-[11px] font-medium text-[var(--color-text-muted)]">
                      {aggregate?.transactionCount ?? 0} {t("calendar.labels.txns")}
                    </p>
                  </button>
                );
              })}
            </div>
            {renderDayDetail()}
          </div>
        )}

        {viewMode === "day" && <div>{renderDayDetail()}</div>}

        {monthLoading ? (
          <p className="body-md text-[var(--color-text-muted)]">{t("calendar.loading.month")}</p>
        ) : null}
      </div>

      <Transition show={showCreateDialog} as={Fragment}>
        <Dialog onClose={closeCreateDialog} className="relative z-50">
          <Transition.Child
            as={Fragment}
            enter="transition-opacity ease-out duration-200"
            enterFrom="opacity-0"
            enterTo="opacity-100"
            leave="transition-opacity ease-in duration-150"
            leaveFrom="opacity-100"
            leaveTo="opacity-0"
          >
            <div
              className="fixed inset-0 bg-[color-mix(in_oklab,var(--color-neutral-900)_40%,transparent)]"
              aria-hidden="true"
            />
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
                <Dialog.Panel className="w-full max-w-3xl rounded-[18px] border border-[var(--color-border-subtle)] bg-[var(--color-surface-default)] p-6 shadow-xl">
                  <Dialog.Title className="text-[18px] font-extrabold tracking-[var(--tracking-medium)] text-[var(--color-text-strong)]">
                    {t("transactions.new")}
                  </Dialog.Title>
                  <Dialog.Description className="mt-1 text-[13px] text-[var(--color-text-muted)]">
                    {createForm.txnDate}
                  </Dialog.Description>

                  <form onSubmit={saveCreate} className="mt-4">
                    <TransactionFormFields
                      form={createForm}
                      setForm={setCreateForm}
                      accounts={accounts}
                      categories={categories}
                      className="grid gap-3 md:grid-cols-2"
                    />

                    <div className="mt-5 flex justify-end gap-2">
                      <Button
                        type="button"
                        variant="secondary"
                        size="md"
                        onClick={closeCreateDialog}
                        disabled={creating}
                      >
                        {t("common.cancel")}
                      </Button>
                      <Button
                        type="submit"
                        variant="primary"
                        size="md"
                        loading={creating}
                        loadingLabel={t("transactions.buttons.creating")}
                      >
                        {t("transactions.buttons.create")}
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
        <Dialog onClose={closeEdit} className="relative z-50">
          <Transition.Child
            as={Fragment}
            enter="transition-opacity ease-out duration-200"
            enterFrom="opacity-0"
            enterTo="opacity-100"
            leave="transition-opacity ease-in duration-150"
            leaveFrom="opacity-100"
            leaveTo="opacity-0"
          >
            <div
              className="fixed inset-0 bg-[color-mix(in_oklab,var(--color-neutral-900)_40%,transparent)]"
              aria-hidden="true"
            />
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
              <Dialog.Panel className="w-full max-w-md rounded-[18px] border border-[var(--color-border-subtle)] bg-[var(--color-surface-default)] p-6 shadow-xl">
                <Dialog.Title className="text-[18px] font-extrabold tracking-[var(--tracking-medium)] text-[var(--color-text-strong)]">
                  {t("calendar.edit.title")}
                </Dialog.Title>

                <form onSubmit={saveEdit} className="mt-4 space-y-3">
                  <label className="block">
                    <span className="text-[12px] font-semibold text-[var(--color-text-muted)]">
                      {t("calendar.edit.amount")}
                    </span>
                    <input
                      value={editAmount}
                      onChange={(e) => setEditAmount(e.target.value)}
                      inputMode="decimal"
                      className="mt-1 w-full rounded-[12px] border border-[var(--color-border-default)] bg-white px-3 py-2 text-[14px] text-[var(--color-text-strong)] outline-none transition focus:border-[var(--color-primary-400)] focus:ring-4 focus:ring-[var(--focus-ring)]"
                    />
                  </label>
                  <label className="block">
                    <span className="text-[12px] font-semibold text-[var(--color-text-muted)]">
                      {t("calendar.edit.date")}
                    </span>
                    <input
                      type="date"
                      value={editDate}
                      onChange={(e) => setEditDate(e.target.value)}
                      className="mt-1 w-full rounded-[12px] border border-[var(--color-border-default)] bg-white px-3 py-2 text-[14px] text-[var(--color-text-strong)] outline-none transition focus:border-[var(--color-primary-400)] focus:ring-4 focus:ring-[var(--focus-ring)]"
                    />
                  </label>
                  <label className="block">
                    <span className="text-[12px] font-semibold text-[var(--color-text-muted)]">
                      {t("calendar.edit.note")}
                    </span>
                    <textarea
                      value={editNote}
                      onChange={(e) => setEditNote(e.target.value)}
                      rows={3}
                      className="mt-1 w-full rounded-[12px] border border-[var(--color-border-default)] bg-white px-3 py-2 text-[14px] text-[var(--color-text-strong)] outline-none transition focus:border-[var(--color-primary-400)] focus:ring-4 focus:ring-[var(--focus-ring)]"
                    />
                  </label>
                  <div className="flex justify-end gap-2 pt-2">
                    <Button type="button" variant="secondary" size="md" onClick={closeEdit}>
                      {t("common.cancel")}
                    </Button>
                    <Button type="submit" variant="primary" size="md">
                      {t("common.save")}
                    </Button>
                  </div>
                </form>
              </Dialog.Panel>
            </Transition.Child>
          </div>
        </Dialog>
      </Transition>

      <Transition show={Boolean(pendingDeleteTxn)} as={Fragment}>
        <Dialog onClose={() => setPendingDeleteTxn(null)} className="relative z-50">
          <Transition.Child
            as={Fragment}
            enter="transition-opacity ease-out duration-200"
            enterFrom="opacity-0"
            enterTo="opacity-100"
            leave="transition-opacity ease-in duration-150"
            leaveFrom="opacity-100"
            leaveTo="opacity-0"
          >
            <div
              className="fixed inset-0 bg-[color-mix(in_oklab,var(--color-neutral-900)_40%,transparent)]"
              aria-hidden="true"
            />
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
              <Dialog.Panel className="w-full max-w-md rounded-[18px] border border-[var(--color-border-subtle)] bg-[var(--color-surface-default)] p-6 shadow-xl">
                <Dialog.Title className="text-[18px] font-extrabold tracking-[var(--tracking-medium)] text-[var(--color-text-strong)]">
                  {t("calendar.confirm.deleteTitle")}
                </Dialog.Title>
                <Dialog.Description className="mt-2 text-[14px] text-[var(--color-text-muted)]">
                  {t("calendar.confirm.delete")}
                </Dialog.Description>
                <div className="mt-5 flex justify-end gap-2">
                  <Button
                    type="button"
                    variant="secondary"
                    size="md"
                    onClick={() => setPendingDeleteTxn(null)}
                  >
                    {t("common.cancel")}
                  </Button>
                  <Button type="button" variant="danger" size="md" onClick={confirmDeleteTxn}>
                    {t("calendar.actions.delete")}
                  </Button>
                </div>
              </Dialog.Panel>
            </Transition.Child>
          </div>
        </Dialog>
      </Transition>
    </ProtectedShell>
  );
}
