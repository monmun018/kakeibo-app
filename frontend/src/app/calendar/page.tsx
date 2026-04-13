"use client";

import { FormEvent, useCallback, useEffect, useMemo, useState } from "react";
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
import { isUiDemoMode } from "../../lib/ui-demo-mode";
import { demoTransactions, formatVnd } from "../../lib/ui-demo-data";
import { Surface } from "../../components/ui/surface";
import { EmptyState } from "../../components/ui/empty-state";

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

export default function CalendarPage() {
  const { t, lang } = useI18n();
  const notification = useNotification();
  if (isUiDemoMode()) {
    const locale = lang === "ja" ? "ja-JP" : lang === "vi" ? "vi-VN" : "en-US";
    const [currentMonth, setCurrentMonth] = useState<Date>(() => new Date(new Date().getFullYear(), new Date().getMonth(), 1));
    const [selectedDate, setSelectedDate] = useState<string>(() => new Date().toISOString().slice(0, 10));
    const gridDates = useMemo(() => monthGrid(currentMonth), [currentMonth]);
    const monthLabel = currentMonth.toLocaleDateString(locale, { year: "numeric", month: "long" });
    const itemsForSelected = demoTransactions.filter((tx) => tx.dateKey === selectedDate);

    const summary = useMemo(() => {
      const income = itemsForSelected.filter((t) => t.type === "income").reduce((s, t) => s + t.amount, 0);
      const expense = itemsForSelected.filter((t) => t.type === "expense").reduce((s, t) => s + t.amount, 0);
      return { income, expense, net: income - expense };
    }, [itemsForSelected]);

    return (
      <ProtectedShell title={t("calendar.title")} description="Demo mode: calendar data is mocked." hideContentHeader={false}>
        <div className="grid gap-4 xl:grid-cols-[minmax(0,1fr)_340px]">
          <Surface padding="md" className="overflow-hidden">
            <div className="flex flex-wrap items-center gap-2">
              <Button type="button" variant="secondary" onClick={() => setCurrentMonth((prev) => new Date(prev.getFullYear(), prev.getMonth() - 1, 1))}>
                {t("calendar.actions.prev")}
              </Button>
              <Button type="button" variant="secondary" onClick={() => setCurrentMonth(new Date(new Date().getFullYear(), new Date().getMonth(), 1))}>
                {t("calendar.actions.today")}
              </Button>
              <Button type="button" variant="secondary" onClick={() => setCurrentMonth((prev) => new Date(prev.getFullYear(), prev.getMonth() + 1, 1))}>
                {t("calendar.actions.next")}
              </Button>
              <p className="ml-2 title-sm text-[var(--color-text-strong)]">{monthLabel}</p>
              <span className="ml-auto app-soft-chip">Demo</span>
            </div>

            <div className="mt-4 grid grid-cols-7 border-t border-[var(--color-border-subtle)]">
              {gridDates.map((date) => {
                const key = toDateKey(date);
                const isSelected = key === selectedDate;
                const count = demoTransactions.filter((tx) => tx.dateKey === key).length;
                return (
                  <button
                    key={key}
                    type="button"
                    onClick={() => setSelectedDate(key)}
                    className={`min-h-[92px] border-b border-r border-[var(--color-border-subtle)] px-2 py-2 text-left transition ${
                      isSelected ? "bg-[var(--brand-soft)]/40" : "hover:bg-[var(--color-bg-subtle)]/60"
                    }`}
                  >
                    <div className="flex items-start justify-between">
                      <span className="label-md text-[var(--color-text-base)]">{date.getDate()}</span>
                      {count > 0 ? <span className="label-sm rounded-full bg-white px-2 py-1 text-[var(--color-text-muted)]">{count}</span> : null}
                    </div>
                    {count > 0 ? (
                      <div className="mt-3">
                        <p className="body-sm text-[var(--color-text-muted)]">{count} {t("calendar.labels.txns")}</p>
                      </div>
                    ) : null}
                  </button>
                );
              })}
            </div>
          </Surface>

          <Surface padding="md">
            <p className="title-sm text-[var(--color-text-strong)]">{new Date(`${selectedDate}T00:00:00`).toLocaleDateString(locale)}</p>
            <div className="mt-3 grid grid-cols-2 gap-2 text-xs">
              <div className="rounded-lg bg-[var(--color-success-50)] px-3 py-2 text-[var(--color-success-900)]">
                <p>{t("calendar.labels.income")}</p>
                <p className="mt-1 text-base font-semibold">+{formatVnd(summary.income)}đ</p>
              </div>
              <div className="rounded-lg bg-[var(--color-error-50)] px-3 py-2 text-[var(--color-error-900)]">
                <p>{t("calendar.labels.expense")}</p>
                <p className="mt-1 text-base font-semibold">-{formatVnd(summary.expense)}đ</p>
              </div>
              <div className="rounded-lg bg-[var(--color-info-50)] px-3 py-2 text-[var(--color-info-900)]">
                <p>{t("calendar.labels.transfer")}</p>
                <p className="mt-1 text-base font-semibold">0</p>
              </div>
              <div className="rounded-lg bg-[var(--color-surface-muted)] px-3 py-2 text-[var(--color-text-base)]">
                <p>{t("calendar.labels.net")}</p>
                <p className="mt-1 text-base font-semibold">{formatVnd(summary.net)}đ</p>
              </div>
            </div>
            <div className="mt-4 space-y-2">
              {itemsForSelected.length === 0 ? (
                <EmptyState title={t("calendar.labels.noTransactions")} description="Pick a different day to see mocked items." />
              ) : (
                itemsForSelected.map((tx) => (
                  <div key={tx.id} className="rounded-[14px] border border-[var(--color-border-subtle)] bg-white px-4 py-3 shadow-[var(--shadow-soft)]">
                    <div className="flex items-center justify-between gap-3">
                      <p className="title-sm truncate text-[var(--color-text-strong)]">{tx.title}</p>
                      <p className="title-sm shrink-0 text-[var(--color-text-strong)]">{formatVnd(tx.amount)}đ</p>
                    </div>
                    <p className="body-sm mt-1 truncate text-[var(--color-text-muted)]">{tx.subtitle}</p>
                  </div>
                ))
              )}
            </div>
          </Surface>
        </div>
      </ProtectedShell>
    );
  }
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
  const [undoMove, setUndoMove] = useState<{ txnId: string; fromDate: string; toDate: string } | null>(null);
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
  const addLabel = `${t("calendar.actions.add")} (${selectedDateObj.toLocaleDateString(locale, { month: "short", day: "numeric" })})`;
  const gridDates = useMemo(() => monthGrid(currentMonth), [currentMonth]);
  const weekDates = useMemo(() => weekDays(selectedDate), [selectedDate]);
  const selectedDayAggregate = monthData[selectedDate];
  const weekdayLabels = useMemo(() => weekdayNames(locale), [locale]);
  const typeLabel = (value: TypeFilter | "income" | "expense" | "transfer") => {
    if (value === "income") return t("calendar.type.income");
    if (value === "expense") return t("calendar.type.expense");
    if (value === "transfer") return t("calendar.type.transfer");
    return t("calendar.filters.allTypes");
  };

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

  const moveTxnDate = async (txnId: string, toDate: string, fromDate: string, withUndo = true) => {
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
      if (withUndo) {
        setUndoMove({ txnId, fromDate, toDate });
        notification.info(`${t("calendar.status.movedTo")} ${toDate}.`);
      } else {
        setUndoMove(null);
      }
      await Promise.all([loadDay(), loadMonth()]);
      return true;
    } catch (err: any) {
      setError(err?.message || t("calendar.errors.move"));
      return false;
    }
  };

  const undoLastMove = async () => {
    if (!undoMove) return;
    const restoredTo = undoMove.fromDate;
    const movedBack = await moveTxnDate(undoMove.txnId, restoredTo, undoMove.toDate, false);
    if (movedBack) {
      notification.info(`${t("calendar.status.undo")} ${restoredTo}.`);
    }
  };

  return (
    <ProtectedShell
      title={t("calendar.title")}
    >
      <div className="space-y-4">
        {showHint && (
          <div className="rounded-[16px] border border-[var(--color-info-200)] bg-[var(--color-info-50)] px-4 py-3 text-sm text-[var(--color-info-800)]">
            <div className="flex items-center justify-between gap-3">
              <p>{t("calendar.hint.doubleClick")}</p>
              <button type="button" onClick={dismissHint} className="text-xs font-semibold underline underline-offset-2">
                {t("calendar.actions.dismiss")}
              </button>
            </div>
          </div>
        )}

        {error ? (
          <div className="rounded-[16px] border border-[var(--color-error-200)] bg-[var(--color-error-50)] px-4 py-3 text-sm text-[var(--color-error-800)]">
            {error}
          </div>
        ) : null}
        {undoMove && (
          <div className="rounded-[16px] border border-[var(--color-accent-200)] bg-[var(--color-accent-50)] px-4 py-3 text-sm text-[var(--color-accent-900)]">
            <div className="flex items-center justify-between gap-3">
              <p>
                {t("calendar.status.movedFromTo")} {undoMove.fromDate} → {undoMove.toDate}.
              </p>
              <button type="button" onClick={undoLastMove} className="text-xs font-semibold underline underline-offset-2">
                {t("calendar.actions.undo")}
              </button>
            </div>
          </div>
        )}

        <div className="rounded-xl border border-slate-200 bg-white p-4 shadow-sm">
          <div className="flex flex-wrap items-center gap-2">
            <Button
              type="button"
              variant="secondary"
              size="md"
              onClick={() => setCurrentMonth((prev) => new Date(prev.getFullYear(), prev.getMonth() - 1, 1))}
            >
              {t("calendar.actions.prev")}
            </Button>
            <Button
              type="button"
              variant="secondary"
              size="md"
              onClick={() => {
                const now = new Date();
                setCurrentMonth(monthStart(now));
                setSelectedDate(toDateKey(now));
              }}
            >
              {t("calendar.actions.today")}
            </Button>
            <Button
              type="button"
              variant="secondary"
              size="md"
              onClick={() => setCurrentMonth((prev) => new Date(prev.getFullYear(), prev.getMonth() + 1, 1))}
            >
              {t("calendar.actions.next")}
            </Button>
            <p className="ml-2 text-sm font-semibold text-slate-700">{monthLabel}</p>
            <div className="ml-auto inline-flex rounded-lg border border-slate-200 p-1 text-xs font-semibold">
              {(["month", "week", "day"] as ViewMode[]).map((mode) => (
                <button
                  key={mode}
                  type="button"
                  onClick={() => setViewMode(mode)}
                  className={`rounded-md px-3 py-1.5 capitalize transition-[background-color,transform,filter] duration-200 ease-out focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-blue-500 active:translate-y-px active:scale-[0.985] active:duration-100 ${viewMode === mode ? "bg-slate-900 text-white" : "text-slate-600 hover:bg-slate-100"}`}
                >
                  {t(`calendar.view.${mode}`)}
                </button>
              ))}
            </div>
            <Button type="button" variant="primary" size="md" onClick={() => addWithDate(selectedDate)}>
              {addLabel}
            </Button>
          </div>

          <div className="mt-3 grid gap-2 md:grid-cols-3">
            <select
              value={accountId}
              onChange={(e) => setAccountId(e.target.value)}
              className="rounded-lg border border-slate-200 px-3 py-2 text-sm text-slate-700 focus:border-blue-500 focus:outline-none"
            >
              <option value="">{t("calendar.filters.allAccounts")}</option>
              {accounts.map((account) => (
                <option key={account.id} value={account.id}>
                  {account.name}
                </option>
              ))}
            </select>
            <select
              value={type}
              onChange={(e) => setType(e.target.value as TypeFilter)}
              className="rounded-lg border border-slate-200 px-3 py-2 text-sm text-slate-700 focus:border-blue-500 focus:outline-none"
            >
              <option value="">{t("calendar.filters.allTypes")}</option>
              <option value="expense">{t("calendar.type.expense")}</option>
              <option value="income">{t("calendar.type.income")}</option>
              <option value="transfer">{t("calendar.type.transfer")}</option>
            </select>
            <Button type="button" variant="secondary" size="md" onClick={clearFilters}>
              {t("calendar.filters.clear")}
            </Button>
          </div>

          <details className="mt-3 rounded-lg border border-slate-200 p-3">
            <summary className="cursor-pointer text-sm font-semibold text-slate-700">{t("calendar.filters.advanced")}</summary>
            <div className="mt-3 grid gap-2">
              <select
                value={categoryId}
                onChange={(e) => setCategoryId(e.target.value)}
                className="rounded-lg border border-slate-200 px-3 py-2 text-sm text-slate-700 focus:border-blue-500 focus:outline-none"
              >
                <option value="">{t("calendar.filters.allCategories")}</option>
                {categoryOptions.map((category) => (
                  <option key={category.id} value={category.id}>
                    {category.name}
                  </option>
                ))}
              </select>
            </div>
          </details>

          <div className="mt-3 flex flex-wrap items-center gap-2 text-xs">
            {accountId && (
              <span className="rounded-full bg-slate-100 px-3 py-1 text-slate-700">
                {t("calendar.filters.account")}: {accounts.find((item) => item.id === accountId)?.name || accountId}
              </span>
            )}
            {type && <span className="rounded-full bg-slate-100 px-3 py-1 text-slate-700">{t("calendar.filters.type")}: {typeLabel(type)}</span>}
            {categoryId && (
              <span className="rounded-full bg-slate-100 px-3 py-1 text-slate-700">
                {t("calendar.filters.category")}: {categories.find((item) => item.id === categoryId)?.name || categoryId}
              </span>
            )}
          </div>
        </div>

        {viewMode === "month" && (
          <div className="grid gap-4 xl:grid-cols-[minmax(0,1fr)_340px]">
            <div className="overflow-hidden rounded-xl border border-slate-200 bg-white shadow-sm">
              <div className="grid grid-cols-7 border-b border-slate-200 bg-slate-50">
                {weekdayLabels.map((name) => (
                  <p key={name} className="px-3 py-2 text-xs font-semibold uppercase tracking-wide text-slate-500">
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
                          await moveTxnDate(data.id, key, data.fromDate, true);
                        } catch {
                          // ignore invalid drag payload
                        }
                      }}
                      className={`group relative min-h-[112px] border-b border-r border-slate-100 px-2 py-2 text-left transition ${
                        isSelected ? "bg-blue-50/70" : "hover:bg-slate-50"
                      } ${dragOverDate === key ? "ring-2 ring-blue-300 ring-inset" : ""} ${isCurrentMonth ? "text-slate-900" : "text-slate-400"}`}
                    >
                      <div className="flex items-start justify-between">
                        <span
                          className={`inline-flex h-6 min-w-6 items-center justify-center rounded-full px-1 text-xs font-semibold ${
                            isToday ? "bg-slate-900 text-white" : "text-inherit"
                          }`}
                        >
                          {date.getDate()}
                        </span>
                        <span className="opacity-0 transition group-hover:opacity-100">
                          <button
                            type="button"
                            onClick={(event) => {
                              event.stopPropagation();
                              addWithDate(key);
                            }}
                            className="inline-flex h-6 w-6 items-center justify-center rounded-md border border-slate-200 bg-white text-sm font-bold text-slate-700 hover:bg-slate-50"
                          >
                            +
                          </button>
                        </span>
                      </div>
                      <div className="mt-3 space-y-1 text-xs">
                        {aggregate && aggregate.transactionCount > 0 && (
                          <>
                            <p className="font-semibold text-rose-700">-{formatAmount(aggregate.expenseTotal)}</p>
                            <p className="text-slate-500">
                              {aggregate.transactionCount} {t("calendar.labels.txns")}
                            </p>
                          </>
                        )}
                      </div>
                    </div>
                  );
                })}
              </div>
            </div>
            <div className="rounded-xl border border-slate-200 bg-white p-4 shadow-sm">
              <p className="text-sm font-semibold text-slate-700">{selectedDateObj.toLocaleDateString(locale)}</p>
              <div className="mt-3 grid grid-cols-2 gap-2 text-xs">
                <div className="rounded-lg bg-emerald-50 px-3 py-2 text-emerald-700">
                  <p>{t("calendar.labels.income")}</p>
                  <p className="mt-1 text-base font-semibold">{formatAmount(dayData?.incomeTotal ?? selectedDayAggregate?.incomeTotal ?? 0)}</p>
                </div>
                <div className="rounded-lg bg-rose-50 px-3 py-2 text-rose-700">
                  <p>{t("calendar.labels.expense")}</p>
                  <p className="mt-1 text-base font-semibold">{formatAmount(dayData?.expenseTotal ?? selectedDayAggregate?.expenseTotal ?? 0)}</p>
                </div>
                <div className="rounded-lg bg-blue-50 px-3 py-2 text-blue-700">
                  <p>{t("calendar.labels.transfer")}</p>
                  <p className="mt-1 text-base font-semibold">{dayData?.transferCount ?? selectedDayAggregate?.transferCount ?? 0}</p>
                </div>
                <div className="rounded-lg bg-slate-100 px-3 py-2 text-slate-700">
                  <p>{t("calendar.labels.net")}</p>
                  <p className="mt-1 text-base font-semibold">{formatAmount(dayData?.net ?? selectedDayAggregate?.net ?? 0)}</p>
                </div>
              </div>
              <Button type="button" variant="primary" size="md" fullWidth className="mt-3" onClick={() => addWithDate(selectedDate)}>
                {t("calendar.actions.add")}
              </Button>
              <div className="mt-4 space-y-2">
                {dayLoading && <p className="text-xs text-slate-500">{t("calendar.loading.day")}</p>}
                {!dayLoading && (dayData?.items?.length || 0) === 0 && <p className="text-xs text-slate-500">{t("calendar.labels.noTransactions")}</p>}
                {!dayLoading &&
                  (dayData?.items || []).map((item) => (
                    <div key={item.id} className="rounded-lg border border-slate-200 px-3 py-2">
                      <div className="flex items-center justify-between gap-2">
                        <p className="truncate text-sm font-semibold text-slate-800">{item.type === "transfer" ? t("calendar.type.transfer") : item.categoryName || t("calendar.labels.uncategorized")}</p>
                        <p className="text-sm font-semibold text-slate-900">
                          {item.currency} {formatAmount(Math.abs(item.amount))}
                        </p>
                      </div>
                      <p className="truncate text-xs text-slate-500">{item.accountName}</p>
                      <p className="truncate text-xs text-slate-500">{item.note || "—"}</p>
                      <div
                        draggable
                        onDragStart={(event) => {
                          event.dataTransfer.setData("application/kakeibo-txn", JSON.stringify({ id: item.id, fromDate: item.txnDate }));
                          event.dataTransfer.effectAllowed = "move";
                        }}
                        className="mt-2 inline-flex cursor-grab rounded-md border border-slate-200 px-2 py-1 text-[11px] font-semibold text-slate-600 active:cursor-grabbing"
                      >
                        {t("calendar.actions.dragToAnotherDay")}
                      </div>
                      <div className="mt-2 flex gap-2">
                        <Button type="button" variant="secondary" size="sm" onClick={() => openEdit(item)}>
                          {t("calendar.actions.edit")}
                        </Button>
                        <Button type="button" variant="danger" size="sm" onClick={() => setPendingDeleteTxn(item)}>
                          {t("calendar.actions.delete")}
                        </Button>
                      </div>
                    </div>
                  ))}
              </div>
            </div>
          </div>
        )}

        {viewMode === "week" && (
          <div className="rounded-xl border border-slate-200 bg-white p-4 shadow-sm">
            <div className="grid gap-3 md:grid-cols-7">
              {weekDates.map((date) => {
                const key = toDateKey(date);
                const aggregate = monthData[key];
                const selected = key === selectedDate;
                return (
                  <button
                    key={key}
                    type="button"
                    onClick={() => setSelectedDate(key)}
                    className={`rounded-lg border px-3 py-3 text-left transition ${selected ? "border-blue-300 bg-blue-50" : "border-slate-200 hover:bg-slate-50"}`}
                  >
                    <p className="text-xs font-semibold text-slate-500">{date.toLocaleDateString(locale, { weekday: "short" })}</p>
                    <p className="text-sm font-semibold text-slate-900">{date.getDate()}</p>
                    <p className="mt-2 text-xs text-rose-700">{t("calendar.labels.expense")}: {formatAmount(aggregate?.expenseTotal ?? 0)}</p>
                    <p className="text-xs text-slate-500">{aggregate?.transactionCount ?? 0} {t("calendar.labels.txns")}</p>
                  </button>
                );
              })}
            </div>
            <div className="mt-4">
              <Button type="button" variant="primary" size="md" onClick={() => addWithDate(selectedDate)}>
                {t("calendar.actions.addOn")} {selectedDate}
              </Button>
            </div>
          </div>
        )}

        {viewMode === "day" && (
          <div className="rounded-xl border border-slate-200 bg-white p-4 shadow-sm">
            <div className="flex items-center justify-between gap-2">
              <p className="text-sm font-semibold text-slate-700">{selectedDateObj.toLocaleDateString(locale)}</p>
              <Button type="button" variant="primary" size="md" onClick={() => addWithDate(selectedDate)}>
                {t("calendar.actions.add")}
              </Button>
            </div>
            <div className="mt-3 grid gap-2 md:grid-cols-4 text-xs">
              <div className="rounded-lg bg-emerald-50 px-3 py-2 text-emerald-700">{t("calendar.labels.income")}: {formatAmount(dayData?.incomeTotal ?? 0)}</div>
              <div className="rounded-lg bg-rose-50 px-3 py-2 text-rose-700">{t("calendar.labels.expense")}: {formatAmount(dayData?.expenseTotal ?? 0)}</div>
              <div className="rounded-lg bg-blue-50 px-3 py-2 text-blue-700">{t("calendar.labels.transfer")}: {dayData?.transferCount ?? 0}</div>
              <div className="rounded-lg bg-slate-100 px-3 py-2 text-slate-700">{t("calendar.labels.net")}: {formatAmount(dayData?.net ?? 0)}</div>
            </div>
            <div className="mt-4 space-y-2">
              {dayLoading && <p className="text-sm text-slate-500">{t("calendar.loading.generic")}</p>}
              {!dayLoading && (dayData?.items?.length || 0) === 0 && <p className="text-sm text-slate-500">{t("calendar.labels.noTransactions")}</p>}
              {!dayLoading &&
                (dayData?.items || []).map((item) => (
                  <div key={item.id} className="rounded-lg border border-slate-200 px-3 py-2">
                    <div className="flex items-center justify-between gap-2">
                      <p className="text-sm font-semibold text-slate-900">{item.type === "transfer" ? t("calendar.type.transfer") : item.categoryName || t("calendar.labels.uncategorized")}</p>
                      <p className="text-sm font-semibold text-slate-900">
                        {item.currency} {formatAmount(Math.abs(item.amount))}
                      </p>
                    </div>
                    <p className="truncate text-xs text-slate-500">{item.accountName}</p>
                    <p className="truncate text-xs text-slate-500">{item.note || "—"}</p>
                    <div
                      draggable
                      onDragStart={(event) => {
                        event.dataTransfer.setData("application/kakeibo-txn", JSON.stringify({ id: item.id, fromDate: item.txnDate }));
                        event.dataTransfer.effectAllowed = "move";
                      }}
                      className="mt-2 inline-flex cursor-grab rounded-md border border-slate-200 px-2 py-1 text-[11px] font-semibold text-slate-600 active:cursor-grabbing"
                    >
                      {t("calendar.actions.dragToAnotherDay")}
                    </div>
                    <div className="mt-2 flex gap-2">
                      <Button type="button" variant="secondary" size="sm" onClick={() => openEdit(item)}>
                        {t("calendar.actions.edit")}
                      </Button>
                      <Button type="button" variant="danger" size="sm" onClick={() => setPendingDeleteTxn(item)}>
                        {t("calendar.actions.delete")}
                      </Button>
                    </div>
                  </div>
                ))}
            </div>
          </div>
        )}

        {monthLoading && <p className="text-sm text-slate-500">{t("calendar.loading.month")}</p>}
      </div>

      {showCreateDialog && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-slate-900/40 p-4">
          <form
            onSubmit={saveCreate}
            className="max-h-[90vh] w-full max-w-2xl overflow-y-auto rounded-xl border border-slate-200 bg-white p-5 shadow-xl md:p-6"
          >
            <div className="flex items-start gap-3">
              <div>
                <p className="text-base font-semibold text-slate-900">{t("transactions.new")}</p>
                <p className="text-xs text-slate-500">{createForm.txnDate}</p>
              </div>
            </div>

            <div className="mt-4">
              <TransactionFormFields
                form={createForm}
                setForm={setCreateForm}
                accounts={accounts}
                categories={categories}
                className="grid gap-3 md:grid-cols-2"
              />
            </div>

            <div className="mt-5 flex justify-end gap-2">
              <Button type="button" variant="secondary" size="md" onClick={closeCreateDialog} disabled={creating}>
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
        </div>
      )}

      {editing && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-slate-900/40 p-4">
          <form onSubmit={saveEdit} className="w-full max-w-md rounded-xl border border-slate-200 bg-white p-5 shadow-xl">
            <p className="text-base font-semibold text-slate-900">{t("calendar.edit.title")}</p>
            <label className="mt-3 block">
              <span className="text-xs font-semibold text-slate-600">{t("calendar.edit.amount")}</span>
              <input
                value={editAmount}
                onChange={(e) => setEditAmount(e.target.value)}
                inputMode="decimal"
                className="mt-1 w-full rounded-lg border border-slate-200 px-3 py-2 text-sm text-slate-800 outline-none focus:border-blue-500"
              />
            </label>
            <label className="mt-3 block">
              <span className="text-xs font-semibold text-slate-600">{t("calendar.edit.date")}</span>
              <input
                type="date"
                value={editDate}
                onChange={(e) => setEditDate(e.target.value)}
                className="mt-1 w-full rounded-lg border border-slate-200 px-3 py-2 text-sm text-slate-800 outline-none focus:border-blue-500"
              />
            </label>
            <label className="mt-3 block">
              <span className="text-xs font-semibold text-slate-600">{t("calendar.edit.note")}</span>
              <textarea
                value={editNote}
                onChange={(e) => setEditNote(e.target.value)}
                rows={3}
                className="mt-1 w-full rounded-lg border border-slate-200 px-3 py-2 text-sm text-slate-800 outline-none focus:border-blue-500"
              />
            </label>
            <div className="mt-4 flex justify-end gap-2">
              <Button type="button" variant="secondary" size="md" onClick={closeEdit}>
                {t("common.cancel")}
              </Button>
              <Button type="submit" variant="primary" size="md">
                {t("common.save")}
              </Button>
            </div>
          </form>
        </div>
      )}
      {pendingDeleteTxn && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-slate-900/40 p-4">
          <div className="w-full max-w-md rounded-xl border border-slate-200 bg-white p-5 shadow-xl">
            <p className="text-base font-semibold text-slate-900">{t("calendar.confirm.deleteTitle")}</p>
            <p className="mt-2 text-sm text-slate-600">{t("calendar.confirm.delete")}</p>
            <div className="mt-4 flex justify-end gap-2">
              <Button type="button" variant="secondary" size="md" onClick={() => setPendingDeleteTxn(null)}>
                {t("common.cancel")}
              </Button>
              <Button type="button" variant="danger" size="md" onClick={confirmDeleteTxn}>
                {t("calendar.actions.delete")}
              </Button>
            </div>
          </div>
        </div>
      )}
    </ProtectedShell>
  );
}
