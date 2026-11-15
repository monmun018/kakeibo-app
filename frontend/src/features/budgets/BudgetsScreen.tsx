"use client";

import { Dialog, Transition } from "@headlessui/react";
import React, { Fragment, useCallback, useMemo, useRef, useState, FormEvent } from "react";
import { Check, Pencil, Plus, Trash2 } from "lucide-react";
import { Button } from "../../components/button";
import { useDevice } from "../../components/device-provider";
import { useI18n } from "../../components/i18n-provider";
import { useNotification } from "../../components/notification-provider";
import { MonthNavigator } from "../../components/ui/month-navigator";
import { ActionMenu } from "../../components/ui/action-menu";
import { LoadingState } from "../../components/ui/empty-state";
import { BudgetDesktopCard } from "./desktop/BudgetCard";
import { BudgetMobileCard } from "./mobile/BudgetCard";
import { getCategoryIcon, ICON_OPTIONS } from "../../lib/category-icons";
import {
  type MoneyFractionMode,
  formatNumberAmount,
  getMoneyFractionDigits,
  getMoneyFractionMode,
} from "../../lib/money-format";
import { extractErrorMessage } from "../../lib/api-error";
import { monthKey } from "../../lib/date-utils";
import { usePageHeader } from "../../hooks/use-page-header";
import { useBudgets, useSaveBudgetMutation } from "./queries";
import { useUserSettings } from "../settings";
import {
  useCategories,
  useCreateCategoryMutation,
  useUpdateCategoryMutation,
  useDeleteCategoryMutation,
  type Category,
  type CategoryType,
} from "../categories";
import type { Budget } from "./model";

const FAST_SAVE_THRESHOLD_MS = 300;
const MIN_PROCESSING_VISIBLE_MS = 500;
const SUCCESS_VISIBLE_MS = 800;
const ROW_SUCCESS_HIGHLIGHT_MS = 3000;

function monthToDate(month: string) {
  return month ? `${month}-01` : "";
}

function fmt(value: number) {
  return formatNumberAmount(Number(value || 0));
}

const CATEGORY_COLORS = [
  "#ef4444",
  "#f97316",
  "#f59e0b",
  "#10b981",
  "#06b6d4",
  "#3b82f6",
  "#6366f1",
  "#8b5cf6",
  "#ec4899",
  "#64748b",
];

const EMPTY_CATEGORIES: Category[] = [];
const EMPTY_BUDGETS: Budget[] = [];

export function BudgetsScreen() {
  const { t } = useI18n();
  const isMobile = useDevice() === "mobile";
  const notification = useNotification();
  const [month, setMonth] = useState(monthKey());

  const categoriesQuery = useCategories();
  const budgetsQuery = useBudgets(month);
  const userSettingsQuery = useUserSettings();
  const baseCurrency = userSettingsQuery.data?.baseCurrency || "VND";

  const rawCategories = categoriesQuery.data ?? EMPTY_CATEGORIES;
  const rawBudgets = budgetsQuery.data ?? EMPTY_BUDGETS;
  const categoriesLoading = categoriesQuery.isLoading;
  const budgetsLoading = budgetsQuery.isLoading;
  const categoriesError = categoriesQuery.error;
  const budgetsError = budgetsQuery.error;

  const saveBudgetMutation = useSaveBudgetMutation();
  const createCategoryMutation = useCreateCategoryMutation();
  const updateCategoryMutation = useUpdateCategoryMutation();
  const deleteCategoryMutation = useDeleteCategoryMutation();

  const categories = useMemo(() => rawCategories.filter((c) => c.type === "expense"), [rawCategories]);
  const budgets = rawBudgets;
  const loading = categoriesLoading || budgetsLoading;
  const queryError = categoriesError || budgetsError;

  const [draftAmounts, setDraftAmounts] = useState<Record<string, string>>({});
  const [moneyFractionMode] = useState<MoneyFractionMode>(() => getMoneyFractionMode());
  const [rowActionState, setRowActionState] = useState<Record<string, "idle" | "saving" | "success">>({});
  const [rowSuccessHighlight, setRowSuccessHighlight] = useState<Record<string, boolean>>({});
  const [error, setError] = useState<string | null>(null);
  const rowTimersRef = useRef<Record<string, number[]>>({});

  // Category Modal State
  const [showCategoryModal, setShowCategoryModal] = useState(false);
  const [editingCategory, setEditingCategory] = useState<Category | null>(null);
  const [showIconPicker, setShowIconPicker] = useState(false);
  const [categoryForm, setCategoryForm] = useState<{
    name: string;
    type: CategoryType;
    icon: string;
    color: string;
  }>({
    name: "",
    type: "expense",
    icon: "dots",
    color: "#64748b",
  });

  const fractionDigits = useMemo(
    () => getMoneyFractionDigits(moneyFractionMode, baseCurrency),
    [moneyFractionMode, baseCurrency],
  );
  const inputPlaceholder = fractionDigits === 0 ? "0" : "0.00";
  const quickAdjustValues = useMemo(
    () => (fractionDigits === 0 ? [1000, 5000, 10000, 50000] : [10, 50, 100, 500]),
    [fractionDigits],
  );

  const attachTimersCleanupRef = useCallback((node: HTMLDivElement | null) => {
    if (!node) return;
    return () => {
      Object.values(rowTimersRef.current)
        .flat()
        .forEach((timerId) => {
          window.clearTimeout(timerId);
        });
    };
  }, []);

  const [prevSyncInputs, setPrevSyncInputs] = useState<{
    categories: Category[];
    budgets: Budget[];
    fractionDigits: number;
    month: string;
  } | null>(null);

  if (
    !prevSyncInputs ||
    prevSyncInputs.categories !== categories ||
    prevSyncInputs.budgets !== budgets ||
    prevSyncInputs.fractionDigits !== fractionDigits ||
    prevSyncInputs.month !== month
  ) {
    const monthChanged = prevSyncInputs !== null && prevSyncInputs.month !== month;
    setPrevSyncInputs({ categories, budgets, fractionDigits, month });

    if (categories.length > 0 || budgets.length > 0) {
      const budgetMap = new Map(budgets.map((budget) => [budget.categoryId, budget]));
      const newServerAmounts: Record<string, string> = {};
      for (const category of categories) {
        const budget = budgetMap.get(category.id);
        const amount = Number(budget?.amount ?? 0);
        newServerAmounts[category.id] = !budgetMap.has(category.id)
          ? ""
          : fractionDigits === 0
            ? String(Math.round(amount))
            : amount.toFixed(fractionDigits);
      }

      setDraftAmounts((prevDrafts) => {
        if (monthChanged || Object.keys(prevDrafts).length === 0) {
          return newServerAmounts;
        }

        // Merge: preserve unsaved edits on other rows while adopting new server values for clean rows
        const oldBudgetMap = new Map(
          (prevSyncInputs?.budgets ?? []).map((budget) => [budget.categoryId, budget]),
        );
        const oldFractionDigits = prevSyncInputs?.fractionDigits ?? fractionDigits;
        const oldServerAmounts: Record<string, string> = {};
        for (const category of prevSyncInputs?.categories ?? []) {
          const budget = oldBudgetMap.get(category.id);
          const amount = Number(budget?.amount ?? 0);
          oldServerAmounts[category.id] = !oldBudgetMap.has(category.id)
            ? ""
            : oldFractionDigits === 0
              ? String(Math.round(amount))
              : amount.toFixed(oldFractionDigits);
        }

        const merged: Record<string, string> = { ...newServerAmounts };

        for (const [catId, currentDraft] of Object.entries(prevDrafts)) {
          const oldServerVal = oldServerAmounts[catId];
          const isDirty = oldServerVal !== undefined && currentDraft !== oldServerVal;
          if (isDirty) {
            merged[catId] = currentDraft;
          }
        }

        return merged;
      });
    }
  }

  const budgetRows = useMemo(() => {
    const budgetMap = new Map(budgets.map((budget) => [budget.categoryId, budget]));
    return categories.map((category) => {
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
        hasBudget: Boolean(budget && budget.amount > 0),
      };
    });
  }, [budgets, categories]);

  const budgetedRows = useMemo(() => budgetRows.filter((r) => r.hasBudget), [budgetRows]);
  const unbudgetedRows = useMemo(() => budgetRows.filter((r) => !r.hasBudget), [budgetRows]);

  const monthSummary = useMemo(() => {
    const totalBudget = budgetedRows.reduce((acc, row) => acc + row.amount, 0);
    const totalSpent = budgetRows.reduce((acc, row) => acc + row.spent, 0);
    const totalRemaining = totalBudget - totalSpent;
    const usedPercentage = totalBudget > 0 ? (totalSpent / totalBudget) * 100 : 0;
    return { totalBudget, totalSpent, totalRemaining, usedPercentage };
  }, [budgetedRows, budgetRows]);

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
    const requestStartedAt = performance.now();
    try {
      await saveBudgetMutation.mutateAsync({
        categoryId,
        month: monthToDate(month),
        amount: numericAmount,
      });
      const elapsed = performance.now() - requestStartedAt;
      const processingDelay =
        elapsed < FAST_SAVE_THRESHOLD_MS ? Math.max(0, MIN_PROCESSING_VISIBLE_MS - elapsed) : 0;
      const processingTimer = window.setTimeout(() => {
        setRowActionState((prev) => ({ ...prev, [categoryId]: "success" }));
        setRowSuccessHighlight((prev) => ({ ...prev, [categoryId]: true }));
        const successTimer = window.setTimeout(() => {
          setRowActionState((prev) => ({ ...prev, [categoryId]: "idle" }));
        }, SUCCESS_VISIBLE_MS);
        const highlightTimer = window.setTimeout(() => {
          setRowSuccessHighlight((prev) => ({ ...prev, [categoryId]: false }));
        }, ROW_SUCCESS_HIGHLIGHT_MS);
        rowTimersRef.current[categoryId] = [processingTimer, successTimer, highlightTimer];
      }, processingDelay);
      rowTimersRef.current[categoryId] = [processingTimer];
      notification.success(t("budgetsPage.status.saved"));
    } catch (err: any) {
      setRowActionState((prev) => ({ ...prev, [categoryId]: "idle" }));
      setError(extractErrorMessage(err, t) || t("budgetsPage.errors.save"));
    }
  };

  const handleClearBudget = async (categoryId: string) => {
    setError(null);
    try {
      await saveBudgetMutation.mutateAsync({
        categoryId,
        month: monthToDate(month),
        amount: 0,
      });
      notification.success(t("budgetsPage.status.saved"));
    } catch (err: any) {
      setError(extractErrorMessage(err, t) || t("budgetsPage.errors.save"));
    }
  };

  // Category Modal Handlers
  const openCreateCategory = () => {
    setEditingCategory(null);
    setCategoryForm({ name: "", type: "expense", icon: "dots", color: "#10b981" });
    setShowIconPicker(false);
    setShowCategoryModal(true);
  };

  const openEditCategory = (catId: string) => {
    const cat = categories.find((c) => c.id === catId);
    if (!cat) return;
    setEditingCategory(cat);
    setCategoryForm({
      name: cat.name || "",
      type: "expense",
      icon: cat.icon || "dots",
      color: cat.color || "#10b981",
    });
    setShowIconPicker(false);
    setShowCategoryModal(true);
  };

  const handleCategorySubmit = async (e: FormEvent) => {
    e.preventDefault();
    if (!categoryForm.name.trim()) return;
    setError(null);
    try {
      if (editingCategory) {
        await updateCategoryMutation.mutateAsync({
          id: editingCategory.id,
          data: {
            name: categoryForm.name.trim(),
            type: "expense",
            icon: categoryForm.icon,
            color: categoryForm.color,
          },
        });
        notification.success(t("categoriesPage.status.updated"));
      } else {
        await createCategoryMutation.mutateAsync({
          name: categoryForm.name.trim(),
          type: "expense",
          icon: categoryForm.icon,
          color: categoryForm.color,
        });
        notification.success(t("categoriesPage.status.created"));
      }
      setShowCategoryModal(false);
    } catch (err: any) {
      setError(extractErrorMessage(err, t) || t("categoriesPage.errors.save"));
    }
  };

  const handleDeleteCategory = async (catId: string) => {
    const cat = categories.find((c) => c.id === catId);
    if (!cat) return;
    if (!confirm(t("categoriesPage.confirmDelete").replace("%s", cat.name))) return;
    setError(null);
    try {
      await deleteCategoryMutation.mutateAsync(cat.id);
      notification.success(t("categoriesPage.status.deleted"));
    } catch (err: any) {
      setError(extractErrorMessage(err, t) || t("categoriesPage.errors.delete"));
    }
  };

  const categorySubmitting = createCategoryMutation.isPending || updateCategoryMutation.isPending;

  usePageHeader(
    {
      title: t("nav.budgets"),
      controls: <MonthNavigator value={month} onChange={setMonth} />,
      actions: (
        <button
          type="button"
          onClick={openCreateCategory}
          aria-label={t("categoriesPage.newCategory")}
          className={`inline-flex h-10 shrink-0 items-center justify-center gap-1.5 whitespace-nowrap rounded-[12px] bg-[var(--color-primary-800)] text-sm font-semibold text-[var(--color-text-inverse)] shadow-[var(--shadow-button-primary)] transition hover:bg-[var(--color-primary-900)] ${
            isMobile ? "w-10" : "w-auto px-4"
          }`}
        >
          <Plus className="h-4 w-4 shrink-0" aria-hidden="true" />
          {isMobile ? null : <span>{t("categoriesPage.newCategory")}</span>}
        </button>
      ),
    },
    [isMobile, month, t],
  );

  const displayError =
    error || (queryError ? extractErrorMessage(queryError, t) || t("budgetsPage.errors.load") : null);

  return (
    <div ref={attachTimersCleanupRef} className="mx-auto w-full max-w-7xl space-y-4">
      {displayError ? (
        <div
          data-testid="budgets-error-alert"
          className="rounded-[16px] border border-[var(--color-error-200)] bg-[var(--color-error-50)] px-4 py-3 text-sm text-[var(--color-error-800)]"
        >
          {displayError}
        </div>
      ) : null}

      {/* Monthly Summary Strip */}
      <section className="rounded-[18px] border border-[var(--color-border-subtle)] bg-[var(--color-surface-default)] p-5 shadow-[var(--shadow-soft)]">
        <div className="grid grid-cols-2 gap-x-4 gap-y-3 sm:grid-cols-4 sm:gap-4 sm:divide-x sm:divide-[var(--color-border-subtle)]">
          <div className="min-w-0">
            <span className="text-xs font-medium uppercase tracking-wider text-[var(--color-text-muted)]">
              {t("budgetsPage.totalBudget")}
            </span>
            <p className="mt-1 text-lg font-bold text-[var(--color-text-strong)] sm:text-2xl">
              {fmt(monthSummary.totalBudget)}
            </p>
          </div>
          <div className="min-w-0 sm:pl-4">
            <span className="text-xs font-medium uppercase tracking-wider text-[var(--color-text-muted)]">
              {t("budgetsPage.totalSpent")}
            </span>
            <p className="mt-1 text-lg font-bold text-[var(--color-error-700)] sm:text-2xl">
              {fmt(monthSummary.totalSpent)}
            </p>
          </div>
          <div className="min-w-0 border-t border-[var(--color-border-subtle)] pt-3 sm:border-t-0 sm:pl-4 sm:pt-0">
            <span className="text-xs font-medium uppercase tracking-wider text-[var(--color-text-muted)]">
              {t("budgetsPage.remaining")}
            </span>
            <p
              className={`mt-1 text-lg font-bold sm:text-2xl ${
                monthSummary.totalRemaining < 0
                  ? "text-[var(--color-error-700)]"
                  : "text-[var(--color-success-700)]"
              }`}
            >
              {fmt(monthSummary.totalRemaining)}
            </p>
          </div>
          <div className="min-w-0 border-t border-[var(--color-border-subtle)] pt-3 sm:border-t-0 sm:pl-4 sm:pt-0">
            <span className="text-xs font-medium uppercase tracking-wider text-[var(--color-text-muted)]">
              {t("budgetsPage.usage")}
            </span>
            <p className="mt-1 text-lg font-bold text-[var(--color-text-strong)] sm:text-2xl">
              {monthSummary.usedPercentage.toFixed(1)}%
            </p>
          </div>
        </div>
      </section>

      {loading && budgetRows.length === 0 ? <LoadingState label={t("common.loading")} /> : null}

      {/* Section 1: Budgeted Categories */}
      <div className="space-y-3">
        <div className="flex items-center justify-between px-1">
          <h2 className="text-sm font-semibold uppercase tracking-wider text-[var(--color-text-muted)]">
            {t("budgetsPage.budgetedSection")} ({budgetedRows.length})
          </h2>
        </div>

        {budgetedRows.length === 0 && !loading ? (
          <div className="rounded-[18px] border border-dashed border-[var(--color-border-default)] bg-[var(--color-surface-muted)] p-6 text-center">
            <p className="text-sm text-[var(--color-text-muted)]">{t("budgetsPage.noBudgetedMsg")}</p>
          </div>
        ) : null}

        {budgetedRows.map((row) => {
          const rowState = rowActionState[row.categoryId] ?? "idle";
          const cardProps = {
            row,
            draftAmount: draftAmounts[row.categoryId] ?? "",
            fractionDigits,
            inputPlaceholder,
            quickAdjustValues,
            isSaving: rowState === "saving",
            isSuccessSaved: rowState === "success",
            isHighlighted: rowSuccessHighlight[row.categoryId] === true,
            onSave: () => {
              void handleSaveCategory(row.categoryId);
            },
            onDraftChange: (next: string) =>
              setDraftAmounts((prev) => ({
                ...prev,
                [row.categoryId]: sanitizeDraftInput(next),
              })),
            onQuickAdjust: (value: number) => applyQuickAdjust(row.categoryId, value),
            onUseSpent: () => applyRowPreset(row.categoryId, row.spent),
            onEditCategory: () => openEditCategory(row.categoryId),
            onClearBudget: () => handleClearBudget(row.categoryId),
            onDeleteCategory: () => handleDeleteCategory(row.categoryId),
          };

          return isMobile ? (
            <BudgetMobileCard key={row.categoryId} {...cardProps} />
          ) : (
            <BudgetDesktopCard key={row.categoryId} {...cardProps} />
          );
        })}
      </div>

      {/* Section 2: Unbudgeted Categories */}
      {unbudgetedRows.length > 0 ? (
        <div className="space-y-2 pt-2">
          <h2 className="px-1 text-sm font-semibold uppercase tracking-wider text-[var(--color-text-muted)]">
            {t("budgetsPage.unbudgetedSection")} ({unbudgetedRows.length})
          </h2>

          <div className="divide-y divide-[var(--color-border-subtle)] rounded-[18px] border border-[var(--color-border-subtle)] bg-[var(--color-surface-default)] shadow-[var(--shadow-soft)]">
            {unbudgetedRows.map((row) => {
              const CategoryIcon = getCategoryIcon(row.categoryIcon);
              return (
                <div key={row.categoryId} className="flex items-center justify-between gap-3 px-4 py-3">
                  <div className="flex items-center gap-3">
                    <span
                      className="inline-flex h-8 w-8 items-center justify-center rounded-[8px] border border-[var(--color-border-subtle)]"
                      style={{
                        backgroundColor: row.categoryColor
                          ? `${row.categoryColor}18`
                          : "var(--color-surface-muted)",
                      }}
                    >
                      <CategoryIcon
                        className="h-4 w-4"
                        style={{ color: row.categoryColor || "var(--color-text-muted)" }}
                      />
                    </span>
                    <div>
                      <p className="text-sm font-semibold text-[var(--color-text-strong)]">
                        {row.categoryName}
                      </p>
                      {row.spent > 0 ? (
                        <p className="text-xs text-[var(--color-error-700)] font-medium">
                          {t("budgetsPage.spent")}: {fmt(row.spent)}
                        </p>
                      ) : null}
                    </div>
                  </div>

                  <div className="flex items-center gap-2">
                    <div className="flex items-center gap-1.5">
                      <input
                        type="text"
                        data-testid={`budget-input-${row.categoryId}`}
                        inputMode={fractionDigits === 0 ? "numeric" : "decimal"}
                        value={draftAmounts[row.categoryId] ?? ""}
                        onChange={(e) =>
                          setDraftAmounts((prev) => ({
                            ...prev,
                            [row.categoryId]: sanitizeDraftInput(e.target.value),
                          }))
                        }
                        placeholder={inputPlaceholder}
                        className="h-8 w-24 rounded-[8px] border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-2.5 text-xs text-[var(--color-text-strong)] outline-none focus:border-[var(--color-primary-400)]"
                      />
                      <button
                        type="button"
                        data-testid={`budget-set-btn-${row.categoryId}`}
                        onClick={() => handleSaveCategory(row.categoryId)}
                        className="inline-flex h-8 items-center justify-center rounded-[8px] bg-[var(--color-primary-50)] px-3 text-xs font-semibold text-[var(--color-primary-800)] transition hover:bg-[var(--color-primary-100)]"
                      >
                        {t("budgetsPage.setBudget")}
                      </button>
                    </div>

                    <div data-testid={`unbudgeted-actions-${row.categoryId}`}>
                      <ActionMenu
                        items={[
                          {
                            label: t("common.edit"),
                            icon: Pencil,
                            onClick: () => openEditCategory(row.categoryId),
                          },
                          {
                            label: t("transactions.buttons.delete"),
                            icon: Trash2,
                            variant: "danger",
                            onClick: () => handleDeleteCategory(row.categoryId),
                          },
                        ]}
                      />
                    </div>
                  </div>
                </div>
              );
            })}
          </div>
        </div>
      ) : null}

      {/* Category Create/Edit Modal */}
      <Transition show={showCategoryModal} as={Fragment}>
        <Dialog onClose={() => setShowCategoryModal(false)} className="relative z-50">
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
                <Dialog.Panel className="w-full max-w-md rounded-[18px] border border-[var(--color-border-subtle)] bg-[var(--color-surface-default)] p-6 shadow-xl">
                  <Dialog.Title className="text-lg font-bold text-[var(--color-text-strong)]">
                    {editingCategory
                      ? t("categoriesPage.modal.editTitle")
                      : t("categoriesPage.modal.newTitle")}
                  </Dialog.Title>

                  <form onSubmit={handleCategorySubmit} className="mt-4 space-y-4">
                    <div>
                      <label className="block text-xs font-semibold uppercase tracking-wider text-[var(--color-text-muted)]">
                        {t("categoriesPage.form.name")}
                      </label>
                      <input
                        id="category-name"
                        data-testid="category-name-input"
                        type="text"
                        required
                        value={categoryForm.name}
                        onChange={(e) => setCategoryForm({ ...categoryForm, name: e.target.value })}
                        placeholder={t("categoriesPage.form.namePlaceholder")}
                        className="mt-1 h-10 w-full rounded-[10px] border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-3 text-sm text-[var(--color-text-strong)] outline-none focus:border-[var(--color-primary-400)] focus:ring-4 focus:ring-[var(--focus-ring)]"
                      />
                    </div>

                    {/* Color selection */}
                    <div>
                      <label className="block text-xs font-semibold uppercase tracking-wider text-[var(--color-text-muted)]">
                        {t("categoriesPage.form.color")}
                      </label>
                      <div className="mt-1.5 flex flex-wrap gap-2">
                        {CATEGORY_COLORS.map((c) => (
                          <button
                            key={c}
                            type="button"
                            onClick={() => setCategoryForm({ ...categoryForm, color: c })}
                            className="inline-flex h-7 w-7 items-center justify-center rounded-full transition hover:scale-110"
                            style={{ backgroundColor: c }}
                          >
                            {categoryForm.color === c ? <Check className="h-4 w-4 text-white" /> : null}
                          </button>
                        ))}
                      </div>
                    </div>

                    {/* Icon Selection */}
                    <div>
                      <label className="block text-xs font-semibold uppercase tracking-wider text-[var(--color-text-muted)]">
                        {t("categoriesPage.form.icon")}
                      </label>
                      <div className="mt-1.5 flex max-h-36 flex-wrap gap-2 overflow-y-auto rounded-[10px] border border-[var(--color-border-subtle)] bg-[var(--color-surface-muted)] p-2">
                        {ICON_OPTIONS.map((opt) => {
                          const IconComp = getCategoryIcon(opt);
                          const isSelected = categoryForm.icon === opt;
                          return (
                            <button
                              key={opt}
                              type="button"
                              onClick={() => setCategoryForm({ ...categoryForm, icon: opt })}
                              className={`inline-flex h-9 w-9 items-center justify-center rounded-[8px] border transition ${
                                isSelected
                                  ? "border-[var(--color-primary-500)] bg-[var(--color-primary-50)] text-[var(--color-primary-700)] shadow-xs"
                                  : "border-[var(--color-border-subtle)] bg-[var(--color-surface-default)] text-[var(--color-text-muted)] hover:border-[var(--color-border-strong)]"
                              }`}
                              title={opt}
                            >
                              <IconComp className="h-4 w-4" />
                            </button>
                          );
                        })}
                      </div>
                    </div>

                    <div className="mt-6 flex justify-end gap-2 border-t border-[var(--color-border-subtle)] pt-4">
                      <Button
                        type="button"
                        variant="secondary"
                        size="md"
                        onClick={() => setShowCategoryModal(false)}
                      >
                        {t("common.cancel")}
                      </Button>
                      <Button
                        type="submit"
                        data-testid="category-submit-btn"
                        variant="primary"
                        size="md"
                        loading={categorySubmitting}
                      >
                        {editingCategory ? t("common.save") : t("categoriesPage.actions.create")}
                      </Button>
                    </div>
                  </form>
                </Dialog.Panel>
              </Transition.Child>
            </div>
          </div>
        </Dialog>
      </Transition>
    </div>
  );
}
