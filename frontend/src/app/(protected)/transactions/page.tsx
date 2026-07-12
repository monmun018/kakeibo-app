"use client";

import { extractErrorMessage, localizedFetch } from "../../../lib/api-error";

import { Dialog, Transition } from "@headlessui/react";
import { ChangeEvent, Fragment, FormEvent, useCallback, useEffect, useMemo, useState } from "react";
import { usePathname, useRouter } from "next/navigation";
import { ChevronLeft, ChevronRight, Plus, Search, SlidersHorizontal, Trash2 } from "lucide-react";
import { ProtectedShell } from "../../../components/protected-shell";
import { useI18n } from "../../../components/i18n-provider";
import { useNotification } from "../../../components/notification-provider";
import { TransactionsFilter } from "../../../components/transactions-filter";
import { getAccessToken } from "../../../lib/auth-client";
import { navigationState } from "../../../lib/navigation-state";
import { formatNumberAmount } from "../../../lib/money-format";
import { getTransactionTypeIcon } from "../../../lib/transaction-type-icon";
import { Button } from "../../../components/button";
import { EmptyState, LoadingState } from "../../../components/ui/empty-state";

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

type ImportItem = {
  id: string;
  txnDate?: string;
  description?: string;
  amountSigned?: number;
  currency?: string;
  type?: string;
  runningBalance?: number;
  rawLine?: string;
};
type ImportWarning = { code?: string; message?: string; rowIndex?: number; rawLine?: string };
type ImportPreview = {
  previewId: string;
  parserVersion: string;
  metadata?: {
    accountLast4?: string;
    currency?: string;
    periodFrom?: string;
    periodTo?: string;
    rawTitle?: string;
  };
  stats?: {
    pageCount: number;
    rawLines: number;
    bodyLines: number;
    parsedRows: number;
    warningsCount: number;
  };
  items: ImportItem[];
  warnings: ImportWarning[];
};
type ImportCommitResponse = {
  created: number;
  skipped: number;
  warnings: number;
  skippedReasons: { rowId: string; reason: string }[];
};

const DEFAULT_API_BASE_URL = process.env.NEXT_PUBLIC_API_BASE_URL ?? "/api";
const API_BASE_URL = sanitizeBaseUrl(DEFAULT_API_BASE_URL);

function sanitizeBaseUrl(url: string) {
  return url.trim().replace(/\/+$/, "");
}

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
  const [showImportModal, setShowImportModal] = useState(false);
  const [importFile, setImportFile] = useState<File | null>(null);
  const [importAccountId, setImportAccountId] = useState("");
  const [defaultCategoryId, setDefaultCategoryId] = useState("");
  const [profileHint, setProfileHint] = useState("AUTO");
  const [dedupeStrategy, setDedupeStrategy] = useState("SKIP");
  const [noteTemplate, setNoteTemplate] = useState("{description}");
  const [importPreview, setImportPreview] = useState<ImportPreview | null>(null);
  const [selectedImportRows, setSelectedImportRows] = useState<Set<string>>(new Set());
  const [loadingPreview, setLoadingPreview] = useState(false);
  const [committingImport, setCommittingImport] = useState(false);
  const [importError, setImportError] = useState<string | null>(null);
  const [showWarningsPanel, setShowWarningsPanel] = useState(false);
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

  const token = useMemo(() => (getAccessToken()), []);
  const { t } = useI18n();
  const notification = useNotification();

  const request = useCallback(
    async <T,>(path: string, options?: RequestInit): Promise<T> => {
      const endpoint = API_BASE_URL;
      const headers = new Headers(options?.headers || {});
      if (token) {
        headers.set("Authorization", `Bearer ${token}`);
      }
      if (!(options?.body instanceof FormData) && !headers.has("Content-Type")) {
        headers.set("Content-Type", "application/json");
      }
      const res = await localizedFetch(t, `${endpoint}${path}`, { ...options, headers });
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
    [t, token],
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
    if (accounts.length > 0 && !importAccountId) {
      setImportAccountId(accounts[0].id);
    }
  }, [accounts, importAccountId]);

  useEffect(() => {
    if (importPreview) {
      setSelectedImportRows(new Set(importPreview.items.map((item) => item.id)));
    }
  }, [importPreview]);

  useEffect(() => {
    if (typeof window === "undefined") return;
    const params = new URLSearchParams(window.location.search);
    if (params.get("import") !== "1") return;
    setShowImportModal(true);
    router.replace("/transactions", { scroll: false });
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

  const closeImport = () => {
    setShowImportModal(false);
    setImportPreview(null);
    setSelectedImportRows(new Set());
  };

  const onImportFileChange = (e: ChangeEvent<HTMLInputElement>) => {
    const nextFile = e.target.files?.[0] ?? null;
    setImportFile(nextFile);
    setImportPreview(null);
    setImportError(null);
  };

  const handleImportPreview = async () => {
    if (!importFile) {
      setImportError("Hãy chọn file PDF trước.");
      return;
    }
    if (!importAccountId) {
      setImportError("Hãy chọn tài khoản đích.");
      return;
    }
    setLoadingPreview(true);
    setImportError(null);
    try {
      const formData = new FormData();
      formData.append("file", importFile);
      formData.append("profileHint", profileHint);
      const account = accounts.find((a) => a.id === importAccountId);
      if (account?.currency) {
        formData.append("defaultCurrency", account.currency);
      }
      const res = await request<ImportPreview>("/transactions/import/pdf/preview", {
        method: "POST",
        body: formData,
      });
      setImportPreview(res);
      notification.success("Đã phân tích xong, kiểm tra và chọn dòng cần nhập.");
    } catch (err: any) {
      setImportError(err?.message || "Không phân tích được PDF.");
    } finally {
      setLoadingPreview(false);
    }
  };

  const toggleImportRow = (id: string) => {
    const next = new Set(selectedImportRows);
    if (next.has(id)) next.delete(id);
    else next.add(id);
    setSelectedImportRows(next);
  };

  const toggleAllImport = () => {
    if (!importPreview) return;
    if (selectedImportRows.size === importPreview.items.length) {
      setSelectedImportRows(new Set());
    } else {
      setSelectedImportRows(new Set(importPreview.items.map((item) => item.id)));
    }
  };

  const handleImportCommit = async () => {
    if (!importPreview) {
      setImportError("Hãy tạo preview trước.");
      return;
    }
    if (!importAccountId) {
      setImportError("Hãy chọn tài khoản đích.");
      return;
    }
    setCommittingImport(true);
    setImportError(null);
    try {
      const payload = {
        previewId: importPreview.previewId,
        accountId: importAccountId,
        categoryId: defaultCategoryId || null,
        noteTemplate,
        dedupeStrategy,
        selectedRowIds: Array.from(selectedImportRows),
      };
      const res = await request<ImportCommitResponse>("/transactions/import/pdf/commit", {
        method: "POST",
        body: JSON.stringify(payload),
      });
      notification.success(`Đã nhập ${res.created} dòng, bỏ qua ${res.skipped}.`);
      await loadTransactions();
    } catch (err: any) {
      setImportError(err?.message || "Không thể import.");
    } finally {
      setCommittingImport(false);
    }
  };

  const accountName = (id?: string) => accounts.find((a) => a.id === id)?.name || id || "—";
  const categoryName = (id?: string) => categories.find((c) => c.id === id)?.name || id || "—";

  const typeOptions: TransactionType[] = ["expense", "income", "transfer"];
  const importGridCols = showWarningsPanel ? "lg:grid-cols-4" : "lg:grid-cols-3";
  const importRowCount = importPreview?.items.length ?? 0;
  const importSelectedCount = selectedImportRows.size;
  const allImportRowsSelected = importRowCount > 0 && importSelectedCount === importRowCount;
  const someImportRowsSelected = importSelectedCount > 0 && importSelectedCount < importRowCount;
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
        <div className="border-b border-[var(--color-border-subtle)] px-1 py-4 md:px-2">
          <div className="flex flex-col gap-3 md:flex-row md:items-center md:justify-between">
            <h1 className="text-[18px] font-extrabold tracking-[var(--tracking-medium)] text-[var(--color-text-strong)] md:text-[20px]">
              {t("transactions.pageTitle")}
            </h1>
            <div className="flex items-center gap-2 self-start md:self-auto">
              <button
                type="button"
                onClick={() => router.push("/transactions/new")}
                className="inline-flex h-10 items-center gap-2 rounded-[12px] bg-[linear-gradient(135deg,var(--color-primary-800)_0%,var(--color-primary-500)_100%)] px-4 text-[14px] font-semibold text-white shadow-[var(--shadow-button-primary)] transition hover:brightness-[0.98]"
              >
                <Plus className="h-4 w-4" />
                {t("transactions.buttons.add")}
              </button>
            </div>
          </div>

          <div className="mt-3 flex flex-col gap-2 sm:flex-row sm:items-center">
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
        </div>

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
        <div className="mx-auto mt-4 w-full max-w-6xl rounded-[16px] border border-[var(--color-error-200)] bg-[var(--color-error-50)] px-4 py-3 text-sm text-[var(--color-error-800)]">
          {error}
        </div>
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
                  const iconTone =
                    txn.type === "income"
                      ? "bg-[var(--color-success-50)] text-[var(--color-success-700)]"
                      : txn.type === "transfer"
                        ? "bg-[var(--color-info-50)] text-[var(--color-info-700)]"
                        : "bg-[var(--color-error-50)] text-[var(--color-error-700)]";
                  const title =
                    txn.note?.trim() ||
                    (txn.type === "transfer"
                      ? `${accountName(txn.accountId)} → ${accountName(txn.toAccountId)}`
                      : categoryName(txn.categoryId));
                  const subtitle =
                    txn.type === "transfer"
                      ? `${t("transactions.types.transfer")} · ${accountName(txn.accountId)} → ${accountName(txn.toAccountId)}`
                      : `${categoryName(txn.categoryId)} · ${accountName(txn.accountId)}`;
                  const amountClass =
                    txn.type === "income"
                      ? "text-[var(--color-success-600)]"
                      : txn.type === "transfer"
                        ? "text-[var(--color-info-700)]"
                        : "text-[var(--color-error-700)]";
                  const amountPrefix = txn.type === "income" ? "+" : txn.type === "transfer" ? "" : "-";
                  const TypeIcon = getTransactionTypeIcon(txn.type);
                  return (
                    <div
                      key={txn.transactionId}
                      className="grid grid-cols-[auto,1fr,auto,auto] items-center gap-4 border-b border-[var(--color-border-subtle)] px-4 py-3 last:border-b-0 hover:bg-[var(--color-surface-muted)] md:px-6"
                    >
                      <button
                        type="button"
                        onClick={() => openEdit(txn)}
                        className={`inline-flex h-12 w-12 items-center justify-center rounded-[14px] ${iconTone}`}
                        aria-label={`Mở giao dịch ${title}`}
                      >
                        <TypeIcon className="h-5 w-5" strokeWidth={2.25} />
                      </button>

                      <button type="button" onClick={() => openEdit(txn)} className="min-w-0 text-left">
                        <p className="truncate text-[15px] font-bold tracking-[var(--tracking-medium)] text-[var(--color-text-strong)]">
                          {title}
                        </p>
                        <p className="mt-1 truncate text-[13px] text-[var(--color-text-muted)]">{subtitle}</p>
                      </button>

                      <button type="button" onClick={() => openEdit(txn)} className="text-right">
                        <p className={`text-[15px] font-extrabold tracking-[var(--tracking-medium)] ${amountClass}`}>
                          {amountPrefix}
                          {formatAmount(txn.amount)}đ
                        </p>
                        <p className="mt-1 text-[12px] text-[var(--color-text-muted)]">
                          {txn.txnDate ? new Date(txn.txnDate).toLocaleDateString("vi-VN") : "—"}
                        </p>
                      </button>

                      <button
                        type="button"
                        onClick={() => setPendingDeleteTxn(txn)}
                        className="inline-flex h-9 w-9 items-center justify-center rounded-[10px] text-[var(--color-text-muted)] transition hover:bg-[var(--color-surface-muted)] hover:text-[var(--color-error-700)]"
                        aria-label={t("transactions.buttons.delete")}
                      >
                        <Trash2 className="h-4 w-4" />
                      </button>
                    </div>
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

      <Transition show={showImportModal} as={Fragment}>
        <Dialog onClose={closeImport} className="relative z-50">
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
                <Dialog.Panel
                  className={`w-full ${
                    showWarningsPanel ? "max-w-7xl" : "max-w-6xl"
                  } rounded-2xl border border-slate-200 bg-white p-6 shadow-xl max-h-[92vh] overflow-hidden`}
                >
                  <Dialog.Title className="text-xl font-bold text-slate-900">Nhập giao dịch từ PDF</Dialog.Title>
                  <Dialog.Description className="text-sm text-slate-600">
                    Tải PDF lịch sử Suica, xem preview và nhập các dòng đã chọn.
                  </Dialog.Description>

                  {importError && (
                    <div className="mt-3 rounded-lg border border-rose-200 bg-rose-50 px-3 py-2 text-sm text-rose-700">
                      {importError}
                    </div>
                  )}

                  <div className={`mt-4 grid grid-cols-1 gap-4 ${importGridCols}`}>
                    <div className="space-y-4 rounded-xl border border-slate-200 bg-slate-50/60 p-4">
                      <div className="rounded-lg border border-dashed border-slate-300 bg-white p-4">
                        <p className="text-sm font-semibold text-slate-700">Tải PDF</p>
                        <p className="text-xs text-slate-500">Tối đa 10MB. Suica balance-history.</p>
                        <label className="mt-3 flex cursor-pointer flex-col items-center justify-center rounded-lg bg-slate-50 px-3 py-4 text-sm font-medium text-blue-600 shadow-sm hover:bg-blue-100">
                          {importFile ? importFile.name : "Chọn file"}
                          <input
                            type="file"
                            accept="application/pdf"
                            className="hidden"
                            onChange={onImportFileChange}
                          />
                        </label>
                      </div>

                      <div>
                        <label className="text-xs font-semibold text-slate-600">Tài khoản đích</label>
                        <select
                          value={importAccountId}
                          onChange={(e) => setImportAccountId(e.target.value)}
                          className="mt-2 w-full rounded-lg border border-slate-200 px-3 py-2 text-sm text-slate-700 focus:border-blue-500 focus:outline-none"
                        >
                          {accounts.map((acct) => (
                            <option key={acct.id} value={acct.id}>
                              {acct.name} ({acct.currency})
                            </option>
                          ))}
                        </select>
                      </div>

                      <div>
                        <label className="text-xs font-semibold text-slate-600">Category mặc định (tùy chọn)</label>
                        <select
                          value={defaultCategoryId}
                          onChange={(e) => setDefaultCategoryId(e.target.value)}
                          className="mt-2 w-full rounded-lg border border-slate-200 px-3 py-2 text-sm text-slate-700 focus:border-blue-500 focus:outline-none"
                        >
                          <option value="">Không chọn</option>
                          {categories.map((cat) => (
                            <option key={cat.id} value={cat.id}>
                              {cat.name} ({cat.type})
                            </option>
                          ))}
                        </select>
                      </div>

                      <div className="grid grid-cols-2 gap-3">
                        <div>
                          <label className="text-xs font-semibold text-slate-600">Hồ sơ parse</label>
                          <select
                            value={profileHint}
                            onChange={(e) => setProfileHint(e.target.value)}
                            className="mt-2 w-full rounded-lg border border-slate-200 px-3 py-2 text-sm text-slate-700 focus:border-blue-500 focus:outline-none"
                          >
                            <option value="AUTO">Tự động</option>
                            <option value="SUICA">Suica</option>
                          </select>
                        </div>
                        <div>
                          <label className="text-xs font-semibold text-slate-600">Xử lý trùng</label>
                          <select
                            value={dedupeStrategy}
                            onChange={(e) => setDedupeStrategy(e.target.value)}
                            className="mt-2 w-full rounded-lg border border-slate-200 px-3 py-2 text-sm text-slate-700 focus:border-blue-500 focus:outline-none"
                          >
                            <option value="SKIP">Bỏ qua dòng trùng</option>
                            <option value="ABORT">Dừng nếu có dòng trùng</option>
                            <option value="ALLOW">Cho phép nhập tất cả</option>
                          </select>
                        </div>
                      </div>

                      <div>
                        <label className="text-xs font-semibold text-slate-600">Mẫu ghi chú</label>
                        <input
                          type="text"
                          value={noteTemplate}
                          onChange={(e) => setNoteTemplate(e.target.value)}
                          className="mt-2 w-full rounded-lg border border-slate-200 px-3 py-2 text-sm text-slate-700 focus:border-blue-500 focus:outline-none"
                          placeholder="{description}"
                        />
                        <p className="mt-1 text-xs text-slate-500">
                          Biến có thể dùng: {"{description}"}, {"{rawLine}"}
                        </p>
                      </div>

                      <div className="flex gap-3">
                        <button
                          type="button"
                          onClick={handleImportPreview}
                          disabled={loadingPreview}
                          className="flex-1 rounded-xl bg-blue-600 px-4 py-2 text-sm font-semibold text-white shadow-sm transition hover:bg-blue-700 disabled:cursor-not-allowed disabled:opacity-60"
                        >
                          {loadingPreview ? "Đang phân tích..." : "Tạo preview"}
                        </button>
                        <button
                          type="button"
                          onClick={handleImportCommit}
                          disabled={!importPreview || committingImport || selectedImportRows.size === 0}
                          className="flex-1 rounded-xl bg-emerald-600 px-4 py-2 text-sm font-semibold text-white shadow-sm transition hover:bg-emerald-700 disabled:cursor-not-allowed disabled:opacity-60"
                        >
                          {committingImport ? "Đang nhập..." : "Nhập các dòng chọn"}
                        </button>
                      </div>
                    </div>

                    <div className="lg:col-span-2">
                      <div className="overflow-hidden rounded-xl border border-slate-200 bg-white shadow-sm">
                        <div className="flex flex-col gap-2 border-b border-slate-200 px-4 py-3 sm:flex-row sm:items-center sm:justify-between">
                          <div>
                            <p className="text-sm font-semibold text-slate-700">Bảng preview</p>
                            <p className="text-xs text-slate-500">Các dòng đã phân tích từ PDF.</p>
                          </div>
                          <div className="flex flex-wrap items-center gap-2 text-xs text-slate-600" aria-live="polite">
                            {importPreview && (
                              <>
                                <span className="rounded-full bg-emerald-50 px-3 py-1 font-semibold text-emerald-700">
                                  Đã chọn {importSelectedCount}/{importRowCount}
                                </span>
                                <span className="rounded-full bg-slate-100 px-3 py-1 font-semibold">
                                  {importPreview.items.length} dòng
                                </span>
                                <span className="rounded-full bg-amber-100 px-3 py-1 font-semibold">
                                  {importPreview.warnings.length} cảnh báo
                                </span>
                                <span className="rounded-full bg-blue-100 px-3 py-1 font-semibold">
                                  v{importPreview.parserVersion}
                                </span>
                                {importPreview.warnings.length > 0 && (
                                  <button
                                    type="button"
                                    onClick={() => setShowWarningsPanel((v) => !v)}
                                    className="rounded-lg border border-slate-200 px-3 py-1 font-semibold hover:bg-slate-50"
                                  >
                                    {showWarningsPanel ? "Ẩn cảnh báo" : "Xem cảnh báo"}
                                  </button>
                                )}
                                {importSelectedCount > 0 && (
                                  <button
                                    type="button"
                                    onClick={toggleAllImport}
                                    className="rounded-lg border border-slate-200 px-3 py-1 font-semibold hover:bg-slate-50"
                                  >
                                    {allImportRowsSelected ? "Bỏ chọn hết" : "Chọn tất cả"}
                                  </button>
                                )}
                              </>
                            )}
                          </div>
                        </div>

                        {!importPreview && !loadingPreview && (
                          <div className="px-4 py-10 text-center text-sm text-slate-500">
                            Chọn file và bấm “Tạo preview” để xem các dòng.
                          </div>
                        )}

                        {loadingPreview && !importPreview && (
                          <div className="max-h-[70vh] overflow-auto">
                            <table className="min-w-[920px] divide-y divide-slate-200 text-sm">
                              <thead className="sticky top-0 z-10 bg-slate-50 text-xs uppercase text-slate-500 shadow-[0_1px_0_rgba(226,232,240,1)]">
                                <tr>
                                  <th className="w-12 px-3 py-3 text-left">Chọn</th>
                                  <th className="w-28 px-3 py-3 text-left">Ngày</th>
                                  <th className="min-w-[280px] px-3 py-3 text-left">Mô tả</th>
                                  <th className="w-32 px-3 py-3 text-right">Số tiền</th>
                                  <th className="w-28 px-3 py-3 text-left">Loại</th>
                                  <th className="w-32 px-3 py-3 text-right">Số dư</th>
                                  <th className="w-32 px-3 py-3 text-left">Cảnh báo</th>
                                </tr>
                              </thead>
                              <tbody className="divide-y divide-slate-200">
                                {Array.from({ length: 6 }).map((_, index) => (
                                  <tr key={index} className="animate-pulse">
                                    <td className="px-3 py-3">
                                      <span className="block h-4 w-4 rounded bg-slate-200" />
                                    </td>
                                    <td className="px-3 py-3">
                                      <span className="block h-4 w-20 rounded bg-slate-200" />
                                    </td>
                                    <td className="px-3 py-3">
                                      <span className="block h-4 w-56 rounded bg-slate-200" />
                                    </td>
                                    <td className="px-3 py-3">
                                      <span className="ml-auto block h-4 w-20 rounded bg-slate-200" />
                                    </td>
                                    <td className="px-3 py-3">
                                      <span className="block h-5 w-16 rounded-full bg-slate-200" />
                                    </td>
                                    <td className="px-3 py-3">
                                      <span className="ml-auto block h-4 w-20 rounded bg-slate-200" />
                                    </td>
                                    <td className="px-3 py-3">
                                      <span className="block h-5 w-16 rounded-full bg-slate-200" />
                                    </td>
                                  </tr>
                                ))}
                              </tbody>
                            </table>
                          </div>
                        )}

                        {importPreview && (
                          <div className="overflow-auto max-h-[70vh]">
                            <table className="min-w-[920px] divide-y divide-slate-200 text-sm">
                              <caption className="sr-only">
                                Bảng preview PDF với {importRowCount} dòng, {importSelectedCount} dòng đang chọn.
                              </caption>
                              <thead className="sticky top-0 z-10 bg-slate-50 text-xs uppercase text-slate-500 shadow-[0_1px_0_rgba(226,232,240,1)]">
                                <tr>
                                  <th className="w-12 px-3 py-3 text-left">
                                    <span className="sr-only">Chọn dòng</span>
                                    <input
                                      aria-label={
                                        allImportRowsSelected ? "Bỏ chọn tất cả dòng import" : "Chọn tất cả dòng import"
                                      }
                                      ref={(node) => {
                                        if (node) node.indeterminate = someImportRowsSelected;
                                      }}
                                      type="checkbox"
                                      checked={allImportRowsSelected}
                                      onChange={toggleAllImport}
                                      className="h-4 w-4 rounded border-slate-300 text-blue-600 focus:ring-blue-500"
                                    />
                                  </th>
                                  <th className="w-28 px-3 py-3 text-left">Ngày</th>
                                  <th className="min-w-[280px] px-3 py-3 text-left">Mô tả</th>
                                  <th className="w-32 px-3 py-3 text-right">Số tiền</th>
                                  <th className="w-28 px-3 py-3 text-left">Loại</th>
                                  <th className="w-32 px-3 py-3 text-right">Số dư</th>
                                  <th className="w-32 px-3 py-3 text-left">Cảnh báo</th>
                                </tr>
                              </thead>
                              <tbody className="divide-y divide-slate-200 text-slate-700">
                                {importPreview.items.map((item) => {
                                  const idx = Number(item.id.replace("row-", ""));
                                  const itemWarnings = importPreview.warnings.filter((w) => w.rowIndex === idx);
                                  const rowSelected = selectedImportRows.has(item.id);
                                  const rowDescription = item.description || item.rawLine || "Không có mô tả";
                                  return (
                                    <tr key={item.id} className={rowSelected ? "bg-blue-50" : "hover:bg-slate-50"}>
                                      <td className="px-3 py-3 align-top">
                                        <input
                                          type="checkbox"
                                          aria-label={`${rowSelected ? "Bỏ chọn" : "Chọn"} dòng ${idx + 1}: ${rowDescription}`}
                                          checked={rowSelected}
                                          onChange={() => toggleImportRow(item.id)}
                                          className="h-4 w-4 rounded border-slate-300 text-blue-600 focus:ring-blue-500"
                                        />
                                      </td>
                                      <td className="whitespace-nowrap px-3 py-3 align-top tabular-nums">
                                        {item.txnDate || "—"}
                                      </td>
                                      <td className="px-3 py-3 align-top">
                                        <p
                                          className="max-w-[360px] truncate font-medium text-slate-800"
                                          title={rowDescription}
                                        >
                                          {rowDescription}
                                        </p>
                                        {item.rawLine && item.description && item.rawLine !== item.description ? (
                                          <p
                                            className="mt-1 max-w-[360px] truncate text-xs text-slate-500"
                                            title={item.rawLine}
                                          >
                                            {item.rawLine}
                                          </p>
                                        ) : null}
                                      </td>
                                      <td className="whitespace-nowrap px-3 py-3 text-right align-top tabular-nums">
                                        <span
                                          className={
                                            item.amountSigned && item.amountSigned < 0
                                              ? "text-rose-600"
                                              : "text-emerald-700"
                                          }
                                        >
                                          {item.currency || ""} {formatAmount(item.amountSigned as number)}
                                        </span>
                                      </td>
                                      <td className="px-3 py-3 align-top">
                                        <span
                                          className={`rounded-full px-2 py-1 text-xs font-semibold ${
                                            item.type === "EXPENSE"
                                              ? "bg-rose-100 text-rose-700"
                                              : "bg-emerald-100 text-emerald-700"
                                          }`}
                                        >
                                          {item.type === "EXPENSE"
                                            ? "Chi"
                                            : item.type === "INCOME"
                                              ? "Thu"
                                              : item.type || "—"}
                                        </span>
                                      </td>
                                      <td className="whitespace-nowrap px-3 py-3 text-right align-top tabular-nums">
                                        {formatAmount(item.runningBalance as number)}
                                      </td>
                                      <td className="px-3 py-3 text-xs text-amber-700 align-top">
                                        {itemWarnings.length > 0 ? (
                                          <span
                                            className="inline-flex rounded-full bg-amber-50 px-2 py-1"
                                            title={itemWarnings.map((w) => `${w.code}: ${w.message}`).join(" | ")}
                                          >
                                            {itemWarnings.map((w) => w.code).join(", ")}
                                          </span>
                                        ) : (
                                          "—"
                                        )}
                                      </td>
                                    </tr>
                                  );
                                })}
                              </tbody>
                            </table>
                          </div>
                        )}
                      </div>
                    </div>

                    {importPreview && importPreview.warnings.length > 0 && showWarningsPanel && (
                      <div className="lg:col-span-1 overflow-hidden rounded-xl border border-amber-200 bg-amber-50 p-4 text-sm text-amber-800 max-h-[70vh]">
                        <p className="font-semibold">Cảnh báo phân tích</p>
                        <div className="mt-2 space-y-2 overflow-auto max-h-[62vh] pr-2">
                          {importPreview.warnings.map((w, idx) => (
                            <div
                              key={`${w.code}-${idx}`}
                              className="rounded-lg border border-amber-300 bg-amber-100 px-3 py-2"
                            >
                              <div className="text-xs uppercase text-amber-700 font-semibold">{w.code}</div>
                              <div className="text-sm text-amber-900">{w.message}</div>
                              <div className="text-xs text-amber-700">Dòng {w.rowIndex}</div>
                            </div>
                          ))}
                        </div>
                      </div>
                    )}
                  </div>

                  <div className="mt-4 flex justify-end">
                    <button
                      type="button"
                      className="rounded-lg border border-slate-200 px-4 py-2 text-sm font-semibold text-slate-700 hover:bg-slate-50"
                      onClick={closeImport}
                    >
                      Đóng
                    </button>
                  </div>
                </Dialog.Panel>
              </Transition.Child>
            </div>
          </div>
        </Dialog>
      </Transition>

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
