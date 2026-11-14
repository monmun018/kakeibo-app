"use client";

import { useMemo, useState } from "react";
import { useI18n } from "../../../components/i18n-provider";
import { useAccounts, type AccountOption } from "../../accounts";
import { useCategories, type CategoryOption } from "../../categories";

export type TransactionFilterChoice = "all" | "1m" | "3m" | "custom";
type FilterChoice = TransactionFilterChoice;
type TypeChoice = "" | "income" | "expense" | "transfer";

type Props = {
  initialChoice: FilterChoice;
  initialFrom: string;
  initialTo: string;
  initialType: TypeChoice;
  initialCategoryId?: string;
  initialAccountId?: string;
  onApply: (params: {
    choice: FilterChoice;
    from: string;
    to: string;
    type: TypeChoice;
    categoryId: string;
    accountId: string;
  }) => void;
};

const EMPTY_ACCOUNTS: AccountOption[] = [];
const EMPTY_CATEGORIES: CategoryOption[] = [];

function getCompatibleCategoryId(
  categories: CategoryOption[],
  categoryId: string,
  targetType: TypeChoice,
): string {
  if (!categoryId) return "";
  if (targetType === "transfer") return "";
  if (categories.length === 0) {
    return targetType === "" ? categoryId : "";
  }
  const category = categories.find((c) => c.id === categoryId);
  if (!category) return "";
  if (targetType === "income" && category.type !== "income") return "";
  if (targetType === "expense" && category.type !== "expense") return "";
  return categoryId;
}

export function TransactionsFilter({
  initialChoice,
  initialFrom,
  initialTo,
  initialType,
  initialCategoryId = "",
  initialAccountId = "",
  onApply,
}: Props) {
  const { t } = useI18n();
  const [choice, setChoice] = useState<FilterChoice>(initialChoice);
  const [from, setFrom] = useState(initialFrom);
  const [to, setTo] = useState(initialTo);
  const [type, setType] = useState<TypeChoice>(initialType);
  const [categoryId, setCategoryId] = useState(initialCategoryId);
  const [accountId, setAccountId] = useState(initialAccountId);
  const [accountSearch, setAccountSearch] = useState("");
  const [categorySearch, setCategorySearch] = useState("");

  const { data: accounts = EMPTY_ACCOUNTS } = useAccounts();
  const { data: categories = EMPTY_CATEGORIES } = useCategories();

  const [prevSyncProps, setPrevSyncProps] = useState({
    initialChoice,
    initialFrom,
    initialTo,
    initialType,
    initialCategoryId,
    initialAccountId,
    categories,
  });

  if (
    prevSyncProps.initialChoice !== initialChoice ||
    prevSyncProps.initialFrom !== initialFrom ||
    prevSyncProps.initialTo !== initialTo ||
    prevSyncProps.initialType !== initialType ||
    prevSyncProps.initialCategoryId !== initialCategoryId ||
    prevSyncProps.initialAccountId !== initialAccountId ||
    prevSyncProps.categories !== categories
  ) {
    setPrevSyncProps({
      initialChoice,
      initialFrom,
      initialTo,
      initialType,
      initialCategoryId,
      initialAccountId,
      categories,
    });
    setChoice(initialChoice);
    setFrom(initialFrom);
    setTo(initialTo);
    setType(initialType);
    setCategoryId(getCompatibleCategoryId(categories, initialCategoryId, initialType));
    setAccountId(initialAccountId);
    setAccountSearch("");
    setCategorySearch("");
  }

  const availableCategories = useMemo(() => {
    if (type === "transfer") return EMPTY_CATEGORIES;
    if (type === "income") return categories.filter((c) => c.type === "income");
    if (type === "expense") return categories.filter((c) => c.type === "expense");
    return categories;
  }, [categories, type]);

  const displayAccounts = useMemo(() => {
    const q = accountSearch.trim().toLowerCase();
    if (!q) return accounts;
    const filtered = accounts.filter((a) => a.name.toLowerCase().includes(q));
    if (accountId && !filtered.some((a) => a.id === accountId)) {
      const selected = accounts.find((a) => a.id === accountId);
      if (selected) return [selected, ...filtered];
    }
    return filtered;
  }, [accounts, accountSearch, accountId]);

  const displayCategories = useMemo(() => {
    if (type === "transfer") return EMPTY_CATEGORIES;
    const q = categorySearch.trim().toLowerCase();
    if (!q) return availableCategories;
    const filtered = availableCategories.filter((c) => c.name.toLowerCase().includes(q));
    if (categoryId && !filtered.some((c) => c.id === categoryId)) {
      const selected = availableCategories.find((c) => c.id === categoryId);
      if (selected) return [selected, ...filtered];
    }
    return filtered;
  }, [availableCategories, categorySearch, categoryId, type]);

  const handleTypeClick = (optValue: string) => {
    const nextType = (type === optValue ? "" : optValue) as TypeChoice;
    setType(nextType);
    const nextCategoryId = getCompatibleCategoryId(categories, categoryId, nextType);
    if (nextCategoryId !== categoryId) {
      setCategoryId(nextCategoryId);
      setCategorySearch("");
    }
  };

  const accountLabel = t("transactions.modal.account") || "Tài khoản";
  const categoryLabel = t("transactions.modal.category") || "Danh mục";

  return (
    <div className="space-y-4">
      <div>
        <p className="text-sm font-semibold text-[var(--color-text-strong)]">{t("filters.time")}</p>
        <div className="mt-2 grid gap-2 sm:grid-cols-2">
          {[
            { value: "all", label: t("filters.all") },
            { value: "1m", label: t("filters.last1Month") },
            { value: "3m", label: t("filters.last3Months") },
            { value: "custom", label: t("filters.customRange") },
          ].map((opt) => (
            <button
              key={opt.value}
              type="button"
              onClick={() => setChoice(opt.value as FilterChoice)}
              className={`rounded-[12px] border px-3 py-2 text-sm font-semibold transition ${
                choice === opt.value
                  ? "border-[var(--color-primary-300)] bg-[var(--color-primary-50)] text-[var(--color-primary-900)]"
                  : "border-[var(--color-border-default)] bg-[var(--color-surface-default)] text-[var(--color-text-base)] hover:border-[var(--color-border-strong)]"
              }`}
            >
              {opt.label}
            </button>
          ))}
        </div>
        {choice === "custom" && (
          <div className="mt-3 grid gap-3 sm:grid-cols-2">
            <label className="flex flex-col gap-1 text-sm text-[var(--color-text-base)]">
              <span>{t("filters.from")}</span>
              <input
                type="date"
                value={from}
                onChange={(e) => setFrom(e.target.value)}
                className="rounded-[12px] border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-3 py-2 text-sm text-[var(--color-text-strong)] shadow-[var(--shadow-soft)] outline-none focus:border-[var(--color-primary-500)] focus:ring-2 focus:ring-[var(--focus-ring)]"
              />
            </label>
            <label className="flex flex-col gap-1 text-sm text-[var(--color-text-base)]">
              <span>{t("filters.to")}</span>
              <input
                type="date"
                value={to}
                onChange={(e) => setTo(e.target.value)}
                className="rounded-[12px] border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-3 py-2 text-sm text-[var(--color-text-strong)] shadow-[var(--shadow-soft)] outline-none focus:border-[var(--color-primary-500)] focus:ring-2 focus:ring-[var(--focus-ring)]"
              />
            </label>
          </div>
        )}
      </div>

      <div>
        <p className="text-sm font-semibold text-[var(--color-text-strong)]">{t("filters.type")}</p>
        <div className="mt-2 flex flex-wrap gap-2">
          {[
            { value: "income", label: t("transactions.types.income") },
            { value: "expense", label: t("transactions.types.expense") },
            { value: "transfer", label: t("transactions.types.transfer") },
          ].map((opt) => (
            <button
              key={opt.value}
              type="button"
              onClick={() => handleTypeClick(opt.value)}
              className={`rounded-[12px] border px-3 py-2 text-sm font-semibold transition ${
                type === opt.value
                  ? "border-[var(--color-primary-300)] bg-[var(--color-primary-50)] text-[var(--color-primary-900)]"
                  : "border-[var(--color-border-default)] bg-[var(--color-surface-default)] text-[var(--color-text-base)] hover:border-[var(--color-border-strong)]"
              }`}
            >
              {opt.label}
            </button>
          ))}
        </div>
        <p className="mt-1 text-xs text-[var(--color-text-muted)]">{t("filters.singleTypeHint")}</p>
      </div>

      <div className="grid gap-3 sm:grid-cols-2">
        <div className="flex flex-col gap-1.5 text-sm text-[var(--color-text-base)]">
          <label htmlFor="filter-account-select" className="font-semibold text-[var(--color-text-strong)]">
            {accountLabel}
          </label>
          <input
            type="text"
            placeholder={`${accountLabel}...`}
            value={accountSearch}
            onChange={(e) => setAccountSearch(e.target.value)}
            aria-label={accountLabel}
            className="rounded-[12px] border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-3 py-1.5 text-xs text-[var(--color-text-strong)] shadow-[var(--shadow-soft)] outline-none focus:border-[var(--color-primary-500)] focus:ring-2 focus:ring-[var(--focus-ring)] placeholder:text-[var(--color-text-muted)]"
          />
          <select
            id="filter-account-select"
            aria-label={accountLabel}
            value={accountId}
            onChange={(e) => setAccountId(e.target.value)}
            className="rounded-[12px] border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-3 py-2 text-sm text-[var(--color-text-strong)] shadow-[var(--shadow-soft)] outline-none focus:border-[var(--color-primary-500)] focus:ring-2 focus:ring-[var(--focus-ring)]"
          >
            <option value="">{t("filters.all")}</option>
            {displayAccounts.map((opt) => (
              <option key={opt.id} value={opt.id}>
                {opt.name}
              </option>
            ))}
          </select>
        </div>
        <div className="flex flex-col gap-1.5 text-sm text-[var(--color-text-base)]">
          <label htmlFor="filter-category-select" className="font-semibold text-[var(--color-text-strong)]">
            {categoryLabel}
          </label>
          <input
            type="text"
            placeholder={`${categoryLabel}...`}
            value={type === "transfer" ? "" : categorySearch}
            disabled={type === "transfer"}
            onChange={(e) => setCategorySearch(e.target.value)}
            aria-label={categoryLabel}
            className="rounded-[12px] border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-3 py-1.5 text-xs text-[var(--color-text-strong)] shadow-[var(--shadow-soft)] outline-none focus:border-[var(--color-primary-500)] focus:ring-2 focus:ring-[var(--focus-ring)] placeholder:text-[var(--color-text-muted)] disabled:cursor-not-allowed disabled:bg-[var(--color-surface-muted)] disabled:text-[var(--color-text-muted)]"
          />
          <select
            id="filter-category-select"
            aria-label={categoryLabel}
            value={type === "transfer" ? "" : categoryId}
            disabled={type === "transfer"}
            onChange={(e) => setCategoryId(e.target.value)}
            className="rounded-[12px] border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-3 py-2 text-sm text-[var(--color-text-strong)] shadow-[var(--shadow-soft)] outline-none focus:border-[var(--color-primary-500)] focus:ring-2 focus:ring-[var(--focus-ring)] disabled:cursor-not-allowed disabled:bg-[var(--color-surface-muted)] disabled:text-[var(--color-text-muted)]"
          >
            <option value="">{t("filters.all")}</option>
            {displayCategories.map((opt) => (
              <option key={opt.id} value={opt.id}>
                {opt.name}
              </option>
            ))}
          </select>
        </div>
      </div>

      <div className="flex justify-end gap-3">
        <button
          type="button"
          className="rounded-[12px] border border-[var(--color-border-default)] px-4 py-2 text-sm font-semibold text-[var(--color-text-base)] hover:bg-[var(--color-surface-muted)]"
          onClick={() => {
            setChoice("all");
            setFrom("");
            setTo("");
            setType("");
            setCategoryId("");
            setAccountId("");
            setAccountSearch("");
            setCategorySearch("");
          }}
        >
          {t("filters.clear")}
        </button>
        <button
          type="button"
          className="rounded-[12px] bg-[var(--color-primary-800)] px-4 py-2 text-sm font-semibold text-[var(--color-text-inverse)] shadow-[var(--shadow-button-primary)] transition hover:bg-[var(--color-primary-900)] focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[var(--color-primary-500)]"
          onClick={() =>
            onApply({
              choice,
              from,
              to,
              type,
              categoryId: getCompatibleCategoryId(categories, categoryId, type),
              accountId,
            })
          }
        >
          {t("filters.apply")}
        </button>
      </div>
    </div>
  );
}
