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
import { EmptyState, LoadingState } from "../../components/ui/empty-state";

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

  const summaryPercent = monthSummary.usedPercentage;
  const summaryOver = summaryPercent > 100;

  return (
    <ProtectedShell title={t("budgetsPage.title")} hideContentHeader>
      <div className="mx-auto w-full max-w-6xl">
        <div className="border-b border-[var(--color-border-subtle)] px-1 py-4 md:px-2">
          <div className="flex flex-col gap-3 md:flex-row md:items-center md:justify-between">
            <h1 className="text-[18px] font-extrabold tracking-[var(--tracking-medium)] text-[var(--color-text-strong)] md:text-[20px]">
              {t("budgetsPage.title")}
            </h1>
            <label className="flex items-center gap-2 self-start text-[13px] font-semibold text-[var(--color-text-muted)] md:self-auto">
              <span>{t("dashboard.monthShort")}</span>
              <input
                type="month"
                value={month}
                onChange={(e) => setMonth(e.target.value)}
                className="h-10 rounded-[12px] border border-[var(--color-border-default)] bg-white px-3 text-[14px] font-medium text-[var(--color-text-strong)] outline-none transition focus:border-[var(--color-primary-400)] focus:ring-4 focus:ring-[var(--focus-ring)]"
              />
            </label>
          </div>
        </div>

        <div className="flex flex-wrap items-center gap-x-8 gap-y-2 px-1 py-3 md:px-2">
          <span className="text-[13px] font-medium text-[var(--color-text-muted)]">
            {t("budgetsPage.totalBudget")}{" "}
            <span className="font-bold text-[var(--color-text-strong)]">{fmt(monthSummary.totalBudget)}</span>
          </span>
          <span className="text-[13px] font-medium text-[var(--color-text-muted)]">
            {t("budgetsPage.spent")}{" "}
            <span className="font-bold text-[var(--color-text-strong)]">{fmt(monthSummary.totalSpent)}</span>
          </span>
          <span className="text-[13px] font-medium text-[var(--color-text-muted)]">
            {t("budgetsPage.remaining")}{" "}
            <span
              className={`font-bold ${
                monthSummary.totalRemaining < 0 ? "text-[var(--color-error-700)]" : "text-[var(--color-success-600)]"
              }`}
            >
              {fmt(monthSummary.totalRemaining)}
            </span>
          </span>
          <span
            className={`ml-auto rounded-full px-2.5 py-0.5 text-[12px] font-semibold ${
              summaryOver
                ? "bg-[var(--color-error-50)] text-[var(--color-error-700)]"
                : "bg-[var(--color-success-50)] text-[var(--color-success-700)]"
            }`}
          >
            {summaryPercent.toFixed(1)}%
          </span>
        </div>
      </div>

      {error ? (
        <div className="mx-auto mt-4 w-full max-w-6xl rounded-[16px] border border-[var(--color-error-200)] bg-[var(--color-error-50)] px-4 py-3 text-[14px] text-[var(--color-error-800)]">
          {error}
        </div>
      ) : null}

      <div className="mx-auto mt-4 w-full max-w-6xl space-y-3">
        <h2 className="text-[15px] font-bold tracking-[var(--tracking-medium)] text-[var(--color-text-strong)]">
          {t("budgetsPage.categoryBudgets")}
        </h2>
        {loading ? <LoadingState label={t("common.loading")} /> : null}
        {!loading && budgetRows.length === 0 ? (
          <EmptyState title={t("budgetsPage.noCategoriesMsg")} />
        ) : null}
        {!loading &&
          budgetRows.map((row) => {
            const barPercentage = Math.max(0, Math.min(100, row.percentage));
            const barClass =
              row.percentage > 100
                ? "bg-[var(--color-error-500)]"
                : row.percentage > 70
                  ? "bg-[var(--color-accent-500)]"
                  : "bg-[var(--color-success-500)]";
            const rowState = rowActionState[row.categoryId] ?? "idle";
            const isSaving = rowState === "saving";
            const isHighlighted = rowSuccessHighlight[row.categoryId] === true;
            const CategoryIcon = getCategoryIcon(row.categoryIcon);
            const statusBadgeClass =
              row.percentage > 100
                ? "bg-[var(--color-error-50)] text-[var(--color-error-700)]"
                : row.percentage > 70
                  ? "bg-[var(--color-accent-50)] text-[var(--color-accent-900)]"
                  : "bg-[var(--color-success-50)] text-[var(--color-success-700)]";
            const statusLabel =
              row.percentage > 100
                ? t("budgetsPage.status.overBudget")
                : row.percentage > 70
                  ? t("budgetsPage.status.warningZone")
                  : t("budgetsPage.status.healthy");
            return (
              <form
                key={row.categoryId}
                onSubmit={(event) => {
                  event.preventDefault();
                  void handleSaveCategory(row.categoryId);
                }}
                className={`overflow-hidden rounded-[18px] border bg-[var(--color-surface-default)] p-4 shadow-[var(--shadow-soft)] transition ${
                  isHighlighted
                    ? "border-[var(--color-success-300)] ring-2 ring-[var(--color-success-100)]"
                    : "border-[var(--color-border-subtle)]"
                }`}
              >
                <div className="flex flex-col gap-4 lg:flex-row lg:items-start lg:justify-between">
                  <div className="space-y-3">
                    <div className="flex items-center gap-2">
                      <span
                        className="inline-flex h-8 w-8 items-center justify-center rounded-[10px] border border-[var(--color-border-subtle)]"
                        style={{ backgroundColor: row.categoryColor ? `${row.categoryColor}1A` : "var(--color-surface-muted)" }}
                        aria-hidden="true"
                      >
                        <CategoryIcon
                          className="h-4 w-4"
                          style={{ color: row.categoryColor || "var(--color-text-muted)" }}
                        />
                      </span>
                      <p className="text-[15px] font-bold tracking-[var(--tracking-medium)] text-[var(--color-text-strong)]">
                        {row.categoryName}
                      </p>
                      <span className={`rounded-full px-2 py-0.5 text-[11px] font-semibold ${statusBadgeClass}`}>
                        {statusLabel}
                      </span>
                    </div>
                    <div className="grid grid-cols-3 gap-2">
                      <div className="rounded-[12px] border border-[var(--color-border-subtle)] bg-[var(--color-surface-muted)] px-3 py-2">
                        <p className="text-[11px] font-semibold uppercase tracking-[0.08em] text-[var(--color-text-muted)]">
                          {t("budgetsPage.budgetLabel")}
                        </p>
                        <p className="mt-1 text-[14px] font-bold text-[var(--color-text-strong)]">{fmt(row.amount)}</p>
                      </div>
                      <div className="rounded-[12px] border border-[var(--color-border-subtle)] bg-[var(--color-surface-muted)] px-3 py-2">
                        <p className="text-[11px] font-semibold uppercase tracking-[0.08em] text-[var(--color-text-muted)]">
                          {t("budgetsPage.spent")}
                        </p>
                        <p className="mt-1 text-[14px] font-bold text-[var(--color-text-strong)]">{fmt(row.spent)}</p>
                      </div>
                      <div className="rounded-[12px] border border-[var(--color-border-subtle)] bg-[var(--color-surface-muted)] px-3 py-2">
                        <p className="text-[11px] font-semibold uppercase tracking-[0.08em] text-[var(--color-text-muted)]">
                          {t("budgetsPage.remaining")}
                        </p>
                        <p
                          className={`mt-1 text-[14px] font-bold ${
                            row.remaining < 0 ? "text-[var(--color-error-700)]" : "text-[var(--color-text-strong)]"
                          }`}
                        >
                          {fmt(row.remaining)}
                        </p>
                      </div>
                    </div>
                    <div>
                      <div className="mb-1 flex items-center justify-between text-[11px] font-semibold text-[var(--color-text-muted)]">
                        <span>{t("budgetsPage.usage")}</span>
                        <span>{row.percentage.toFixed(1)}%</span>
                      </div>
                      <div className="relative h-2 w-full overflow-hidden rounded-full bg-[var(--color-surface-muted)]">
                        <div className={`h-full ${barClass} transition-all`} style={{ width: `${barPercentage}%` }} />
                      </div>
                      <div className="mt-1 flex items-center justify-between text-[10px] font-medium text-[var(--color-text-muted)]">
                        <span>0%</span>
                        <span>50%</span>
                        <span>100%</span>
                      </div>
                    </div>
                  </div>
                  <div className="min-w-64 rounded-[14px] border border-[var(--color-border-subtle)] bg-[var(--color-surface-muted)] p-3">
                    <p className="text-[11px] font-semibold uppercase tracking-[0.08em] text-[var(--color-text-muted)]">
                      {t("budgetsPage.editBudget")}
                    </p>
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
                        className="w-full rounded-[10px] border border-[var(--color-border-default)] bg-white px-3 py-2 text-[14px] text-[var(--color-text-strong)] outline-none transition focus:border-[var(--color-primary-400)] focus:ring-4 focus:ring-[var(--focus-ring)]"
                      />
                      <Button type="submit" size="md" disabled={isSaving} className="w-full sm:w-[152px]">
                        {t("budgetsPage.update")}
                      </Button>
                    </div>
                    <div className="mt-2 flex flex-wrap gap-1.5">
                      {quickAdjustValues.map((value) => (
                        <button
                          key={value}
                          type="button"
                          onClick={() => applyQuickAdjust(row.categoryId, value)}
                          disabled={isSaving}
                          className="rounded-[8px] border border-[var(--color-border-subtle)] bg-white px-2.5 py-1 text-[12px] font-semibold text-[var(--color-text-base)] transition hover:border-[var(--color-primary-300)] hover:bg-[var(--color-primary-50)] hover:text-[var(--color-primary-700)]"
                        >
                          +{value >= 1000 ? `${value / 1000}K` : value}
                        </button>
                      ))}
                      <button
                        type="button"
                        onClick={() => applyRowPreset(row.categoryId, row.spent)}
                        disabled={isSaving}
                        className="rounded-[8px] border border-[var(--color-success-200)] bg-[var(--color-success-50)] px-2.5 py-1 text-[12px] font-semibold text-[var(--color-success-700)] transition hover:bg-[var(--color-success-100)]"
                      >
                        {t("budgetsPage.useSpent")}
                      </button>
                      <button
                        type="button"
                        onClick={() => applyRowPreset(row.categoryId, 0)}
                        disabled={isSaving}
                        className="rounded-[8px] border border-[var(--color-border-subtle)] bg-white px-2.5 py-1 text-[12px] font-semibold text-[var(--color-text-muted)] transition hover:bg-[var(--color-surface-muted)]"
                      >
                        {t("budgetsPage.clear")}
                      </button>
                    </div>
                  </div>
                </div>
              </form>
            );
          })}
      </div>
    </ProtectedShell>
  );
}
