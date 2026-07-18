"use client";

import { extractErrorMessage } from "../../../lib/api-error";
import { localizedBffFetch } from "../../../lib/bff-fetch";

import { Dialog, Transition } from "@headlessui/react";
import { Fragment, FormEvent, useCallback, useEffect, useMemo, useState } from "react";
import { usePathname, useRouter } from "next/navigation";
import { ChevronLeft, ChevronRight, Plus, Search, SlidersHorizontal, Trash2 } from "lucide-react";
import { ProtectedShell } from "../../../components/protected-shell";
import { useI18n } from "../../../components/i18n-provider";
import { useNotification } from "../../../components/notification-provider";
import { TransactionsFilter } from "../../../components/transactions-filter";
import { navigationState } from "../../../lib/navigation-state";
import { formatNumberAmount } from "../../../lib/money-format";
import { getTransactionTypeIcon } from "../../../lib/transaction-type-icon";
import { Button } from "../../../components/button";
import { EmptyState, ErrorState, LoadingState } from "../../../components/ui/empty-state";
import { PageHeader } from "../../../components/ui/page-header";
import { TransactionRow } from "../../../components/ui/transaction-row";

type Account = { id: string; name: string; currency: string };
type Category = { id: string; name: string; type: "income" | "expense" };
type TransactionType = "income" | "expense" | "transfer";
type ServerTransaction = {
  transactionId: string;
  type: TransactionType;
  accountId: string;
  toAccountId?: string;
  categoryId?: string;
  amount: number;
  currency: string;
  txnDate?: string;
  postingStatus?: string;
  counterpartyName?: string;
  note?: string;
};
type Transaction = ServerTransaction;

type ApiListResponse<T> = { items?: T[] };
type PageResponse<T> = { items: T[]; page: number; size: number; total: number };

function formatAmount(value?: number | string) {
  if (value === undefined || value === null) return formatNumberAmount(0);
  const num = typeof value === "string" ? Number(value) : value;
  if (Number.isNaN(num)) return String(value);
  return formatNumberAmount(num);
}

function currentDateInputFromDate(d: Date) {
  const year = d.getFullYear();
  const month = String(d.getMonth() + 1).padStart(2, "0");
  const day = String(d.getDate()).padStart(2, "0");
  return `${year}-${month}-${day}`;
}

function currentDateInput() {
  return currentDateInputFromDate(new Date());
}

function toInputDate(value?: string) {
  if (!value) return "";
  const d = new Date(value);
  if (Number.isNaN(d.getTime())) return "";
  return currentDateInputFromDate(d);
}

function subtractDays(days: number) {
  const d = new Date();
  d.setDate(d.getDate() - days);
  return currentDateInputFromDate(d);
}

function generateCommandKey(prefix: string) {
  if (typeof crypto !== "undefined" && typeof crypto.randomUUID === "function") {
    return `${prefix}-${crypto.randomUUID()}`;
  }
  return `${prefix}-${Date.now()}-${Math.floor(Math.random() * 1_000_000)}`;
}

export default function TransactionsPage() {
  return <TransactionsLivePage />;
}

function TransactionsLivePage() {
  const router = useRouter();
  const pathname = usePathname();
  const filterStatePath = "/transactions";
  const [accounts, setAccounts] = useState<Account[]>([]);
  const [categories, setCategories] = useState<Category[]>([]);
  const [transactions, setTransactions] = useState<Transaction[]>([]);
  const [loading, setLoading] = useState(false);
  const [page, setPage] = useState(0);
  const [pageSize, setPageSize] = useState(10);
  const [total, setTotal] = useState(0);
  const [activeFilterChoice, setActiveFilterChoice] = useState<"all" | "1m" | "3m" | "custom">("all");
  const [activeFrom, setActiveFrom] = useState("");
  const [activeTo, setActiveTo] = useState("");
  const [activeType, setActiveType] = useState<"" | TransactionType>("");
  const [showFilterModal, setShowFilterModal] = useState(false);
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [showModal, setShowModal] = useState(false);
  const [editing, setEditing] = useState<Transaction | null>(null);
  const [historyQuery, setHistoryQuery] = useState("");
  const [historyInput, setHistoryInput] = useState("");
  const [pendingDeleteTxn, setPendingDeleteTxn] = useState<Transaction | null>(null);
  const [form, setForm] = useState<{
    type: TransactionType;
    accountId: string;
    toAccountId: string;
    categoryId: string;
    amount: string;
    currency: string;
    occurredAt: string;
    note: string;
  }>({
    type: "expense",
    accountId: "",
    toAccountId: "",
    categoryId: "",
    amount: "",
    currency: "",
    occurredAt: currentDateInput(),
    note: "",
  });

  const { t } = useI18n();
  const notification = useNotification();

  const request = useCallback(
    async <T,>(path: string, options?: RequestInit): Promise<T> => {
      const headers = new Headers(options?.headers || {});
      if (!(options?.body instanceof FormData) && !headers.has("Content-Type")) {
        headers.set("Content-Type", "application/json");
      }
      const res = await localizedBffFetch(t, `/api/bff${path}`, { ...options, headers });
      const text = await res.text();
      let payload: any = null;
      try {
        payload = text ? JSON.parse(text) : null;
      } catch {
        payload = text;
      }
      if (!res.ok) {
        throw new Error(extractErrorMessage(payload, t));
      }
      return payload;
    },
    [t],
  );

  const loadRefs = useCallback(async () => {
    try {
      const [acctRes, catRes] = await Promise.all([
        request<ApiListResponse<Account> | Account[]>("/accounts"),
        request<ApiListResponse<Category> | Category[]>("/categories"),
      ]);
      const acctItems = Array.isArray(acctRes) ? acctRes : acctRes.items || [];
      const catItemsRaw = (Array.isArray(catRes) ? catRes : catRes.items || (catRes as any).data || []) as Category[];
      const catItems = catItemsRaw.map((cat) => {
        const normalizedType = typeof cat.type === "string" ? cat.type.toLowerCase() : cat.type;
        const safeType: Category["type"] =
          normalizedType === "income" || normalizedType === "expense" ? normalizedType : "expense";
        return { ...cat, type: safeType };
      });
      setAccounts(acctItems);
      setCategories(catItems);
    } catch (err: any) {
      setError(err?.message || t("transactions.errors.loadRefs"));
    }
  }, [request, t]);

  useEffect(() => {
    if (typeof window === "undefined") return;
    const params = new URLSearchParams(window.location.search);
    if (params.get("import") !== "1") return;
    router.replace("/tools/import-pdf/start");
  }, [router]);

  useEffect(() => {
    const saved = navigationState.getFilters<{
      activeFilterChoice?: "all" | "1m" | "3m" | "custom";
      activeFrom?: string;
      activeTo?: string;
      activeType?: "" | TransactionType;
      page?: number;
      pageSize?: number;
    }>(filterStatePath);
    if (!saved) return;
    if (saved.activeFilterChoice) setActiveFilterChoice(saved.activeFilterChoice);
    if (typeof saved.activeFrom === "string") setActiveFrom(saved.activeFrom);
    if (typeof saved.activeTo === "string") setActiveTo(saved.activeTo);
    if (saved.activeType !== undefined) setActiveType(saved.activeType);
    if (typeof saved.page === "number") setPage(saved.page);
    if (typeof saved.pageSize === "number") setPageSize(saved.pageSize);
  }, [filterStatePath]);

  useEffect(() => {
    navigationState.setFilters(filterStatePath, {
      activeFilterChoice,
      activeFrom,
      activeTo,
      activeType,
      page,
      pageSize,
    });
  }, [activeFilterChoice, activeFrom, activeTo, activeType, page, pageSize, filterStatePath]);

  useEffect(() => {
    const savedScroll = navigationState.getScroll(pathname);
    if (typeof savedScroll === "number" && savedScroll > 0) {
      requestAnimationFrame(() => window.scrollTo({ top: savedScroll }));
    }
    return () => {
      navigationState.setScroll(pathname, window.scrollY);
    };
  }, [pathname]);

  const loadTransactions = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const range =
        activeFilterChoice === "1m"
          ? { from: subtractDays(30), to: currentDateInput() }
          : activeFilterChoice === "3m"
            ? { from: subtractDays(90), to: currentDateInput() }
            : activeFilterChoice === "custom" && activeFrom && activeTo
              ? { from: activeFrom, to: activeTo }
              : null;

      const queryParams = [
        `page=${page}`,
        `size=${pageSize}`,
        range?.from ? `from=${range.from}` : "",
        range?.to ? `to=${range.to}` : "",
        activeType ? `type=${activeType}` : "",
      ]
        .filter(Boolean)
        .join("&");

      const res = await request<
        | PageResponse<ServerTransaction>
        | ApiListResponse<ServerTransaction>
        | ServerTransaction[]
        | { data?: ServerTransaction[] }
      >(`/transactions?${queryParams}`);
      const items = (Array.isArray(res) ? res : (res as any).items || (res as any).data || []) as ServerTransaction[];
      const totalCount = (res as any).total ?? items.length;
      setTransactions(items.map((tx) => ({ ...tx, txnDate: tx.txnDate || (tx as any).occurredAt })));
      setTotal(totalCount);
    } catch (err: any) {
      setError(err?.message || t("transactions.errors.loadTransactions"));
    } finally {
      setLoading(false);
    }
  }, [activeFilterChoice, activeFrom, activeTo, activeType, page, pageSize, request, t]);

  useEffect(() => {
    (async () => {
      await loadRefs();
      await loadTransactions();
    })();
  }, [loadRefs, loadTransactions]);

  const accountCurrency = (id?: string) => accounts.find((a) => a.id === id)?.currency || "";

  const openEdit = (txn: Transaction) => {
    setEditing(txn);
    setForm({
      type: txn.type,
      accountId: txn.accountId || "",
      toAccountId: txn.toAccountId || "",
      categoryId: txn.categoryId || "",
      amount: String(txn.amount ?? ""),
      currency: accountCurrency(txn.accountId) || txn.currency || "",
      occurredAt: toInputDate(txn.txnDate),
      note: txn.note || "",
    });
    setError(null);
    setShowModal(true);
  };

  const closeModal = () => {
    setShowModal(false);
    setEditing(null);
  };

  const handleSubmit = async (e: FormEvent) => {
    e.preventDefault();
    setSubmitting(true);
    setError(null);
    try {
      const derivedCurrency = accountCurrency(form.accountId);
      if (!derivedCurrency) {
        setError(t("transactions.errors.accountCurrencyMissing"));
        setSubmitting(false);
        return;
      }

      const amount = Number(form.amount || 0);

      if (!form.accountId) {
        setError(t("transactions.errors.accountRequired"));
        setSubmitting(false);
        return;
      }
      if (form.type === "transfer" && !form.toAccountId) {
        setError(t("transactions.errors.toAccountRequired"));
        setSubmitting(false);
        return;
      }
      if (form.type !== "transfer" && !form.categoryId) {
        setError(t("transactions.errors.categoryRequired"));
        setSubmitting(false);
        return;
      }
      if (amount <= 0) {
        setError(t("transactions.errors.amountInvalid"));
        setSubmitting(false);
        return;
      }

      if (form.type === "transfer") {
        await request(editing ? `/transactions/${editing.transactionId}` : "/transactions", {
          method: editing ? "PATCH" : "POST",
          body: JSON.stringify({
            commandKey: generateCommandKey(editing ? "update" : "transfer"),
            type: "transfer",
            accountId: form.accountId,
            toAccountId: form.toAccountId || null,
            categoryId: null,
            amount,
            txnDate: form.occurredAt || null,
            note: form.note || null,
          }),
        });
      } else {
        const body = {
          commandKey: generateCommandKey(editing ? "update" : "record"),
          type: form.type,
          accountId: form.accountId,
          toAccountId: null,
          categoryId: form.categoryId || null,
          amount,
          currency: derivedCurrency.trim().toUpperCase(),
          txnDate: form.occurredAt || null,
          note: form.note || null,
        };
        if (editing) {
          await request(`/transactions/${editing.transactionId}`, {
            method: "PATCH",
            body: JSON.stringify(body),
          });
        } else {
          await request("/transactions", { method: "POST", body: JSON.stringify(body) });
        }
      }
      await loadTransactions();
      closeModal();
      notification.success(editing ? t("transactions.updated") : t("transactions.created"));
    } catch (err: any) {
      setError(err?.message || t("transactions.errors.saveFailed"));
    } finally {
      setSubmitting(false);
    }
  };

  const confirmDelete = async () => {
    const deletingTxn = pendingDeleteTxn;
    if (!deletingTxn) return;
    setPendingDeleteTxn(null);
    setError(null);
    try {
      await request(`/transactions/${deletingTxn.transactionId}/delete`, {
        method: "POST",
        body: JSON.stringify({ commandKey: generateCommandKey("delete") }),
      });
      setTransactions((prev) => prev.filter((txn) => txn.transactionId !== deletingTxn.transactionId));
      notification.success(t("transactions.deleted"));
    } catch (err: any) {
      setError(err?.message || t("transactions.errors.deleteFailed"));
    }
  };

  const accountName = (id?: string) => accounts.find((a) => a.id === id)?.name || id || "—";
  const categoryName = (id?: string) => categories.find((c) => c.id === id)?.name || id || "—";

  const typeOptions: TransactionType[] = ["expense", "income", "transfer"];
  const filteredTransactions = useMemo(() => {
    const q = historyQuery.trim().toLowerCase();
    if (!q) return transactions;
    return transactions.filter((txn) => {
      const haystack = [
        txn.note || "",
        accountName(txn.accountId),
        txn.type === "transfer" ? accountName(txn.toAccountId) : categoryName(txn.categoryId),
        txn.currency || "",
        String(txn.amount ?? ""),
      ]
        .join(" ")
        .toLowerCase();
      return haystack.includes(q);
    });
  }, [transactions, historyQuery]);

  const groupedTransactions = useMemo(() => {
    const grouped = new Map<string, Transaction[]>();
    for (const txn of filteredTransactions) {
      const key = txn.txnDate || "unknown";
      if (!grouped.has(key)) grouped.set(key, []);
      grouped.get(key)!.push(txn);
    }
    return Array.from(grouped.entries()).sort((a, b) => {
      if (a[0] === "unknown") return 1;
      if (b[0] === "unknown") return -1;
      return b[0].localeCompare(a[0]);
    });
  }, [filteredTransactions]);

  const dateGroupLabel = (dateValue: string) => {
    if (dateValue === "unknown") return t("transactions.list.noDate");
    const value = new Date(dateValue);
    if (Number.isNaN(value.getTime())) return dateValue;
    const today = new Date();
    const todayKey = currentDateInputFromDate(today);
    const yesterday = new Date();
    yesterday.setDate(today.getDate() - 1);
    const yesterdayKey = currentDateInputFromDate(yesterday);
    if (dateValue === todayKey) return t("transactions.list.today");
    if (dateValue === yesterdayKey) return t("transactions.list.yesterday");
    return value.toLocaleDateString("vi-VN", {
      weekday: "long",
      day: "2-digit",
      month: "2-digit",
      year: "numeric",
    });
  };

  const summaryIncome = useMemo(
    () => filteredTransactions.filter((txn) => txn.type === "income").reduce((sum, txn) => sum + (txn.amount ?? 0), 0),
    [filteredTransactions],
  );

  const summaryExpense = useMemo(
    () => filteredTransactions.filter((txn) => txn.type === "expense").reduce((sum, txn) => sum + (txn.amount ?? 0), 0),
    [filteredTransactions],
  );

  const totalPages = Math.max(1, Math.ceil(total / pageSize));

  const handleSearchSubmit = () => {
    setHistoryQuery(historyInput.trim());
    setPage(0);
  };

  const clearSearch = () => {
    setHistoryInput("");
    setHistoryQuery("");
    setPage(0);
  };

  const resetAdvancedFilters = () => {
    setActiveFilterChoice("all");
    setActiveFrom("");
    setActiveTo("");
    setActiveType("");
    setPage(0);
  };

  const activeFilterCount = [
    activeFilterChoice !== "all" || Boolean(activeFrom) || Boolean(activeTo),
    Boolean(activeType),
  ].filter(Boolean).length;

  return (
    <ProtectedShell title={t("transactions.title")} hideContentHeader>
      <div className="mx-auto w-full max-w-6xl">
        <PageHeader
          variant="plain"
          title={t("transactions.pageTitle")}
          actions={
              <button
                type="button"
                onClick={() => router.push("/transactions/new")}
                className="inline-flex h-10 items-center gap-2 rounded-[12px] bg-[linear-gradient(135deg,var(--color-primary-800)_0%,var(--color-primary-500)_100%)] px-4 text-[14px] font-semibold text-white shadow-[var(--shadow-button-primary)] transition hover:brightness-[0.98]"
              >
                <Plus className="h-4 w-4" />
                {t("transactions.buttons.add")}
              </button>
          }
          controls={
            <div className="flex flex-col gap-2 sm:flex-row sm:items-center">
            <div className="relative min-w-[160px] flex-1">
              <Search className="pointer-events-none absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-[var(--color-text-muted)]" />
              <input
                value={historyInput}
                onChange={(e) => {
                  setHistoryInput(e.target.value);
                  if (e.target.value === "") {
                    setHistoryQuery("");
                    setPage(0);
                  }
                }}
                onKeyDown={(e) => {
                  if (e.key === "Enter") {
                    e.preventDefault();
                    handleSearchSubmit();
                  }
                }}
                placeholder={t("transactions.search.placeholder")}
                className="h-10 w-full rounded-[12px] border border-[var(--color-border-default)] bg-[var(--color-bg-subtle)] pl-9 pr-3 text-[14px] text-[var(--color-text-strong)] outline-none transition placeholder:text-[var(--color-text-muted)] focus:border-[var(--color-primary-400)] focus:ring-4 focus:ring-[var(--focus-ring)]"
              />
            </div>
            <button
              type="button"
              onClick={() => setShowFilterModal(true)}
              className="inline-flex h-10 shrink-0 items-center justify-center gap-2 rounded-[12px] border border-[var(--color-border-default)] bg-white px-3.5 text-[14px] font-semibold text-[var(--color-text-base)] transition hover:border-[var(--color-border-strong)] hover:bg-[var(--color-surface-muted)]"
            >
              <SlidersHorizontal className="h-4 w-4" />
              {t("transactions.buttons.filter")}
              {activeFilterCount > 0 ? (
                <span className="inline-flex h-5 min-w-5 items-center justify-center rounded-full bg-[var(--color-primary-600)] px-1.5 text-[11px] font-bold leading-none text-white">
                  {activeFilterCount}
                </span>
              ) : null}
            </button>
            </div>
          }
        />

        <div className="flex flex-wrap items-center gap-x-8 gap-y-2 px-1 py-3 md:px-2">
          <span className="text-[13px] font-medium text-[var(--color-text-muted)]">
            {filteredTransactions.length} {t("transactions.list.countSuffix")}
          </span>
          {summaryIncome > 0 && (
            <span className="text-[14px] font-bold text-[var(--color-success-600)]">
              +{formatAmount(summaryIncome)}đ
            </span>
          )}
          {summaryExpense > 0 && (
            <span className="text-[14px] font-bold text-[var(--color-error-700)]">
              -{formatAmount(summaryExpense)}đ
            </span>
          )}
          {(activeFilterChoice !== "all" || activeFrom || activeTo || activeType) && (
            <button
              type="button"
              onClick={resetAdvancedFilters}
              className="text-[12px] font-semibold text-[var(--color-text-muted)] transition hover:text-[var(--color-text-base)]"
            >
              {t("transactions.filters.reset")}
            </button>
          )}
        </div>
      </div>

      {error ? (
        <ErrorState className="mx-auto mt-4 w-full max-w-6xl" title={error} />
      ) : null}

      {loading && filteredTransactions.length === 0 ? (
        <LoadingState label={t("common.loading")} className="mx-auto mt-4 w-full max-w-6xl" />
      ) : null}

      {!loading && filteredTransactions.length === 0 ? (
        <EmptyState
          className="mx-auto mt-4 w-full max-w-6xl"
          title={t("transactions.empty.noMatches")}
          description={t("transactions.empty.noMatchesDesc")}
        />
      ) : null}

      {filteredTransactions.length > 0 ? (
        <div className="mx-auto mt-4 w-full max-w-6xl overflow-hidden rounded-[18px] border border-[var(--color-border-subtle)] bg-[var(--color-surface-default)] shadow-[var(--shadow-soft)]">
          {groupedTransactions.map(([dateKey, items], groupIndex) => (
            <section key={dateKey}>
              <div
                className={`flex items-center justify-between px-4 pb-2 pt-4 md:px-6 ${groupIndex > 0 ? "border-t border-[var(--color-border-subtle)]" : ""}`}
              >
                <p className="label-lg text-[var(--color-text-muted)]">{dateGroupLabel(dateKey)}</p>
                <div className="flex items-center gap-3 text-[13px] font-bold">
                  {items.some((txn) => txn.type === "income") ? (
                    <span className="text-[var(--color-success-600)]">
                      +
                      {formatAmount(
                        items.filter((txn) => txn.type === "income").reduce((sum, txn) => sum + (txn.amount ?? 0), 0),
                      )}
                    </span>
                  ) : null}
                  {items.some((txn) => txn.type === "expense") ? (
                    <span className="text-[var(--color-error-700)]">
                      -
                      {formatAmount(
                        items.filter((txn) => txn.type === "expense").reduce((sum, txn) => sum + (txn.amount ?? 0), 0),
                      )}
                    </span>
                  ) : null}
                </div>
              </div>

              <div>
                {items.map((txn) => {
                  const title =
                    txn.note?.trim() ||
                    (txn.type === "transfer"
                      ? `${accountName(txn.accountId)} → ${accountName(txn.toAccountId)}`
                      : categoryName(txn.categoryId));
                  const subtitle =
                    txn.type === "transfer"
                      ? `${t("transactions.types.transfer")} · ${accountName(txn.accountId)} → ${accountName(txn.toAccountId)}`
                      : `${categoryName(txn.categoryId)} · ${accountName(txn.accountId)}`;
                  const amountPrefix = txn.type === "income" ? "+" : txn.type === "transfer" ? "" : "-";
                  const TypeIcon = getTransactionTypeIcon(txn.type);
                  return (
                    <TransactionRow
                      key={txn.transactionId}
                      tone={txn.type}
                      leading={<TypeIcon className="h-5 w-5" strokeWidth={2.25} />}
                      title={title}
                      subtitle={subtitle}
                      amount={`${amountPrefix}${formatAmount(txn.amount)}đ`}
                      amountMeta={txn.txnDate ? new Date(txn.txnDate).toLocaleDateString("vi-VN") : "—"}
                      ariaLabel={`Mở giao dịch ${title}`}
                      onActivate={() => openEdit(txn)}
                      className="border-b border-[var(--color-border-subtle)] px-4 last:border-b-0 md:px-6"
                      actions={
                        <button
                          type="button"
                          onClick={() => setPendingDeleteTxn(txn)}
                          className="inline-flex h-9 w-9 items-center justify-center rounded-[10px] text-[var(--color-text-muted)] transition hover:bg-[var(--color-surface-muted)] hover:text-[var(--color-error-700)]"
                          aria-label={t("transactions.buttons.delete")}
                        >
                          <Trash2 className="h-4 w-4" />
                        </button>
                      }
                    />
                  );
                })}
              </div>
            </section>
          ))}
        </div>
      ) : null}

      {total > 0 ? (
        <div className="mx-auto mt-5 flex w-full max-w-6xl items-center justify-center gap-3 rounded-[16px] border border-[var(--color-border-subtle)] bg-[var(--color-surface-default)] px-4 py-3">
          <button
            type="button"
            onClick={() => setPage((p) => Math.max(0, p - 1))}
            disabled={page === 0 || loading}
            aria-label={t("transactions.pagination.prev")}
            className="inline-flex h-9 w-9 items-center justify-center rounded-[10px] border border-[var(--color-border-default)] bg-white text-[var(--color-text-base)] transition hover:border-[var(--color-border-strong)] hover:bg-[var(--color-surface-muted)] disabled:cursor-not-allowed disabled:opacity-40"
          >
            <ChevronLeft className="h-4 w-4" />
          </button>
          <span className="body-md min-w-[60px] text-center text-[var(--color-text-muted)]">
            {page + 1} / {totalPages}
          </span>
          <button
            type="button"
            onClick={() => {
              const maxPage = Math.max(0, Math.ceil(total / pageSize) - 1);
              setPage((p) => Math.min(maxPage, p + 1));
            }}
            disabled={loading || (page + 1) * pageSize >= total}
            aria-label={t("transactions.pagination.next")}
            className="inline-flex h-9 w-9 items-center justify-center rounded-[10px] border border-[var(--color-border-default)] bg-white text-[var(--color-text-base)] transition hover:border-[var(--color-border-strong)] hover:bg-[var(--color-surface-muted)] disabled:cursor-not-allowed disabled:opacity-40"
          >
            <ChevronRight className="h-4 w-4" />
          </button>
        </div>
      ) : null}

      <Transition show={!!pendingDeleteTxn} as={Fragment}>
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
            <div className="fixed inset-0 bg-slate-900/40" aria-hidden="true" />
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
              <Dialog.Panel className="w-full max-w-md rounded-2xl border border-slate-200 bg-white p-6 shadow-xl">
                <Dialog.Title className="text-lg font-bold text-slate-900">
                  {t("transactions.confirm.deleteTitle")}
                </Dialog.Title>
                <Dialog.Description className="mt-2 text-sm text-slate-600">
                  {t("transactions.confirm.deleteDescription")}
                </Dialog.Description>
                <div className="mt-5 flex justify-end gap-3">
                  <button
                    type="button"
                    onClick={() => setPendingDeleteTxn(null)}
                    className="rounded-lg border border-slate-200 px-4 py-2 text-sm font-semibold text-slate-700 hover:bg-slate-50"
                  >
                    {t("common.cancel")}
                  </button>
                  <button
                    type="button"
                    onClick={confirmDelete}
                    className="rounded-lg bg-rose-600 px-4 py-2 text-sm font-semibold text-white hover:bg-rose-700"
                  >
                    {t("transactions.confirm.deleteAction")}
                  </button>
                </div>
              </Dialog.Panel>
            </Transition.Child>
          </div>
        </Dialog>
      </Transition>

      <Transition show={showFilterModal} as={Fragment}>
        <Dialog onClose={() => setShowFilterModal(false)} className="relative z-50">
          <Transition.Child
            as={Fragment}
            enter="transition-opacity ease-out duration-200"
            enterFrom="opacity-0"
            enterTo="opacity-100"
            leave="transition-opacity ease-in duration-150"
            leaveFrom="opacity-100"
            leaveTo="opacity-0"
          >
            <div className="fixed inset-0 bg-slate-900/40" aria-hidden="true" />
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
                <Dialog.Panel className="w-full max-w-lg rounded-2xl border border-[var(--color-border-default)] bg-white p-6 shadow-xl">
                  <Dialog.Title className="text-lg font-bold text-[var(--color-text-strong)]">
                    Lọc giao dịch
                  </Dialog.Title>
                  <Dialog.Description className="text-sm text-[var(--color-text-muted)]">
                    Chọn khoảng thời gian và loại giao dịch. Để trống để xem toàn bộ.
                  </Dialog.Description>

                  <div className="mt-4">
                    <TransactionsFilter
                      initialChoice={activeFilterChoice}
                      initialFrom={activeFrom}
                      initialTo={activeTo}
                      initialType={activeType}
                      onApply={({ choice, from, to, type }) => {
                        setActiveFilterChoice(choice);
                        setActiveFrom(from);
                        setActiveTo(to);
                        setActiveType(type);
                        setPage(0);
                        setShowFilterModal(false);
                      }}
                    />
                  </div>
                </Dialog.Panel>
              </Transition.Child>
            </div>
          </div>
        </Dialog>
      </Transition>

      <Transition show={showModal} as={Fragment}>
        <Dialog onClose={closeModal} className="relative z-50">
          <Transition.Child
            as={Fragment}
            enter="transition-opacity ease-out duration-200"
            enterFrom="opacity-0"
            enterTo="opacity-100"
            leave="transition-opacity ease-in duration-150"
            leaveFrom="opacity-100"
            leaveTo="opacity-0"
          >
            <div className="fixed inset-0 bg-slate-900/40" aria-hidden="true" />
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
                <Dialog.Panel className="w-full max-w-3xl rounded-2xl border border-slate-200 bg-white p-6 shadow-xl">
                  <Dialog.Title className="text-xl font-bold text-slate-900">
                    {editing ? t("transactions.editTitle") : t("transactions.new")}
                  </Dialog.Title>
                  <Dialog.Description className="text-sm text-slate-600">
                    {editing ? t("transactions.editDescription") : t("transactions.createDescription")}
                  </Dialog.Description>

                  <form className="mt-4 grid gap-4 md:grid-cols-2" onSubmit={handleSubmit}>
                    <label className="flex flex-col gap-2">
                      <span className="text-sm font-semibold text-slate-700">{t("transactions.modal.type")}</span>
                      <select
                        value={form.type}
                        onChange={(e) => {
                          const nextType = e.target.value as TransactionType;
                          const firstMatch = categories.find((c) =>
                            nextType === "income" ? c.type === "income" : c.type === "expense",
                          );
                          setForm((f) => ({
                            ...f,
                            type: nextType,
                            categoryId: nextType === "transfer" ? "" : firstMatch?.id || "",
                          }));
                        }}
                        className="rounded-lg border border-slate-200 px-3 py-2 text-slate-900 shadow-sm outline-none focus:border-blue-500 focus:ring-2 focus:ring-blue-100"
                      >
                        {typeOptions.map((t) => (
                          <option key={t} value={t}>
                            {t}
                          </option>
                        ))}
                      </select>
                    </label>

                    <label className="flex flex-col gap-2">
                      <span className="text-sm font-semibold text-slate-700">{t("transactions.modal.account")}</span>
                      <select
                        value={form.accountId}
                        onChange={(e) => {
                          const nextAccountId = e.target.value;
                          setForm((f) => ({
                            ...f,
                            accountId: nextAccountId,
                            currency: accountCurrency(nextAccountId) || "",
                            // reset destination if same as source
                            toAccountId: f.toAccountId === nextAccountId ? "" : f.toAccountId,
                          }));
                        }}
                        className="rounded-lg border border-slate-200 px-3 py-2 text-slate-900 shadow-sm outline-none focus:border-blue-500 focus:ring-2 focus:ring-blue-100"
                        required
                      >
                        <option value="">Select account</option>
                        {accounts.map((a) => (
                          <option key={a.id} value={a.id}>
                            {a.name}
                          </option>
                        ))}
                      </select>
                    </label>

                    {form.type === "transfer" && (
                      <label className="flex flex-col gap-2">
                        <span className="text-sm font-semibold text-slate-700">
                          {t("transactions.modal.toAccount")}
                        </span>
                        <select
                          value={form.toAccountId}
                          onChange={(e) => setForm((f) => ({ ...f, toAccountId: e.target.value }))}
                          className="rounded-lg border border-slate-200 px-3 py-2 text-slate-900 shadow-sm outline-none focus:border-blue-500 focus:ring-2 focus:ring-blue-100"
                        >
                          <option value="">{t("transactions.modal.toAccountPlaceholder")}</option>
                          {accounts
                            .filter((a) => a.id !== form.accountId)
                            .map((a) => (
                              <option key={a.id} value={a.id}>
                                {a.name}
                              </option>
                            ))}
                        </select>
                      </label>
                    )}

                    {form.type !== "transfer" && (
                      <label className="flex flex-col gap-2">
                        <span className="text-sm font-semibold text-slate-700">{t("transactions.modal.category")}</span>
                        <select
                          value={form.categoryId}
                          onChange={(e) => setForm((f) => ({ ...f, categoryId: e.target.value }))}
                          className="rounded-lg border border-slate-200 px-3 py-2 text-slate-900 shadow-sm outline-none focus:border-blue-500 focus:ring-2 focus:ring-blue-100"
                        >
                          <option value="">{t("transactions.modal.categoryPlaceholder")}</option>
                          {categories
                            .filter((c) => (form.type === "income" ? c.type === "income" : c.type === "expense"))
                            .map((c) => (
                              <option key={c.id} value={c.id}>
                                {c.name}
                              </option>
                            ))}
                        </select>
                      </label>
                    )}

                    <label className="flex flex-col gap-2">
                      <span className="text-sm font-semibold text-slate-700">{t("transactions.modal.amount")}</span>
                      <input
                        type="number"
                        step="0.01"
                        value={form.amount}
                        onChange={(e) => setForm((f) => ({ ...f, amount: e.target.value }))}
                        required
                        className="rounded-lg border border-slate-200 px-3 py-2 text-slate-900 shadow-sm outline-none focus:border-blue-500 focus:ring-2 focus:ring-blue-100"
                      />
                    </label>

                    <label className="flex flex-col gap-2">
                      <span className="text-sm font-semibold text-slate-700">{t("transactions.currency")}</span>
                      <div className="rounded-lg border border-slate-200 bg-slate-50 px-3 py-2 text-slate-900 shadow-sm">
                        {accountCurrency(form.accountId) || "—"}
                      </div>
                    </label>

                    <label className="flex flex-col gap-2">
                      <span className="text-sm font-semibold text-slate-700">{t("transactions.modal.date")}</span>
                      <input
                        type="date"
                        value={form.occurredAt}
                        onChange={(e) => setForm((f) => ({ ...f, occurredAt: e.target.value }))}
                        required
                        className="rounded-lg border border-slate-200 px-3 py-2 text-slate-900 shadow-sm outline-none focus:border-blue-500 focus:ring-2 focus:ring-blue-100"
                      />
                    </label>

                    <label className="flex flex-col gap-2 md:col-span-2">
                      <span className="text-sm font-semibold text-slate-700">{t("transactions.modal.note")}</span>
                      <textarea
                        value={form.note}
                        onChange={(e) => setForm((f) => ({ ...f, note: e.target.value }))}
                        rows={3}
                        className="rounded-lg border border-slate-200 px-3 py-2 text-slate-900 shadow-sm outline-none focus:border-blue-500 focus:ring-2 focus:ring-blue-100"
                      />
                    </label>

                    {error && (
                      <div className="md:col-span-2 rounded-lg border border-rose-200 bg-rose-50 px-3 py-2 text-sm text-rose-700">
                        {error}
                      </div>
                    )}

                    <div className="md:col-span-2 flex justify-end gap-3">
                      <button
                        type="button"
                        className="rounded-lg border border-slate-200 px-4 py-2 text-sm font-semibold text-slate-700 hover:bg-slate-50"
                        onClick={closeModal}
                      >
                        {t("common.cancel")}
                      </button>
                      <button
                        type="submit"
                        disabled={submitting}
                        className="rounded-lg bg-blue-600 px-4 py-2 text-sm font-semibold text-white shadow-sm transition hover:bg-blue-700 focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-blue-500 disabled:cursor-not-allowed disabled:opacity-70"
                      >
                        {submitting
                          ? editing
                            ? t("transactions.buttons.saving")
                            : t("transactions.buttons.creating")
                          : editing
                            ? t("transactions.buttons.save")
                            : t("transactions.buttons.create")}
                      </button>
                    </div>
                  </form>
                </Dialog.Panel>
              </Transition.Child>
            </div>
          </div>
        </Dialog>
      </Transition>
    </ProtectedShell>
  );
}
