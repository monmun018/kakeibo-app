"use client";

import { Dialog, Transition } from "@headlessui/react";
import { ChangeEvent, Fragment, FormEvent, useCallback, useEffect, useMemo, useState } from "react";
import { usePathname, useRouter } from "next/navigation";
import { Filter, Plus, Search, Trash2 } from "lucide-react";
import { ProtectedShell } from "../../components/protected-shell";
import { Skeleton } from "../../components/skeleton";
import { useIsPhone } from "../../hooks/use-is-phone";
import { useI18n } from "../../components/i18n-provider";
import { useNotification } from "../../components/notification-provider";
import { TransactionsFilter } from "../../components/transactions-filter";
import { navigationState } from "../../lib/navigation-state";
import { formatNumberAmount } from "../../lib/money-format";
import { Button } from "../../components/button";
import { PageHeader } from "../../components/ui/page-header";
import { EmptyState, LoadingState } from "../../components/ui/empty-state";
import { Surface } from "../../components/ui/surface";
import { TextField } from "../../components/ui/field";
import { TxItem } from "../../components/ui/tx-item";
import { isUiDemoMode } from "../../lib/ui-demo-mode";
import { demoTransactions, formatVnd, groupDemoTransactions, type DemoTransaction } from "../../lib/ui-demo-data";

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
type ApiError = { error?: { code?: string; message?: string }; code?: string; message?: string };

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
  metadata?: { accountLast4?: string; currency?: string; periodFrom?: string; periodTo?: string; rawTitle?: string };
  stats?: { pageCount: number; rawLines: number; bodyLines: number; parsedRows: number; warningsCount: number };
  items: ImportItem[];
  warnings: ImportWarning[];
};
type ImportCommitResponse = { created: number; skipped: number; warnings: number; skippedReasons: { rowId: string; reason: string }[] };

const DEFAULT_API_BASE_URL = process.env.NEXT_PUBLIC_API_BASE_URL ?? "/api";
const API_BASE_URL = sanitizeBaseUrl(DEFAULT_API_BASE_URL);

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
  if (isUiDemoMode()) {
    return <TransactionsDemoPage />;
  }
  return <TransactionsLivePage />;
}

function pillClass(active: boolean) {
  return `label-md inline-flex items-center rounded-full border px-3 py-2 transition ${
    active
      ? "border-[var(--color-primary-200)] bg-[var(--color-primary-50)] text-[var(--color-primary-900)] shadow-[var(--shadow-soft)]"
      : "border-[var(--color-border-default)] bg-[rgba(255,255,255,0.85)] text-[var(--color-text-muted)] hover:bg-white hover:text-[var(--color-text-base)]"
  }`;
}

function dateSectionLabel(dateKey: string) {
  const today = new Date();
  const y = today.getFullYear();
  const m = String(today.getMonth() + 1).padStart(2, "0");
  const d = String(today.getDate()).padStart(2, "0");
  const todayKey = `${y}-${m}-${d}`;
  const yesterday = new Date(today);
  yesterday.setDate(today.getDate() - 1);
  const y2 = yesterday.getFullYear();
  const m2 = String(yesterday.getMonth() + 1).padStart(2, "0");
  const d2 = String(yesterday.getDate()).padStart(2, "0");
  const yesterdayKey = `${y2}-${m2}-${d2}`;
  if (dateKey === todayKey) return "Hôm nay";
  if (dateKey === yesterdayKey) return "Hôm qua";
  const parsed = new Date(`${dateKey}T00:00:00`);
  if (Number.isNaN(parsed.getTime())) return dateKey;
  return parsed.toLocaleDateString("vi-VN", { weekday: "long", day: "2-digit", month: "2-digit", year: "numeric" });
}

function TransactionsDemoPage() {
  const router = useRouter();
  const { t } = useI18n();
  const [query, setQuery] = useState("");
  const [activeType, setActiveType] = useState<"all" | "expense" | "income" | "transfer">("all");

  const filtered = useMemo(() => {
    const q = query.trim().toLowerCase();
    return demoTransactions.filter((tx) => {
      if (activeType !== "all" && tx.type !== activeType) return false;
      if (!q) return true;
      const hay = `${tx.title} ${tx.subtitle}`.toLowerCase();
      return hay.includes(q);
    });
  }, [activeType, query]);

  const summary = useMemo(() => {
    const income = filtered.filter((t) => t.type === "income").reduce((sum, t) => sum + t.amount, 0);
    const expense = filtered.filter((t) => t.type === "expense").reduce((sum, t) => sum + t.amount, 0);
    return { income, expense };
  }, [filtered]);

  const grouped = useMemo(() => groupDemoTransactions(filtered), [filtered]);

  return (
    <ProtectedShell title={t("transactions.title")} hideContentHeader>
      <Surface padding="md" className="overflow-hidden">
        <div className="flex flex-col gap-4 lg:flex-row lg:items-start lg:justify-between">
          <div className="min-w-0">
            <p className="eyebrow-label">Kakeibo</p>
            <h1 className="headline-lg mt-2 text-[var(--color-text-strong)]">Lịch sử giao dịch</h1>
            <p className="body-md mt-2 text-[var(--color-text-muted)]">
              Tìm nhanh, lọc theo loại, và rà soát các giao dịch gần đây theo ngày.
            </p>
          </div>
          <div className="flex flex-wrap items-center gap-2">
            <Button variant="secondary" type="button">
              <span className="inline-flex items-center gap-2">
                <Filter className="h-4 w-4" aria-hidden="true" />
                Lọc
              </span>
            </Button>
            <Button variant="primary" type="button" onClick={() => router.push("/transactions/new")}>
              <span className="inline-flex items-center gap-2">
                <Plus className="h-4 w-4" aria-hidden="true" />
                Thêm
              </span>
            </Button>
          </div>
        </div>

        <div className="mt-4">
          <div className="relative">
            <Search className="pointer-events-none absolute left-3.5 top-1/2 h-4 w-4 -translate-y-1/2 text-[var(--color-text-muted)]" />
            <input
              value={query}
              onChange={(e) => setQuery(e.target.value)}
              placeholder="Tìm kiếm giao dịch…"
              className="body-md w-full rounded-[14px] border border-[var(--color-border-default)] bg-[rgba(255,255,255,0.96)] py-3 pl-10 pr-3.5 text-[var(--color-text-strong)] shadow-[var(--shadow-soft)] outline-none transition-[border-color,box-shadow] duration-150 hover:border-[var(--color-border-strong)] focus:border-[var(--color-primary-600)] focus:ring-4 focus:ring-[var(--focus-ring)]"
            />
          </div>
        </div>

        <div className="mt-4 flex flex-wrap items-center gap-2">
          <button type="button" className={pillClass(activeType === "all")} onClick={() => setActiveType("all")}>
            Tất cả
          </button>
          <button
            type="button"
            className={pillClass(activeType === "expense")}
            onClick={() => setActiveType(activeType === "expense" ? "all" : "expense")}
          >
            Chi tiêu
          </button>
          <button
            type="button"
            className={pillClass(activeType === "income")}
            onClick={() => setActiveType(activeType === "income" ? "all" : "income")}
          >
            Thu nhập
          </button>
          <button
            type="button"
            className={pillClass(activeType === "transfer")}
            onClick={() => setActiveType(activeType === "transfer" ? "all" : "transfer")}
          >
            Chuyển khoản
          </button>
        </div>

        <div className="mt-4 flex flex-wrap items-center gap-4 text-sm">
          <span className="body-sm text-[var(--color-text-muted)]">{filtered.length} giao dịch</span>
          <span className="body-sm font-semibold text-[var(--color-success-800)]">+{formatVnd(summary.income)}đ</span>
          <span className="body-sm font-semibold text-[var(--color-error-800)]">-{formatVnd(summary.expense)}đ</span>
        </div>
      </Surface>

      {filtered.length === 0 ? (
        <EmptyState title="Không có giao dịch phù hợp" description="Thử đổi bộ lọc hoặc từ khóa tìm kiếm." />
      ) : (
        <div className="space-y-4">
          {grouped.map(([dateKey, items]) => (
            <Surface key={dateKey} padding="none" className="overflow-hidden">
              <div className="flex items-center justify-between border-b border-[var(--color-border-subtle)] bg-[var(--color-surface-muted)] px-4 py-3">
                <p className="label-lg text-[var(--color-text-base)]">{dateSectionLabel(dateKey)}</p>
                <p className="body-sm text-[var(--color-text-muted)]">{items.length} mục</p>
              </div>
              <div className="divide-y divide-[var(--color-border-subtle)]">
                {items.map((tx) => (
                  <DemoHistoryRow key={tx.id} tx={tx} />
                ))}
              </div>
            </Surface>
          ))}
        </div>
      )}
    </ProtectedShell>
  );
}

function DemoHistoryRow({ tx }: { tx: DemoTransaction }) {
  const amountPrefix = tx.type === "income" ? "+" : tx.type === "expense" ? "-" : "⇄";
  const amountTone =
    tx.type === "income"
      ? "text-[var(--color-success-800)]"
      : tx.type === "transfer"
        ? "text-[var(--color-info-800)]"
        : "text-[var(--color-error-800)]";

  return (
    <div className="flex items-center gap-3 px-4 py-3 transition hover:bg-[var(--color-bg-subtle)]/60">
      <div className="inline-flex h-10 w-10 shrink-0 items-center justify-center rounded-[14px] border border-[var(--color-border-subtle)] bg-white shadow-[var(--shadow-soft)]">
        <span className="text-base">🍜</span>
      </div>
      <div className="min-w-0 flex-1">
        <p className="title-sm truncate text-[var(--color-text-strong)]">{tx.title}</p>
        <p className="body-sm truncate text-[var(--color-text-muted)]">{tx.subtitle}</p>
      </div>
      <div className="shrink-0 text-right">
        <p className={`title-sm ${amountTone}`}>
          {amountPrefix}
          {formatVnd(tx.amount)}đ
        </p>
        <p className="body-sm text-[var(--color-text-muted)]">{tx.timeLabel}</p>
      </div>
      <button
        type="button"
        className="ml-2 inline-flex h-9 w-9 items-center justify-center rounded-[12px] border border-transparent text-[var(--color-text-muted)] transition hover:border-[var(--color-border-default)] hover:bg-white hover:text-[var(--color-text-base)]"
        aria-label="Delete"
      >
        <Trash2 className="h-4 w-4" aria-hidden="true" />
      </button>
    </div>
  );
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
  const [activeType, setActiveType] = useState<"" | "income" | "expense">("");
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

  const token = useMemo(() => (typeof window !== "undefined" ? localStorage.getItem("accessToken") || "" : ""), []);
  const isPhone = useIsPhone();
  const { t } = useI18n();
  const notification = useNotification();

  const request = useCallback(async <T,>(path: string, options?: RequestInit): Promise<T> => {
    const endpoint = API_BASE_URL;
    const headers = new Headers(options?.headers || {});
    if (token) {
      headers.set("Authorization", `Bearer ${token}`);
    }
    if (!(options?.body instanceof FormData) && !headers.has("Content-Type")) {
      headers.set("Content-Type", "application/json");
    }
    const res = await fetch(`${endpoint}${path}`, { ...options, headers });
    const text = await res.text();
    let payload: any = null;
    try {
      payload = text ? JSON.parse(text) : null;
    } catch {
      payload = text;
    }
    if (!res.ok) {
      throw new Error(extractErrorMessage(payload));
    }
    return payload;
  }, [token]);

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
        const safeType: Category["type"] = normalizedType === "income" || normalizedType === "expense" ? normalizedType : "expense";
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
      activeType?: "" | "income" | "expense";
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
        PageResponse<ServerTransaction> | ApiListResponse<ServerTransaction> | ServerTransaction[] | { data?: ServerTransaction[] }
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
          await request(`/transactions/${editing.transactionId}`, { method: "PATCH", body: JSON.stringify(body) });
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
      notification.success("Đã parse xong, kiểm tra và chọn dòng cần nhập.");
    } catch (err: any) {
      setImportError(err?.message || "Không parse được PDF.");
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
    if (dateValue === "unknown") return "Unknown date";
    const value = new Date(dateValue);
    if (Number.isNaN(value.getTime())) return dateValue;
    const today = new Date();
    const todayKey = currentDateInputFromDate(today);
    const yesterday = new Date();
    yesterday.setDate(today.getDate() - 1);
    const yesterdayKey = currentDateInputFromDate(yesterday);
    if (dateValue === todayKey) return "Today";
    if (dateValue === yesterdayKey) return "Yesterday";
    return value.toLocaleDateString();
  };

  return (
    <ProtectedShell title={t("transactions.title")} hideContentHeader>
      <PageHeader
        eyebrow={t("shell.workspace")}
        title={t("transactions.title")}
        description={t("transactions.description")}
        actions={
          <>
            <Button type="button" variant="secondary" onClick={() => setShowFilterModal(true)}>
              Filters
            </Button>
            <Button type="button" variant="primary" onClick={() => router.push("/transactions/new")}>
              {t("nav.newTransaction")}
            </Button>
          </>
        }
      />

      {error ? (
        <div className="rounded-[16px] border border-[var(--color-error-200)] bg-[var(--color-error-50)] px-4 py-3 text-sm text-[var(--color-error-800)]">
          {error}
        </div>
      ) : null}

      <Surface padding="md" className="overflow-hidden">
        <div className="flex flex-col gap-3 lg:flex-row lg:items-end lg:justify-between">
          <div className="min-w-0 flex-1">
            <TextField
              label="Search"
              value={historyQuery}
              onChange={(e) => setHistoryQuery(e.target.value)}
              placeholder="Search note, account, category…"
            />
          </div>
          <div className="flex flex-wrap items-end gap-2">
            <label className="block">
              <span className="field-label">Page size</span>
              <select
                value={pageSize}
                onChange={(e) => {
                  setPageSize(Number(e.target.value));
                  setPage(0);
                }}
                className="body-md mt-2 w-full rounded-[14px] border border-[var(--color-border-default)] bg-[rgba(255,255,255,0.96)] px-3.5 py-3 font-medium text-[var(--color-text-strong)] shadow-[var(--shadow-soft)] outline-none transition-[border-color,box-shadow] duration-150 hover:border-[var(--color-border-strong)] focus:border-[var(--color-primary-600)] focus:ring-4 focus:ring-[var(--focus-ring)]"
              >
                {[5, 10, 20, 50].map((size) => (
                  <option key={size} value={size}>
                    {size}
                  </option>
                ))}
              </select>
            </label>
            <div className="body-sm text-[var(--color-text-muted)] lg:pb-1">
              Page {page + 1} / {Math.max(1, Math.ceil(total / pageSize))} · {total} records
            </div>
          </div>
        </div>
      </Surface>

      {loading && filteredTransactions.length === 0 ? <LoadingState label={t("common.loading")} /> : null}

      {!loading && filteredTransactions.length === 0 ? (
        <EmptyState title={t("transactions.noData")} description="Record a transaction and it will appear here grouped by date." />
      ) : null}

      {filteredTransactions.length > 0 ? (
        <div className="mx-auto max-w-5xl space-y-4">
          {groupedTransactions.map(([dateKey, items]) => (
            <section key={dateKey} className="space-y-3">
              <div className="flex items-center justify-between">
                <p className="eyebrow-label">{dateGroupLabel(dateKey)}</p>
                <p className="body-sm text-[var(--color-text-muted)]">{items.length} items</p>
              </div>
              <div className="grid gap-2">
                {items.map((txn) => {
                  const tone = txn.type === "income" ? "income" : txn.type === "transfer" ? "transfer" : "expense";
                  const mainTitle =
                    txn.type === "transfer"
                      ? `${accountName(txn.accountId)} → ${accountName(txn.toAccountId)}`
                      : categoryName(txn.categoryId);
                  const subtitle = txn.note || "—";
                  const meta = (
                    <p className="body-sm text-[var(--color-text-muted)]">
                      {accountName(txn.accountId)}
                      {" · "}
                      {txn.txnDate ? new Date(txn.txnDate).toLocaleDateString() : "—"}
                    </p>
                  );
                  return (
                    <div key={txn.transactionId} className="group relative">
                      <TxItem
                        tone={tone}
                        title={mainTitle}
                        subtitle={subtitle}
                        meta={meta}
                        currency={txn.currency}
                        amount={formatAmount(txn.amount)}
                        onClick={() => openEdit(txn)}
                      />
                      <div className="pointer-events-none absolute right-3 top-3 flex gap-2 opacity-0 transition group-hover:opacity-100">
                        <div className="pointer-events-auto">
                          <Button
                            type="button"
                            variant="secondary"
                            size="sm"
                            onClick={(e) => {
                              e.stopPropagation();
                              openEdit(txn);
                            }}
                          >
                            {t("transactions.buttons.edit")}
                          </Button>
                        </div>
                        <div className="pointer-events-auto">
                          <Button
                            type="button"
                            variant="danger"
                            size="sm"
                            onClick={(e) => {
                              e.stopPropagation();
                              setPendingDeleteTxn(txn);
                            }}
                          >
                            {t("transactions.buttons.delete")}
                          </Button>
                        </div>
                      </div>
                    </div>
                  );
                })}
              </div>
            </section>
          ))}
        </div>
      ) : null}

      <Surface padding="sm" className="flex flex-wrap items-center justify-between gap-3">
        <Button
          type="button"
          variant="secondary"
          onClick={() => setPage((p) => Math.max(0, p - 1))}
          disabled={page === 0 || loading}
        >
          Prev
        </Button>
        <span className="body-sm text-[var(--color-text-muted)]">
          Page {page + 1} / {Math.max(1, Math.ceil(total / pageSize))}
        </span>
        <Button
          type="button"
          variant="secondary"
          onClick={() => {
            const maxPage = Math.max(0, Math.ceil(total / pageSize) - 1);
            setPage((p) => Math.min(maxPage, p + 1));
          }}
          disabled={loading || (page + 1) * pageSize >= total}
        >
          Next
        </Button>
      </Surface>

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
                  <Dialog.Title className="text-xl font-bold text-slate-900">Import from PDF</Dialog.Title>
                  <Dialog.Description className="text-sm text-slate-600">
                    Tải PDF lịch sử Suica, xem preview và nhập các dòng đã chọn.
                  </Dialog.Description>

                  {importError && (
                    <div className="mt-3 rounded-lg border border-rose-200 bg-rose-50 px-3 py-2 text-sm text-rose-700">{importError}</div>
                  )}

                  <div className={`mt-4 grid grid-cols-1 gap-4 ${importGridCols}`}>
                    <div className="space-y-4 rounded-xl border border-slate-200 bg-slate-50/60 p-4">
                      <div className="rounded-lg border border-dashed border-slate-300 bg-white p-4">
                        <p className="text-sm font-semibold text-slate-700">Upload PDF</p>
                        <p className="text-xs text-slate-500">Tối đa 10MB. Suica balance-history.</p>
                        <label className="mt-3 flex cursor-pointer flex-col items-center justify-center rounded-lg bg-slate-50 px-3 py-4 text-sm font-medium text-blue-600 shadow-sm hover:bg-blue-100">
                          {importFile ? importFile.name : "Chọn file"}
                          <input type="file" accept="application/pdf" className="hidden" onChange={onImportFileChange} />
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
                          <label className="text-xs font-semibold text-slate-600">Profile</label>
                          <select
                            value={profileHint}
                            onChange={(e) => setProfileHint(e.target.value)}
                            className="mt-2 w-full rounded-lg border border-slate-200 px-3 py-2 text-sm text-slate-700 focus:border-blue-500 focus:outline-none"
                          >
                            <option value="AUTO">Auto</option>
                            <option value="SUICA">Suica</option>
                          </select>
                        </div>
                        <div>
                          <label className="text-xs font-semibold text-slate-600">Dedupe</label>
                          <select
                            value={dedupeStrategy}
                            onChange={(e) => setDedupeStrategy(e.target.value)}
                            className="mt-2 w-full rounded-lg border border-slate-200 px-3 py-2 text-sm text-slate-700 focus:border-blue-500 focus:outline-none"
                          >
                            <option value="SKIP">Skip duplicates</option>
                            <option value="ABORT">Abort on duplicates</option>
                            <option value="ALLOW">Allow all</option>
                          </select>
                        </div>
                      </div>

                      <div>
                        <label className="text-xs font-semibold text-slate-600">Note template</label>
                        <input
                          type="text"
                          value={noteTemplate}
                          onChange={(e) => setNoteTemplate(e.target.value)}
                          className="mt-2 w-full rounded-lg border border-slate-200 px-3 py-2 text-sm text-slate-700 focus:border-blue-500 focus:outline-none"
                          placeholder="{description}"
                        />
                        <p className="mt-1 text-xs text-slate-500">Placeholder: {"{description}"}, {"{rawLine}"}</p>
                      </div>

                      <div className="flex gap-3">
                        <button
                          type="button"
                          onClick={handleImportPreview}
                          disabled={loadingPreview}
                          className="flex-1 rounded-xl bg-blue-600 px-4 py-2 text-sm font-semibold text-white shadow-sm transition hover:bg-blue-700 disabled:cursor-not-allowed disabled:opacity-60"
                        >
                          {loadingPreview ? "Đang parse..." : "Tạo preview"}
                        </button>
                        <button
                          type="button"
                          onClick={handleImportCommit}
                          disabled={!importPreview || committingImport || selectedImportRows.size === 0}
                          className="flex-1 rounded-xl bg-emerald-600 px-4 py-2 text-sm font-semibold text-white shadow-sm transition hover:bg-emerald-700 disabled:cursor-not-allowed disabled:opacity-60"
                        >
                          {committingImport ? "Đang import..." : "Import các dòng chọn"}
                        </button>
                      </div>
                    </div>

                    <div className="lg:col-span-2">
                      <div className="overflow-hidden rounded-xl border border-slate-200 bg-white shadow-sm">
                        <div className="flex flex-col gap-2 border-b border-slate-200 px-4 py-3 sm:flex-row sm:items-center sm:justify-between">
                          <div>
                            <p className="text-sm font-semibold text-slate-700">Preview</p>
                            <p className="text-xs text-slate-500">Các dòng đã parse từ PDF.</p>
                          </div>
                          <div className="flex flex-wrap items-center gap-2 text-xs text-slate-600">
                            <button
                              type="button"
                              onClick={toggleAllImport}
                              className="rounded-lg border border-slate-200 px-3 py-1 font-semibold hover:bg-slate-50"
                              disabled={!importPreview}
                            >
                              {selectedImportRows.size === (importPreview?.items.length || 0) ? "Bỏ chọn hết" : "Chọn hết"}
                            </button>
                            {importPreview && (
                              <>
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
                              </>
                            )}
                          </div>
                        </div>

                        {!importPreview && (
                          <div className="px-4 py-10 text-center text-sm text-slate-500">
                            Chọn file và bấm “Tạo preview” để xem các dòng.
                          </div>
                        )}

                        {importPreview && (
                          <div className="overflow-auto max-h-[70vh]">
                            <table className="min-w-full divide-y divide-slate-200">
                              <thead className="sticky top-0 bg-slate-50 text-xs uppercase text-slate-500">
                                <tr>
                                  <th className="px-3 py-2 text-left">
                                    <input
                                      type="checkbox"
                                      checked={selectedImportRows.size === importPreview.items.length}
                                      onChange={toggleAllImport}
                                      className="h-4 w-4 rounded border-slate-300 text-blue-600 focus:ring-blue-500"
                                    />
                                  </th>
                                  <th className="px-3 py-2 text-left">Ngày</th>
                                  <th className="px-3 py-2 text-left">Mô tả</th>
                                  <th className="px-3 py-2 text-left">Số tiền</th>
                                  <th className="px-3 py-2 text-left">Loại</th>
                                  <th className="px-3 py-2 text-left">Số dư</th>
                                  <th className="px-3 py-2 text-left">Cảnh báo</th>
                                </tr>
                              </thead>
                              <tbody className="divide-y divide-slate-200 text-sm text-slate-700">
                                {importPreview.items.map((item) => {
                                  const idx = Number(item.id.replace("row-", ""));
                                  const itemWarnings = importPreview.warnings.filter((w) => w.rowIndex === idx);
                                  return (
                                    <tr key={item.id} className={selectedImportRows.has(item.id) ? "bg-blue-50" : ""}>
                                      <td className="px-3 py-2">
                                        <input
                                          type="checkbox"
                                          checked={selectedImportRows.has(item.id)}
                                          onChange={() => toggleImportRow(item.id)}
                                          className="h-4 w-4 rounded border-slate-300 text-blue-600 focus:ring-blue-500"
                                        />
                                      </td>
                                      <td className="px-3 py-2 whitespace-nowrap">{item.txnDate || "—"}</td>
                                      <td className="px-3 py-2">{item.description || item.rawLine || "—"}</td>
                                      <td className="px-3 py-2 whitespace-nowrap">
                                        <span className={item.amountSigned && item.amountSigned < 0 ? "text-rose-600" : "text-emerald-700"}>
                                          {item.currency || ""} {formatAmount(item.amountSigned as number)}
                                        </span>
                                      </td>
                                      <td className="px-3 py-2">
                                        <span
                                          className={`rounded-full px-2 py-1 text-xs font-semibold ${
                                            item.type === "EXPENSE" ? "bg-rose-100 text-rose-700" : "bg-emerald-100 text-emerald-700"
                                          }`}
                                        >
                                          {item.type || "—"}
                                        </span>
                                      </td>
                                      <td className="px-3 py-2 whitespace-nowrap">{formatAmount(item.runningBalance as number)}</td>
                                      <td className="px-3 py-2 text-xs text-amber-700">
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
                        <p className="font-semibold">Warnings</p>
                        <div className="mt-2 space-y-2 overflow-auto max-h-[62vh] pr-2">
                          {importPreview.warnings.map((w, idx) => (
                            <div key={`${w.code}-${idx}`} className="rounded-lg border border-amber-300 bg-amber-100 px-3 py-2">
                              <div className="text-xs uppercase text-amber-700 font-semibold">{w.code}</div>
                              <div className="text-sm text-amber-900">{w.message}</div>
                              <div className="text-xs text-amber-700">Row {w.rowIndex}</div>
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
                <Dialog.Title className="text-lg font-bold text-slate-900">{t("transactions.confirm.deleteTitle")}</Dialog.Title>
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
                <Dialog.Panel className="w-full max-w-lg rounded-2xl border border-slate-200 bg-white p-6 shadow-xl">
                  <Dialog.Title className="text-lg font-bold text-slate-900">Filters</Dialog.Title>
                  <Dialog.Description className="text-sm text-slate-600">
                    Choose time range and type. Leave empty to see all.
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
                          const firstMatch = categories.find((c) => (nextType === "income" ? c.type === "income" : c.type === "expense"));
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
                        <span className="text-sm font-semibold text-slate-700">{t("transactions.modal.toAccount")}</span>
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
                      <div className="md:col-span-2 rounded-lg border border-rose-200 bg-rose-50 px-3 py-2 text-sm text-rose-700">{error}</div>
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
