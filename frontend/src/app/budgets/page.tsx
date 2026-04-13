"use client";

import React, { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { Button } from "../../components/button";
import { useI18n } from "../../components/i18n-provider";
import { ProtectedShell } from "../../components/protected-shell";
import { getCategoryIcon } from "../../lib/category-icons";
import {
  type MoneyFractionMode,
  formatNumberAmount,
  getMoneyFractionDigits,
  getMoneyFractionMode,
} from "../../lib/money-format";
import { Surface } from "../../components/ui/surface";
import { EmptyState, LoadingState } from "../../components/ui/empty-state";
import { isUiDemoMode } from "../../lib/ui-demo-mode";
import { demoBudgets, formatVnd } from "../../lib/ui-demo-data";

type Budget = {
  id: string;
  categoryId: string;
  categoryName: string;
  amount: number;
  spent: number;
  remaining: number;
  percentage: number;
};
type Category = { id: string; name: string; type: "income" | "expense"; icon?: string; color?: string };
type ApiError = { error?: { code?: string; message?: string }; code?: string; message?: string };

const DEFAULT_API_BASE_URL = process.env.NEXT_PUBLIC_API_BASE_URL ?? "/api";
const API_BASE_URL = sanitizeBaseUrl(DEFAULT_API_BASE_URL);
const FAST_SAVE_THRESHOLD_MS = 300;
const MIN_PROCESSING_VISIBLE_MS = 500;
const SUCCESS_VISIBLE_MS = 800;
const ROW_SUCCESS_HIGHLIGHT_MS = 3000;

function sanitizeBaseUrl(url: string) {
  return url.trim().replace(/\/+$/, "");
}

function extractErrorMessage(payload: unknown): string {
  if (!payload) return "Request failed. The server did not return a response.";
  if (typeof payload === "string") return payload;
  if (typeof payload === "object") {
    const err = payload as ApiError;
    if (err.error) return [err.error.code, err.error.message].filter(Boolean).join(" — ") || "Request failed.";
    return [err.code, err.message].filter(Boolean).join(" — ") || "Request failed.";
  }
  return "Request failed. Check API base URL and token.";
}

function currentMonth() {
  const now = new Date();
  return `${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, "0")}`;
}

function monthToDate(month: string) {
  return month ? `${month}-01` : "";
}

function fmt(value: number) {
  return formatNumberAmount(Number(value || 0));
}

export default function BudgetsPage() {
  const { t } = useI18n();
  if (isUiDemoMode()) {
    return (
      <ProtectedShell title={t("budgetsPage.title")} description={t("budgetsPage.description")}>
        <Surface padding="md" className="space-y-4">
          <div className="flex items-start justify-between gap-4">
            <div>
              <p className="eyebrow-label">{t("shell.workspace")}</p>
              <h2 className="headline-sm mt-2 text-[var(--color-text-strong)]">{t("budgetsPage.title")}</h2>
              <p className="body-md mt-2 text-[var(--color-text-muted)]">
                Demo mode: budget save is disabled. This screen shows the budget progress layout.
              </p>
            </div>
            <Button type="button" variant="secondary" disabled>
              {t("common.save")}
            </Button>
          </div>

          <div className="grid gap-3">
            {demoBudgets.map((row) => {
              const usedPct = row.amount > 0 ? Math.round((row.spent / row.amount) * 100) : 0;
              const barPct = Math.max(0, Math.min(100, usedPct));
              const tone =
                usedPct > 100 ? "bg-[var(--color-error-700)]" : usedPct > 70 ? "bg-[var(--color-accent-600)]" : "bg-[var(--color-success-700)]";
              return (
                <Surface key={row.categoryId} padding="md">
                  <div className="flex items-start justify-between gap-4">
                    <div className="min-w-0">
                      <p className="title-sm text-[var(--color-text-strong)]">{row.categoryName}</p>
                      <p className="body-sm mt-1 text-[var(--color-text-muted)]">
                        Budget {formatVnd(row.amount)}đ · Spent {formatVnd(row.spent)}đ
                      </p>
                    </div>
                    <span className="label-md rounded-full border border-[var(--color-border-default)] bg-[var(--color-surface-muted)] px-3 py-1 text-[var(--color-text-base)]">
                      {usedPct}%
                    </span>
                  </div>
                  <div className="mt-3 h-2.5 overflow-hidden rounded-full bg-[var(--color-border-subtle)]">
                    <div className={`h-full ${tone}`} style={{ width: `${barPct}%` }} />
                  </div>
                </Surface>
              );
            })}
          </div>
        </Surface>
      </ProtectedShell>
    );
  }
  const [month, setMonth] = useState(currentMonth());
  const [categories, setCategories] = useState<Category[]>([]);
  const [budgets, setBudgets] = useState<Budget[]>([]);
  const [draftAmounts, setDraftAmounts] = useState<Record<string, string>>({});
  const [moneyFractionMode, setMoneyFractionMode] = useState<MoneyFractionMode>("two_decimals");
  const [loading, setLoading] = useState(false);
  const [rowActionState, setRowActionState] = useState<Record<string, "idle" | "saving" | "success">>({});
  const [rowSuccessHighlight, setRowSuccessHighlight] = useState<Record<string, boolean>>({});
  const [error, setError] = useState<string | null>(null);
  const rowTimersRef = useRef<Record<string, number[]>>({});

  const token = useMemo(() => (typeof window !== "undefined" ? localStorage.getItem("accessToken") || "" : ""), []);
  const fractionDigits = useMemo(() => getMoneyFractionDigits(moneyFractionMode), [moneyFractionMode]);
  const inputPlaceholder = fractionDigits === 0 ? "0" : "0.00";
  const quickAdjustValues = useMemo(() => (fractionDigits === 0 ? [1000, 5000, 10000, 50000] : [10, 50, 100, 500]), [fractionDigits]);

  useEffect(() => {
    setMoneyFractionMode(getMoneyFractionMode());
  }, []);

  useEffect(() => {
    return () => {
      Object.values(rowTimersRef.current).flat().forEach((timerId) => {
        window.clearTimeout(timerId);
      });
    };
  }, []);

  const request = useCallback(
    async <T,>(path: string, options?: RequestInit): Promise<T> => {
      const res = await fetch(`${API_BASE_URL}${path}`, {
        ...options,
        headers: {
          "Content-Type": "application/json",
          ...(options?.headers || {}),
          ...(token ? { Authorization: `Bearer ${token}` } : {}),
        },
      });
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

  const loadData = useCallback(async (options?: { silent?: boolean }) => {
    const silent = options?.silent === true;
    if (!silent) setLoading(true);
    setError(null);
    try {
      const [rawCategories, rawBudgets] = await Promise.all([
        request<Category[] | { items?: Category[] }>("/categories"),
        request<Budget[]>(`/budgets?month=${monthToDate(month)}`),
      ]);
      const categoryItems = Array.isArray(rawCategories) ? rawCategories : rawCategories.items || [];
      const expenseCategories = categoryItems.filter((c) => c.type === "expense");
      const budgetItems = rawBudgets || [];
      const budgetMap = new Map(budgetItems.map((budget) => [budget.categoryId, budget]));
      setCategories(expenseCategories);
      setBudgets(budgetItems);
      setDraftAmounts(
        Object.fromEntries(
          expenseCategories.map((category) => {
            const amount = Number(budgetMap.get(category.id)?.amount ?? 0);
            if (!budgetMap.has(category.id)) return [category.id, ""];
            return [category.id, fractionDigits === 0 ? String(Math.round(amount)) : amount.toFixed(fractionDigits)];
          }),
        ),
      );
    } catch (err: any) {
      setError(err?.message || t("budgetsPage.errors.load"));
    } finally {
      if (!silent) setLoading(false);
    }
  }, [fractionDigits, month, request, t]);

  useEffect(() => {
    loadData();
  }, [loadData]);

  const budgetRows = useMemo(() => {
    const budgetMap = new Map(budgets.map((budget) => [budget.categoryId, budget]));
    return categories
      .map((category) => {
        const budget = budgetMap.get(category.id);
        const amount = budget?.amount ?? 0;
        const spent = budget?.spent ?? 0;
        const remaining = amount - spent;
        const percentage = amount > 0 ? (spent / amount) * 100 : 0;
        return {
          categoryId: category.id,
          categoryName: category.name,
          categoryIcon: category.icon || "dots",
          categoryColor: category.color || "#64748b",
          amount,
          spent,
          remaining,
          percentage,
          hasBudget: Boolean(budget),
        };
      })
      .sort((a, b) => a.categoryName.localeCompare(b.categoryName));
  }, [budgets, categories]);

  const monthSummary = useMemo(() => {
    const totalBudget = budgetRows.reduce((acc, row) => acc + row.amount, 0);
    const totalSpent = budgetRows.reduce((acc, row) => acc + row.spent, 0);
    const totalRemaining = totalBudget - totalSpent;
    const usedPercentage = totalBudget > 0 ? (totalSpent / totalBudget) * 100 : 0;
    return { totalBudget, totalSpent, totalRemaining, usedPercentage };
  }, [budgetRows]);

  const parseDraftAmount = useCallback((raw: string) => {
    if (!raw.trim()) return 0;
    const parsed = Number(raw);
    return Number.isFinite(parsed) ? parsed : 0;
  }, []);

  const formatDraftAmount = useCallback(
    (value: number) => {
      const safeValue = Math.max(0, value);
      return fractionDigits === 0 ? String(Math.round(safeValue)) : safeValue.toFixed(fractionDigits);
    },
    [fractionDigits],
  );

  const sanitizeDraftInput = useCallback(
    (raw: string) => {
      if (fractionDigits === 0) {
        return raw.replace(/[^\d]/g, "");
      }
      const normalized = raw.replace(/,/g, ".");
      const [head, ...tail] = normalized.split(".");
      const integerPart = head.replace(/[^\d]/g, "");
      if (tail.length === 0) return integerPart;
      const decimalPart = tail.join("").replace(/[^\d]/g, "").slice(0, fractionDigits);
      return decimalPart.length > 0 ? `${integerPart}.${decimalPart}` : `${integerPart}.`;
    },
    [fractionDigits],
  );

  const applyQuickAdjust = useCallback(
    (categoryId: string, delta: number) => {
      setDraftAmounts((prev) => {
        const current = parseDraftAmount(prev[categoryId] ?? "");
        const next = formatDraftAmount(current + delta);
        return { ...prev, [categoryId]: next };
      });
    },
    [formatDraftAmount, parseDraftAmount],
  );

  const applyRowPreset = useCallback(
    (categoryId: string, value: number) => {
      setDraftAmounts((prev) => ({
        ...prev,
        [categoryId]: formatDraftAmount(value),
      }));
    },
    [formatDraftAmount],
  );

  const clearRowTimers = useCallback((categoryId: string) => {
    const existing = rowTimersRef.current[categoryId];
    if (!existing) return;
    existing.forEach((timerId) => window.clearTimeout(timerId));
    delete rowTimersRef.current[categoryId];
  }, []);

  const handleSaveCategory = async (categoryId: string) => {
    setError(null);
    clearRowTimers(categoryId);
    const draftValue = draftAmounts[categoryId] ?? "";
    const parsedAmount = Number(draftValue);
    if (!Number.isFinite(parsedAmount)) {
      setError(t("budgetsPage.errors.invalidAmount"));
      return;
    }
    const numericAmount = fractionDigits === 0 ? Math.round(parsedAmount) : parsedAmount;
    if (numericAmount <= 0) {
      setError(t("budgetsPage.errors.amountMustBePositive"));
      return;
    }
    setRowActionState((prev) => ({ ...prev, [categoryId]: "saving" }));
    const previousBudgets = budgets;
    const previousDraftValue = draftAmounts[categoryId] ?? "";
    const existingBudget = budgets.find((budget) => budget.categoryId === categoryId) ?? null;
    const spent = Number(existingBudget?.spent ?? 0);
    const remaining = numericAmount - spent;
    const percentage = numericAmount > 0 ? (spent / numericAmount) * 100 : 0;
    const categoryName = categories.find((category) => category.id === categoryId)?.name ?? existingBudget?.categoryName ?? t("budgetsPage.categoryFallback");
    const optimisticBudget: Budget = {
      id: existingBudget?.id ?? `tmp-${categoryId}-${monthToDate(month)}`,
      categoryId,
      categoryName,
      amount: numericAmount,
      spent,
      remaining,
      percentage,
    };
    const requestStartedAt = performance.now();
    setBudgets((prev) => {
      const index = prev.findIndex((budget) => budget.categoryId === categoryId);
      if (index < 0) return [...prev, optimisticBudget];
      return prev.map((budget, budgetIndex) => (budgetIndex === index ? optimisticBudget : budget));
    });
    setDraftAmounts((prev) => ({
      ...prev,
      [categoryId]: formatDraftAmount(numericAmount),
    }));
    try {
      await request("/budgets", {
        method: "POST",
        body: JSON.stringify({
          categoryId,
          month: monthToDate(month),
          amount: numericAmount,
        }),
      });
      const elapsed = performance.now() - requestStartedAt;
      const processingDelay =
        elapsed < FAST_SAVE_THRESHOLD_MS ? Math.max(0, MIN_PROCESSING_VISIBLE_MS - elapsed) : 0;
      const timers: number[] = [];
      const runSuccessState = () => {
        setRowActionState((prev) => ({ ...prev, [categoryId]: "success" }));
        setRowSuccessHighlight((prev) => ({ ...prev, [categoryId]: true }));

        const successToIdleTimer = window.setTimeout(() => {
          setRowActionState((prev) => ({ ...prev, [categoryId]: "idle" }));
        }, SUCCESS_VISIBLE_MS);
        const highlightTimer = window.setTimeout(() => {
          setRowSuccessHighlight((prev) => ({ ...prev, [categoryId]: false }));
        }, ROW_SUCCESS_HIGHLIGHT_MS);
        timers.push(successToIdleTimer, highlightTimer);
        rowTimersRef.current[categoryId] = timers;
      };

      if (processingDelay > 0) {
        const delayTimer = window.setTimeout(runSuccessState, processingDelay);
        timers.push(delayTimer);
        rowTimersRef.current[categoryId] = timers;
      } else {
        runSuccessState();
      }
    } catch (err: any) {
      setBudgets(previousBudgets);
      setDraftAmounts((prev) => ({
        ...prev,
        [categoryId]: previousDraftValue,
      }));
      setError(err?.message || t("budgetsPage.errors.save"));
      setRowActionState((prev) => ({ ...prev, [categoryId]: "idle" }));
      setRowSuccessHighlight((prev) => ({ ...prev, [categoryId]: false }));
    }
  };

  return (
    <ProtectedShell
      title={t("budgetsPage.title")}
      description={t("budgetsPage.description")}
      actions={
        <label className="flex items-center gap-2 text-sm font-semibold text-slate-700">
          <span>{t("dashboard.monthShort")}</span>
          <input
            type="month"
            value={month}
            onChange={(e) => setMonth(e.target.value)}
            className="rounded-lg border border-slate-200 px-3 py-2 text-sm text-slate-900 shadow-sm outline-none focus:border-blue-500 focus:ring-2 focus:ring-blue-100"
          />
        </label>
      }
    >
      <Surface padding="md">
        <div className="mb-4 flex items-center justify-between">
          <h2 className="text-base font-semibold text-slate-900">Budget month summary</h2>
          <span
            className={`rounded-full px-2.5 py-1 text-xs font-semibold ${
              monthSummary.usedPercentage > 100 ? "bg-rose-100 text-rose-700" : "bg-emerald-100 text-emerald-700"
            }`}
          >
            Used {monthSummary.usedPercentage.toFixed(1)}%
          </span>
        </div>
        <div className="grid gap-3 md:grid-cols-3">
          <div className="rounded-lg border border-slate-200 p-3">
            <p className="text-xs font-semibold uppercase tracking-wide text-slate-500">Total budget</p>
            <p className="mt-1 text-xl font-semibold text-slate-900">{fmt(monthSummary.totalBudget)}</p>
          </div>
          <div className="rounded-lg border border-slate-200 p-3">
            <p className="text-xs font-semibold uppercase tracking-wide text-slate-500">Spent</p>
            <p className="mt-1 text-xl font-semibold text-slate-900">{fmt(monthSummary.totalSpent)}</p>
          </div>
          <div className="rounded-lg border border-slate-200 p-3">
            <p className="text-xs font-semibold uppercase tracking-wide text-slate-500">Remaining</p>
            <p className={`mt-1 text-xl font-semibold ${monthSummary.totalRemaining < 0 ? "text-rose-600" : "text-slate-900"}`}>
              {fmt(monthSummary.totalRemaining)}
            </p>
          </div>
        </div>
      </Surface>

      {error ? (
        <div className="rounded-[16px] border border-[var(--color-error-200)] bg-[var(--color-error-50)] px-4 py-3 text-sm text-[var(--color-error-800)]">
          {error}
        </div>
      ) : null}

      <Surface padding="md" className="space-y-3">
        <h2 className="text-base font-semibold text-slate-900">Category budgets</h2>
        {loading ? <LoadingState label={t("common.loading")} /> : null}
        {!loading && budgetRows.length === 0 ? (
          <EmptyState title="No expense categories available." description="Create expense categories first, then assign budgets per month." />
        ) : null}
        {!loading &&
          budgetRows.map((row) => {
            const barPercentage = Math.max(0, Math.min(100, row.percentage));
            const barClass = row.percentage > 100 ? "bg-rose-500" : row.percentage > 70 ? "bg-amber-500" : "bg-emerald-500";
            const rowState = rowActionState[row.categoryId] ?? "idle";
            const isSaving = rowState === "saving";
            const isSuccess = rowState === "success";
            const isHighlighted = rowSuccessHighlight[row.categoryId] === true;
            const CategoryIcon = getCategoryIcon(row.categoryIcon);
            const statusBadgeClass =
              row.percentage > 100
                ? "border-rose-200 bg-rose-50 text-rose-700"
                : row.percentage > 70
                  ? "border-amber-200 bg-amber-50 text-amber-700"
                  : "border-emerald-200 bg-emerald-50 text-emerald-700";
            const statusLabel = row.percentage > 100 ? t("budgetsPage.status.overBudget") : row.percentage > 70 ? t("budgetsPage.status.warningZone") : t("budgetsPage.status.healthy");
            return (
              <form
                key={row.categoryId}
                onSubmit={(event) => {
                  event.preventDefault();
                  void handleSaveCategory(row.categoryId);
                }}
                className={`overflow-hidden rounded-2xl border bg-gradient-to-br from-white via-slate-50/40 to-slate-100/50 p-4 shadow-sm transition ${
                  isHighlighted ? "border-emerald-300 ring-2 ring-emerald-100" : "border-slate-200"
                }`}
              >
                <div className="flex flex-col gap-4 lg:flex-row lg:items-start lg:justify-between">
                  <div className="space-y-3">
                    <div className="flex items-center gap-2">
                      <span
                        className="inline-flex h-8 w-8 items-center justify-center rounded-md border border-slate-200"
                        style={{ backgroundColor: row.categoryColor ? `${row.categoryColor}1A` : "#f8fafc" }}
                        aria-hidden="true"
                      >
                        <CategoryIcon className="h-4 w-4" style={{ color: row.categoryColor || "#64748b" }} />
                      </span>
                      <p className="text-base font-semibold text-slate-900">{row.categoryName}</p>
                      <span className={`rounded-full border px-2 py-0.5 text-[11px] font-semibold ${statusBadgeClass}`}>{statusLabel}</span>
                    </div>
                    <div className="grid grid-cols-3 gap-2">
                      <div className="rounded-lg border border-slate-200 bg-white px-3 py-2">
                        <p className="text-[11px] font-semibold uppercase tracking-wide text-slate-500">Budget</p>
                        <p className="mt-1 text-sm font-semibold text-slate-900">{fmt(row.amount)}</p>
                      </div>
                      <div className="rounded-lg border border-slate-200 bg-white px-3 py-2">
                        <p className="text-[11px] font-semibold uppercase tracking-wide text-slate-500">Spent</p>
                        <p className="mt-1 text-sm font-semibold text-slate-900">{fmt(row.spent)}</p>
                      </div>
                      <div className="rounded-lg border border-slate-200 bg-white px-3 py-2">
                        <p className="text-[11px] font-semibold uppercase tracking-wide text-slate-500">Remaining</p>
                        <p className={`mt-1 text-sm font-semibold ${row.remaining < 0 ? "text-rose-600" : "text-slate-900"}`}>{fmt(row.remaining)}</p>
                      </div>
                    </div>
                    <div>
                      <div className="mb-1 flex items-center justify-between text-[11px] font-semibold text-slate-500">
                        <span>Usage</span>
                        <span>{row.percentage.toFixed(1)}%</span>
                      </div>
                      <div className="relative h-2.5 w-full overflow-hidden rounded-full bg-slate-200/70">
                        <div className={`h-full ${barClass} transition-all`} style={{ width: `${barPercentage}%` }} />
                      </div>
                      <div className="mt-1 flex items-center justify-between text-[10px] text-slate-400">
                        <span>0%</span>
                        <span>50%</span>
                        <span>100%</span>
                      </div>
                    </div>
                  </div>
                  <div className="min-w-64 rounded-xl border border-slate-200 bg-white/90 p-3">
                    <p className="text-xs font-semibold uppercase tracking-wide text-slate-500">Edit budget</p>
                    <div className="mt-2 flex flex-col gap-2 sm:flex-row sm:items-center">
                      <input
                        type="text"
                        inputMode={fractionDigits === 0 ? "numeric" : "decimal"}
                        value={draftAmounts[row.categoryId] ?? ""}
                        onChange={(event) =>
                          setDraftAmounts((prev) => ({
                            ...prev,
                            [row.categoryId]: sanitizeDraftInput(event.target.value),
                          }))
                        }
                        placeholder={inputPlaceholder}
                        disabled={isSaving}
                        className="w-full rounded-lg border border-slate-200 px-3 py-2 text-sm shadow-sm outline-none focus:border-blue-500 focus:ring-2 focus:ring-blue-100"
                      />
                      <Button
                        type="submit"
                        size="md"
                        variant={isSuccess ? "success" : "primary"}
                        loading={isSaving}
                        success={isSuccess}
                        loadingLabel={t("budgetsPage.status.processing")}
                        successLabel={t("budgetsPage.status.saved")}
                        className="w-full sm:w-[152px]"
                      >
                        Update
                      </Button>
                    </div>
                    <div className="mt-2 flex flex-wrap gap-1.5">
                      {quickAdjustValues.map((value) => (
                        <button
                          key={value}
                          type="button"
                          onClick={() => applyQuickAdjust(row.categoryId, value)}
                          disabled={isSaving}
                          className="rounded-md border border-slate-200 bg-slate-50 px-2.5 py-1 text-xs font-semibold text-slate-700 transition hover:border-blue-300 hover:bg-blue-50 hover:text-blue-700"
                        >
                          +{value >= 1000 ? `${value / 1000}K` : value}
                        </button>
                      ))}
                      <button
                        type="button"
                        onClick={() => applyRowPreset(row.categoryId, row.spent)}
                        disabled={isSaving}
                        className="rounded-md border border-emerald-200 bg-emerald-50 px-2.5 py-1 text-xs font-semibold text-emerald-700 transition hover:bg-emerald-100"
                      >
                        Use spent
                      </button>
                      <button
                        type="button"
                        onClick={() => applyRowPreset(row.categoryId, 0)}
                        disabled={isSaving}
                        className="rounded-md border border-slate-200 bg-white px-2.5 py-1 text-xs font-semibold text-slate-600 transition hover:bg-slate-100"
                      >
                        Clear
                      </button>
                    </div>
                  </div>
                </div>
              </form>
            );
          })}
      </Surface>
    </ProtectedShell>
  );
}
