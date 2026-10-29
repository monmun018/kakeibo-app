"use client";

import { Dialog, Transition } from "@headlessui/react";
import { Fragment, FormEvent, useCallback, useMemo, useRef, useState, useSyncExternalStore } from "react";
import Link from "next/link";
import { usePathname, useRouter, useSearchParams } from "next/navigation";
import {
  ChevronLeft,
  ChevronRight,
  Download,
  Search,
  SlidersHorizontal,
  Trash2,
  Upload,
  X,
} from "lucide-react";
import { AddTransactionButton } from "../../components/add-transaction-button";
import { useI18n } from "../../components/i18n-provider";
import { useNotification } from "../../components/notification-provider";
import { TransactionsFilter } from "./components/TransactionsFilter";
import { TransactionScopedReviewSurface } from "./components/TransactionScopedReviewSurface";
import { TransactionEditorForm } from "./components/TransactionEditorForm";
import type { TransactionFormErrors, TransactionFormModel } from "./components/TransactionFormFields";
import {
  getPostingStatusLabel,
  hasActiveTransactionFilters,
  summarizeVisibleTransactions,
} from "./transaction-list-presentation";
import { navigationState } from "../../lib/navigation-state";
import { formatMoney, getMoneyFractionDigits } from "../../lib/money-format";
import { getTransactionTypeIcon } from "../../lib/transaction-type-icon";
import { EmptyState, ErrorState, LoadingState } from "../../components/ui/empty-state";
import { TransactionRow } from "../../components/ui/transaction-row";
import { usePageHeader } from "../../hooks/use-page-header";
import { extractErrorMessage } from "../../lib/api-error";
import { parseDateKey, shiftDateKey, toDateInputValue } from "../../lib/date-utils";
import { createTransactionFormSchema } from "../../lib/form-schemas";
import { type AccountOption, useAccounts } from "../accounts";
import { type CategoryOption, useCategories } from "../categories";
import { updateTransactionWithSourceUnlock } from "./source-unlock";
import { TransactionSourceBadge } from "./components/TransactionSourceBadge";
import { ConvertedTransferBadge } from "./components/ConvertedTransferBadge";
import { getTransaction } from "./api";
import {
  useCreateTransactionMutation,
  useDeleteTransactionMutation,
  useTransactions,
  useUpdateTransactionMutation,
} from "./queries";
import type { Transaction, TransactionListQuery, TransactionMutationInput, TransactionType } from "./model";

const EMPTY_ACCOUNTS: AccountOption[] = [];
const EMPTY_CATEGORIES: CategoryOption[] = [];
const EMPTY_TRANSACTIONS: Transaction[] = [];

function currentDateInput() {
  return toDateInputValue();
}

function toInputDate(value?: string) {
  if (!value) return "";
  const d = new Date(value);
  if (Number.isNaN(d.getTime())) return "";
  return toDateInputValue(d);
}

function toEditorForm(transaction: Transaction): TransactionFormModel {
  return {
    type: transaction.type,
    accountId: transaction.accountId || "",
    toAccountId: transaction.toAccountId || "",
    categoryId: transaction.categoryId || "",
    amount: String(Math.abs(transaction.amount ?? 0)),
    txnDate: toInputDate(transaction.txnDate),
    note: transaction.note || "",
  };
}

function generateCommandKey(prefix: string) {
  if (typeof crypto !== "undefined" && typeof crypto.randomUUID === "function") {
    return `${prefix}-${crypto.randomUUID()}`;
  }
  return `${prefix}-${Date.now()}-${Math.floor(Math.random() * 1_000_000)}`;
}

const MAX_PAGE_SIZE = 100;
const DEFAULT_PAGE_SIZE = 10;

function getCompatibleCategoryId(
  categories: CategoryOption[],
  categoryId: string,
  targetType: "" | TransactionType,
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

function parseUrlState(searchParams: { get(name: string): string | null; has(name: string): boolean }) {
  const recognizedKeys = ["from", "to", "accountId", "categoryId", "type", "query", "page", "size", "highlight"];
  const hasRecognizedKey = recognizedKeys.some((key) => searchParams.has(key));
  if (!hasRecognizedKey) {
    return null;
  }

  const from = searchParams.get("from") || "";
  const to = searchParams.get("to") || "";
  const accountId = searchParams.get("accountId") || "";
  const rawType = searchParams.get("type");
  const type: "" | TransactionType =
    rawType === "income" || rawType === "expense" || rawType === "transfer" ? rawType : "";
  const rawCategoryId = searchParams.get("categoryId") || "";
  const categoryId = type === "transfer" ? "" : rawCategoryId;
  const query = searchParams.get("query") || "";
  const highlight = searchParams.get("highlight") || "";

  const rawPage = searchParams.get("page");
  const parsedPage = rawPage ? parseInt(rawPage, 10) : 0;
  const page = Number.isInteger(parsedPage) && parsedPage >= 0 ? parsedPage : 0;

  const rawSize = searchParams.get("size");
  const parsedSize = rawSize ? parseInt(rawSize, 10) : DEFAULT_PAGE_SIZE;
  const size =
    Number.isInteger(parsedSize) && parsedSize > 0
      ? Math.min(parsedSize, MAX_PAGE_SIZE)
      : DEFAULT_PAGE_SIZE;

  let choice: "all" | "1m" | "3m" | "custom" = "all";
  if (from || to) {
    const today = currentDateInput();
    if (from === shiftDateKey(today, -30) && to === today) {
      choice = "1m";
    } else if (from === shiftDateKey(today, -90) && to === today) {
      choice = "3m";
    } else {
      choice = "custom";
    }
  }

  return {
    from,
    to,
    choice,
    accountId,
    categoryId,
    type,
    query,
    page,
    size,
    highlight,
  };
}

function buildTransactionsUrl(params: {
  page: number;
  size: number;
  from?: string;
  to?: string;
  accountId?: string;
  categoryId?: string;
  type?: "" | TransactionType;
  query?: string;
}) {
  const sp = new URLSearchParams();
  if (params.page > 0) sp.set("page", String(params.page));
  if (params.size !== 10) sp.set("size", String(params.size));
  if (params.from) sp.set("from", params.from);
  if (params.to) sp.set("to", params.to);
  if (params.accountId) sp.set("accountId", params.accountId);
  if (params.type && params.type !== "transfer" && params.categoryId) {
    sp.set("categoryId", params.categoryId);
  } else if (!params.type && params.categoryId) {
    sp.set("categoryId", params.categoryId);
  }
  if (params.type) sp.set("type", params.type);
  if (params.query) sp.set("query", params.query);

  const qs = sp.toString();
  return qs ? `/transactions?${qs}` : "/transactions";
}

export function TransactionsScreen() {
  const router = useRouter();
  const pathname = usePathname();
  const searchParams = useSearchParams();
  const filterStatePath = "/transactions";

  const { t, lang } = useI18n();
  const defaultLocale = lang === "ja" ? "ja-JP" : lang === "vi" ? "vi-VN" : "en-US";
  const notification = useNotification();

  const initialValues = useMemo(() => {
    let urlDerived = null;
    if (searchParams) {
      urlDerived = parseUrlState(searchParams);
    }
    if (!urlDerived && typeof window !== "undefined") {
      urlDerived = parseUrlState(new URLSearchParams(window.location.search));
    }
    if (urlDerived) {
      return {
        page: urlDerived.page,
        pageSize: urlDerived.size,
        activeFilterChoice: urlDerived.choice,
        activeFrom: urlDerived.from,
        activeTo: urlDerived.to,
        activeType: urlDerived.type,
        activeAccountId: urlDerived.accountId,
        activeCategoryId: urlDerived.categoryId,
        historyQuery: urlDerived.query,
        highlight: urlDerived.highlight,
      };
    }
    const saved = navigationState.getFilters<{
      activeFilterChoice?: "all" | "1m" | "3m" | "custom";
      activeFrom?: string;
      activeTo?: string;
      activeType?: "" | TransactionType;
      activeAccountId?: string;
      activeCategoryId?: string;
      historyQuery?: string;
      page?: number;
      pageSize?: number;
    }>(filterStatePath);
    return {
      page: typeof saved?.page === "number" && saved.page >= 0 ? saved.page : 0,
      pageSize:
        typeof saved?.pageSize === "number" && saved.pageSize > 0
          ? Math.min(saved.pageSize, MAX_PAGE_SIZE)
          : DEFAULT_PAGE_SIZE,
      activeFilterChoice: saved?.activeFilterChoice || "all",
      activeFrom: saved?.activeFrom || "",
      activeTo: saved?.activeTo || "",
      activeType: saved?.activeType ?? "",
      activeAccountId: saved?.activeAccountId || "",
      activeCategoryId: saved?.activeCategoryId || "",
      historyQuery: saved?.historyQuery || "",
      highlight: "",
    };
  }, []);

  const [highlightId, setHighlightId] = useState(initialValues.highlight || "");
  const [page, setPage] = useState(initialValues.page);
  const [pageSize, setPageSize] = useState(initialValues.pageSize);
  const [activeFilterChoice, setActiveFilterChoice] = useState<"all" | "1m" | "3m" | "custom">(
    initialValues.activeFilterChoice,
  );
  const [activeFrom, setActiveFrom] = useState(initialValues.activeFrom);
  const [activeTo, setActiveTo] = useState(initialValues.activeTo);
  const [activeType, setActiveType] = useState<"" | TransactionType>(initialValues.activeType);
  const [activeAccountId, setActiveAccountId] = useState(initialValues.activeAccountId);
  const [activeCategoryId, setActiveCategoryId] = useState(initialValues.activeCategoryId);
  const [showFilterModal, setShowFilterModal] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [showModal, setShowModal] = useState(false);
  const [editing, setEditing] = useState<Transaction | null>(null);
  const [editForm, setEditForm] = useState<TransactionFormModel>({
    type: "expense",
    accountId: "",
    toAccountId: "",
    categoryId: "",
    amount: "",
    txnDate: currentDateInput(),
    note: "",
  });
  const [editErrors, setEditErrors] = useState<TransactionFormErrors>({});
  const [editError, setEditError] = useState<string | null>(null);
  const [reviewTxn, setReviewTxn] = useState<Transaction | null>(null);
  const [reviewOpen, setReviewOpen] = useState(false);
  const [historyQuery, setHistoryQuery] = useState(initialValues.historyQuery);
  const [historyInput, setHistoryInput] = useState(initialValues.historyQuery);
  const [pendingDeleteTxn, setPendingDeleteTxn] = useState<Transaction | null>(null);
  const canonicalizedTransferUrlRef = useRef<string | null>(null);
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

  const { data: accounts = EMPTY_ACCOUNTS, error: accountsError } = useAccounts();
  const { data: categories = EMPTY_CATEGORIES, error: categoriesError } = useCategories();

  const createMutation = useCreateTransactionMutation();
  const updateMutation = useUpdateTransactionMutation();
  const deleteMutation = useDeleteTransactionMutation();

  const transactionFormSchema = useMemo(
    () =>
      createTransactionFormSchema({
        accountRequired: t("transactions.errors.accountRequired"),
        amountInvalid: t("transactions.errors.amountInvalid"),
        categoryRequired: t("transactions.errors.categoryRequired"),
        toAccountRequired: t("transactions.errors.toAccountRequired"),
      }),
    [t],
  );

  const submitting = createMutation.isPending || updateMutation.isPending;

  const updateWithSourceUnlock = (
    transactionId: string,
    data: TransactionMutationInput,
  ): Promise<unknown> =>
    updateTransactionWithSourceUnlock(
      (nextData) => updateMutation.mutateAsync({ transactionId, data: nextData }),
      data,
      (message) => window.confirm(message),
    );

  const dateRange = useMemo(() => {
    if (activeFilterChoice === "1m") {
      return { from: shiftDateKey(currentDateInput(), -30), to: currentDateInput() };
    }
    if (activeFilterChoice === "3m") {
      return { from: shiftDateKey(currentDateInput(), -90), to: currentDateInput() };
    }
    if (activeFilterChoice === "custom" && activeFrom && activeTo) {
      return { from: activeFrom, to: activeTo };
    }
    if (activeFrom && activeTo) {
      return { from: activeFrom, to: activeTo };
    }
    if (activeFrom || activeTo) {
      return { from: activeFrom || undefined, to: activeTo || undefined };
    }
    return null;
  }, [activeFilterChoice, activeFrom, activeTo]);

  const queryFilters: TransactionListQuery = useMemo(
    () => ({
      page,
      size: pageSize,
      from: dateRange?.from || activeFrom || undefined,
      to: dateRange?.to || activeTo || undefined,
      accountId: activeAccountId || undefined,
      categoryId: getCompatibleCategoryId(categories, activeCategoryId, activeType) || undefined,
      type: activeType || undefined,
      query: historyQuery || undefined,
    }),
    [
      page,
      pageSize,
      dateRange,
      activeFrom,
      activeTo,
      activeAccountId,
      categories,
      activeCategoryId,
      activeType,
      historyQuery,
    ],
  );

  const {
    data: pageRes,
    isLoading: loading,
    isFetching,
    error: transactionsError,
  } = useTransactions(queryFilters);
  const transactions = pageRes?.items ?? EMPTY_TRANSACTIONS;
  const total = pageRes?.total ?? 0;

  const subscribeHighlightLookup = useCallback(
    (onStoreChange: () => void) => {
      void onStoreChange;
      if (!highlightId) return () => {};

      const clearHighlightParam = () => {
        if (typeof window !== "undefined") {
          const sp = new URLSearchParams(window.location.search);
          if (sp.has("highlight")) {
            sp.delete("highlight");
            const qs = sp.toString();
            router.replace(qs ? `/transactions?${qs}` : "/transactions", { scroll: false });
          }
        }
      };

      // Step 1: Check if target transaction is already in currently loaded page
      const target = transactions.find((t) => t.transactionId === highlightId);
      if (target) {
        setReviewTxn(target);
        setReviewOpen(true);
        setHighlightId("");
        clearHighlightParam();
        return () => {};
      }

      // Step 2: Wait for page data to finish loading before falling back to API
      if (loading) return () => {};

      // Step 3: Target is outside loaded page or filter; fetch directly by ID
      let active = true;
      getTransaction(highlightId)
        .then((fetched) => {
          if (!active) return;
          setReviewTxn(fetched);
          setReviewOpen(true);
          setHighlightId("");
          clearHighlightParam();
        })
        .catch(() => {
          if (!active) return;
          setHighlightId("");
          clearHighlightParam();
          notification.error("Không tìm thấy giao dịch hoặc không có quyền truy cập.");
        });

      return () => {
        active = false;
      };
    },
    [highlightId, transactions, loading, router, notification],
  );
  useSyncExternalStore(subscribeHighlightLookup, () => null, () => null);

  if (reviewTxn && !editing) {
    const updated = transactions.find((t) => t.transactionId === reviewTxn.transactionId);
    if (updated && updated !== reviewTxn) {
      setReviewTxn(updated);
    }
  }

  const subscribeCategoryAndUrlSync = useCallback(
    (onStoreChange: () => void) => {
      void onStoreChange;
      if (categories.length > 0 && activeCategoryId) {
        const compatibleId = getCompatibleCategoryId(categories, activeCategoryId, activeType);
        if (compatibleId !== activeCategoryId) {
          setActiveCategoryId(compatibleId);
          const nextUrl = buildTransactionsUrl({
            page,
            size: pageSize,
            from: activeFrom,
            to: activeTo,
            accountId: activeAccountId,
            categoryId: compatibleId,
            type: activeType,
            query: historyQuery,
          });
          router.replace(nextUrl, { scroll: false });
          navigationState.setFilters(filterStatePath, {
            activeFilterChoice,
            activeFrom,
            activeTo,
            activeType,
            activeAccountId,
            activeCategoryId: compatibleId,
            historyQuery,
            page,
            pageSize,
          });
        }
      }
      return () => {};
    },
    [
      categories,
      activeCategoryId,
      activeType,
      page,
      pageSize,
      activeFrom,
      activeTo,
      activeAccountId,
      historyQuery,
      router,
      filterStatePath,
      activeFilterChoice,
    ],
  );
  useSyncExternalStore(subscribeCategoryAndUrlSync, () => null, () => null);

  const subscribeImportRedirect = useCallback(
    (onStoreChange: () => void) => {
      void onStoreChange;
      if (typeof window === "undefined") return () => {};
      const params = new URLSearchParams(window.location.search);
      if (params.get("import") === "1") {
        router.replace("/tools/import-pdf/start");
      }
      return () => {};
    },
    [router],
  );
  useSyncExternalStore(subscribeImportRedirect, () => null, () => null);

  const searchParamsString = searchParams ? searchParams.toString() : "";

  const subscribeSearchParamsSync = useCallback(
    (onStoreChange: () => void) => {
      void onStoreChange;
      let parsed = null;
      if (searchParams) {
        parsed = parseUrlState(searchParams);
      }
      if (!parsed && typeof window !== "undefined") {
        parsed = parseUrlState(new URLSearchParams(window.location.search));
      }
      if (parsed) {
        if (parsed.type === "transfer" && parsed.categoryId === "" && typeof window !== "undefined") {
          const currentUrl = `${window.location.pathname}${window.location.search}`;
          const canonicalUrl = buildTransactionsUrl({
            page: parsed.page,
            size: parsed.size,
            from: parsed.from,
            to: parsed.to,
            accountId: parsed.accountId,
            categoryId: "",
            type: parsed.type,
            query: parsed.query,
          });
          const hasCategoryInUrl = new URLSearchParams(window.location.search).has("categoryId");
          if (hasCategoryInUrl && canonicalizedTransferUrlRef.current !== currentUrl) {
            canonicalizedTransferUrlRef.current = currentUrl;
            router.replace(canonicalUrl, { scroll: false });
          }
        }
        setPage(parsed.page);
        setPageSize(parsed.size);
        setActiveFilterChoice(parsed.choice);
        setActiveFrom(parsed.from);
        setActiveTo(parsed.to);
        setActiveType(parsed.type);
        setActiveAccountId(parsed.accountId);
        setActiveCategoryId(parsed.categoryId);
        setHistoryQuery(parsed.query);
        setHistoryInput(parsed.query);
        if (parsed.highlight) {
          setHighlightId(parsed.highlight);
        }
        navigationState.setFilters(filterStatePath, {
          activeFilterChoice: parsed.choice,
          activeFrom: parsed.from,
          activeTo: parsed.to,
          activeType: parsed.type,
          activeAccountId: parsed.accountId,
          activeCategoryId: parsed.categoryId,
          historyQuery: parsed.query,
          page: parsed.page,
          pageSize: parsed.size,
        });
      }
      return () => {};
    },
    [searchParamsString, filterStatePath],
  );
  useSyncExternalStore(subscribeSearchParamsSync, () => null, () => null);

  const subscribeScrollRestoration = useCallback(
    (onStoreChange: () => void) => {
      void onStoreChange;
      const savedScroll = navigationState.getScroll(pathname);
      if (typeof savedScroll === "number" && savedScroll > 0) {
        requestAnimationFrame(() => window.scrollTo({ top: savedScroll }));
      }
      return () => {
        navigationState.setScroll(pathname, window.scrollY);
      };
    },
    [pathname],
  );
  useSyncExternalStore(subscribeScrollRestoration, () => null, () => null);

  const accountCurrency = useCallback(
    (id?: string) => accounts.find((a) => a.id === id)?.currency || "",
    [accounts],
  );

  const openEdit = (txn: Transaction) => {
    setEditing(txn);
    setEditForm(toEditorForm(txn));
    setEditErrors({});
    setEditError(null);
  };

  const closeEdit = () => {
    setEditing(null);
    setEditErrors({});
    setEditError(null);
  };

  const saveReviewEdit = async (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    if (!editing || updateMutation.isPending) return;

    // Step 1: Validate the shared editor model before sending a mutation.
    setEditErrors({});
    setEditError(null);

    const validation = transactionFormSchema.safeParse(editForm);
    if (!validation.success) {
      const nextErrors: TransactionFormErrors = {};
      for (const issue of validation.error.issues) {
        const field = issue.path[0];
        if (field === "amount" || field === "accountId" || field === "toAccountId" || field === "categoryId") {
          nextErrors[field] = issue.message;
        }
      }
      setEditErrors(nextErrors);
      setEditError(t("transactions.errors.saveFailed"));
      return;
    }

    try {
      // Step 2: Resolve currency from the selected account to preserve the ledger contract.
      const account = accounts.find((item) => item.id === editForm.accountId);
      if (!account) throw new Error(t("transactions.errors.accountCurrencyMissing"));

      // Step 3: Update through the shared mutation, which invalidates every transaction consumer.
      await updateWithSourceUnlock(editing.transactionId, {
          commandKey: generateCommandKey("update"),
          type: editForm.type,
          accountId: editForm.accountId,
          toAccountId: editForm.type === "transfer" ? editForm.toAccountId : null,
          categoryId: editForm.type === "transfer" ? null : editForm.categoryId || null,
          currency: account.currency.trim().toUpperCase(),
          amount: Number(editForm.amount),
          txnDate: editForm.txnDate,
          note: editForm.note || null,
      });

      // Step 4: Keep the panel open and return to the current filtered collection.
      closeEdit();
      setReviewTxn(null);
      notification.success(t("transactions.updated"));
    } catch (err: any) {
      setEditError(extractErrorMessage(err, t) || t("transactions.errors.saveFailed"));
    }
  };

  const closeModal = () => {
    setShowModal(false);
    closeEdit();
  };

  const handleSubmit = async (e: FormEvent) => {
    e.preventDefault();
    setError(null);
    try {
      const derivedCurrency = accountCurrency(form.accountId);
      if (!derivedCurrency) {
        setError(t("transactions.errors.accountCurrencyMissing"));
        return;
      }

      const amount = Number(form.amount || 0);

      if (!form.accountId) {
        setError(t("transactions.errors.accountRequired"));
        return;
      }
      if (form.type === "transfer" && !form.toAccountId) {
        setError(t("transactions.errors.toAccountRequired"));
        return;
      }
      if (form.type !== "transfer" && !form.categoryId) {
        setError(t("transactions.errors.categoryRequired"));
        return;
      }
      if (amount <= 0) {
        setError(t("transactions.errors.amountInvalid"));
        return;
      }
      const isZeroDecimal = getMoneyFractionDigits("currency-default", derivedCurrency) === 0;
      if (isZeroDecimal && !Number.isInteger(amount)) {
        setError(t("transactions.errors.amountInvalid"));
        return;
      }

      if (form.type === "transfer") {
        const payload = {
          commandKey: generateCommandKey(editing ? "update" : "transfer"),
          type: "transfer" as const,
          accountId: form.accountId,
          toAccountId: form.toAccountId || null,
          categoryId: null,
          amount,
          txnDate: form.occurredAt,
          note: form.note || null,
        };
        if (editing) {
          await updateWithSourceUnlock(editing.transactionId, payload);
        } else {
          await createMutation.mutateAsync(payload);
        }
      } else {
        const payload = {
          commandKey: generateCommandKey(editing ? "update" : "record"),
          type: form.type,
          accountId: form.accountId,
          toAccountId: null,
          categoryId: form.categoryId || null,
          amount,
          currency: derivedCurrency.trim().toUpperCase(),
          txnDate: form.occurredAt,
          note: form.note || null,
        };
        if (editing) {
          await updateWithSourceUnlock(editing.transactionId, payload);
        } else {
          await createMutation.mutateAsync(payload);
        }
      }
      closeModal();
      notification.success(editing ? t("transactions.updated") : t("transactions.created"));
    } catch (err: any) {
      setError(extractErrorMessage(err, t) || t("transactions.errors.saveFailed"));
    }
  };

  const confirmDelete = async () => {
    const deletingTxn = pendingDeleteTxn;
    if (!deletingTxn) return;
    setPendingDeleteTxn(null);
    setError(null);
    try {
      await deleteMutation.mutateAsync({
        transactionId: deletingTxn.transactionId,
        commandKey: generateCommandKey("delete"),
      });
      notification.success(t("transactions.deleted"));
    } catch (err: any) {
      setError(extractErrorMessage(err, t) || t("transactions.errors.deleteFailed"));
    }
  };

  const accountName = (id?: string) => accounts.find((a) => a.id === id)?.name || id || "—";
  const categoryName = (id?: string) => categories.find((c) => c.id === id)?.name || id || "—";

  const typeOptions: TransactionType[] = ["expense", "income", "transfer"];
  const groupedTransactions = useMemo(() => {
    const grouped = new Map<string, Transaction[]>();
    for (const txn of transactions) {
      const key = txn.txnDate || "unknown";
      if (!grouped.has(key)) grouped.set(key, []);
      grouped.get(key)!.push(txn);
    }
    return Array.from(grouped.entries()).sort((a, b) => {
      if (a[0] === "unknown") return 1;
      if (b[0] === "unknown") return -1;
      return b[0].localeCompare(a[0]);
    });
  }, [transactions]);

  const dateGroupLabel = (dateValue: string) => {
    if (dateValue === "unknown") return t("transactions.list.noDate");
    const value = new Date(dateValue);
    if (Number.isNaN(value.getTime())) return dateValue;
    const today = new Date();
    const todayKey = toDateInputValue(today);
    const yesterdayKey = shiftDateKey(todayKey, -1);
    if (dateValue === todayKey) return t("transactions.list.today");
    if (dateValue === yesterdayKey) return t("transactions.list.yesterday");
    return parseDateKey(dateValue).toLocaleDateString(defaultLocale, {
      weekday: "long",
      day: "2-digit",
      month: "2-digit",
      year: "numeric",
    });
  };

  const visibleSummaries = useMemo(() => summarizeVisibleTransactions(transactions), [transactions]);

  const filterState = useMemo(
    () => ({
      choice: activeFilterChoice,
      from: activeFrom,
      to: activeTo,
      type: activeType,
      accountId: activeAccountId,
      categoryId: activeCategoryId,
      query: historyQuery,
    }),
    [activeFilterChoice, activeFrom, activeTo, activeType, activeAccountId, activeCategoryId, historyQuery],
  );

  const hasActiveFilters = hasActiveTransactionFilters(filterState);

  const totalPages = Math.max(1, Math.ceil(total / pageSize));

  const handleSearchSubmit = () => {
    const nextQuery = historyInput.trim();
    setHistoryQuery(nextQuery);
    setPage(0);
    const compatibleCategoryId = getCompatibleCategoryId(categories, activeCategoryId, activeType);
    const nextUrl = buildTransactionsUrl({
      page: 0,
      size: pageSize,
      from: activeFrom,
      to: activeTo,
      accountId: activeAccountId,
      categoryId: compatibleCategoryId,
      type: activeType,
      query: nextQuery,
    });
    router.replace(nextUrl, { scroll: false });
    navigationState.setFilters(filterStatePath, {
      activeFilterChoice,
      activeFrom,
      activeTo,
      activeType,
      activeAccountId,
      activeCategoryId: compatibleCategoryId,
      historyQuery: nextQuery,
      page: 0,
      pageSize,
    });
  };

  const resetAdvancedFilters = () => {
    setActiveFilterChoice("all");
    setActiveFrom("");
    setActiveTo("");
    setActiveType("");
    setActiveCategoryId("");
    setActiveAccountId("");
    setHistoryQuery("");
    setHistoryInput("");
    setPage(0);
    const nextUrl = buildTransactionsUrl({
      page: 0,
      size: pageSize,
    });
    router.replace(nextUrl, { scroll: false });
    navigationState.setFilters(filterStatePath, {
      activeFilterChoice: "all",
      activeFrom: "",
      activeTo: "",
      activeType: "",
      activeAccountId: "",
      activeCategoryId: "",
      historyQuery: "",
      page: 0,
      pageSize,
    });
  };

  const updateTypeFilter = (nextType: "" | TransactionType) => {
    const nextCategoryId = getCompatibleCategoryId(categories, activeCategoryId, nextType);
    setActiveType(nextType);
    setActiveCategoryId(nextCategoryId);
    setPage(0);
    const nextUrl = buildTransactionsUrl({
      page: 0,
      size: pageSize,
      from: activeFrom,
      to: activeTo,
      accountId: activeAccountId,
      categoryId: nextCategoryId,
      type: nextType,
      query: historyQuery,
    });
    router.replace(nextUrl, { scroll: false });
    navigationState.setFilters(filterStatePath, {
      activeFilterChoice,
      activeFrom,
      activeTo,
      activeType: nextType,
      activeAccountId,
      activeCategoryId: nextCategoryId,
      historyQuery,
      page: 0,
      pageSize,
    });
  };

  const removeFilter = (filter: "date" | "query" | "type" | "account" | "category") => {
    const nextChoice = filter === "date" ? "all" : activeFilterChoice;
    const nextFrom = filter === "date" ? "" : activeFrom;
    const nextTo = filter === "date" ? "" : activeTo;
    const nextType = filter === "type" ? "" : activeType;
    const nextAccountId = filter === "account" ? "" : activeAccountId;
    const nextCategoryId = filter === "category" ? "" : getCompatibleCategoryId(categories, activeCategoryId, nextType);
    const nextQuery = filter === "query" ? "" : historyQuery;

    setActiveFilterChoice(nextChoice);
    setActiveFrom(nextFrom);
    setActiveTo(nextTo);
    setActiveType(nextType);
    setActiveAccountId(nextAccountId);
    setActiveCategoryId(nextCategoryId);
    setHistoryQuery(nextQuery);
    setHistoryInput(nextQuery);
    setPage(0);

    const nextUrl = buildTransactionsUrl({
      page: 0,
      size: pageSize,
      from: nextFrom,
      to: nextTo,
      accountId: nextAccountId,
      categoryId: nextCategoryId,
      type: nextType,
      query: nextQuery,
    });
    router.replace(nextUrl, { scroll: false });
    navigationState.setFilters(filterStatePath, {
      activeFilterChoice: nextChoice,
      activeFrom: nextFrom,
      activeTo: nextTo,
      activeType: nextType,
      activeAccountId: nextAccountId,
      activeCategoryId: nextCategoryId,
      historyQuery: nextQuery,
      page: 0,
      pageSize,
    });
  };

  const handleClearSearch = () => {
    setHistoryInput("");
    setHistoryQuery("");
    setPage(0);
    const compatibleCategoryId = getCompatibleCategoryId(categories, activeCategoryId, activeType);
    const nextUrl = buildTransactionsUrl({
      page: 0,
      size: pageSize,
      from: activeFrom,
      to: activeTo,
      accountId: activeAccountId,
      categoryId: compatibleCategoryId,
      type: activeType,
      query: "",
    });
    router.replace(nextUrl, { scroll: false });
    navigationState.setFilters(filterStatePath, {
      activeFilterChoice,
      activeFrom,
      activeTo,
      activeType,
      activeAccountId,
      activeCategoryId: compatibleCategoryId,
      historyQuery: "",
      page: 0,
      pageSize,
    });
  };

  const clearAllFilters = () => {
    setActiveFilterChoice("all");
    setActiveFrom("");
    setActiveTo("");
    setActiveType("");
    setActiveAccountId("");
    setActiveCategoryId("");
    setHistoryQuery("");
    setHistoryInput("");
    setPage(0);
    router.replace(buildTransactionsUrl({ page: 0, size: pageSize }), { scroll: false });
    navigationState.setFilters(filterStatePath, {
      activeFilterChoice: "all",
      activeFrom: "",
      activeTo: "",
      activeType: "",
      activeAccountId: "",
      activeCategoryId: "",
      historyQuery: "",
      page: 0,
      pageSize,
    });
  };

  const activeFilterCount = [
    activeFilterChoice !== "all" || Boolean(activeFrom) || Boolean(activeTo),
    Boolean(activeType),
    Boolean(activeAccountId),
    Boolean(activeCategoryId && activeType !== "transfer"),
    Boolean(historyQuery.trim()),
  ].filter(Boolean).length;

  usePageHeader(
    {
      title: t("nav.transactions"),
      controls: (
        <div className="flex min-w-0 items-center gap-1.5">
          <div className="inline-flex max-w-full overflow-x-auto no-scrollbar rounded-[12px] bg-[var(--color-bg-subtle)] p-0.5 sm:p-1">
            <button
              type="button"
              onClick={() => updateTypeFilter("")}
              className={`shrink-0 rounded-[9px] px-2.5 py-1 text-xs font-semibold transition sm:px-3.5 sm:py-1.5 sm:text-sm ${
                activeType === ""
                  ? "bg-[var(--color-surface-default)] text-[var(--color-text-strong)] shadow-xs border border-[var(--color-border-subtle)]"
                  : "text-[var(--color-text-muted)] hover:text-[var(--color-text-strong)]"
              }`}
            >
              {t("transactions.types.all") || "Tất cả"}
            </button>
            <button
              type="button"
              onClick={() => updateTypeFilter("expense")}
              className={`shrink-0 rounded-[9px] px-2.5 py-1 text-xs font-semibold transition sm:px-3.5 sm:py-1.5 sm:text-sm ${
                activeType === "expense"
                  ? "bg-[var(--color-surface-default)] text-[var(--color-text-strong)] shadow-xs border border-[var(--color-border-subtle)]"
                  : "text-[var(--color-text-muted)] hover:text-[var(--color-text-strong)]"
              }`}
            >
              {t("transactions.types.expense")}
            </button>
            <button
              type="button"
              onClick={() => updateTypeFilter("income")}
              className={`shrink-0 rounded-[9px] px-2.5 py-1 text-xs font-semibold transition sm:px-3.5 sm:py-1.5 sm:text-sm ${
                activeType === "income"
                  ? "bg-[var(--color-surface-default)] text-[var(--color-text-strong)] shadow-xs border border-[var(--color-border-subtle)]"
                  : "text-[var(--color-text-muted)] hover:text-[var(--color-text-strong)]"
              }`}
            >
              {t("transactions.types.income")}
            </button>
            <button
              type="button"
              onClick={() => updateTypeFilter("transfer")}
              className={`shrink-0 rounded-[9px] px-2.5 py-1 text-xs font-semibold transition sm:px-3.5 sm:py-1.5 sm:text-sm ${
                activeType === "transfer"
                  ? "bg-[var(--color-surface-default)] text-[var(--color-text-strong)] shadow-xs border border-[var(--color-border-subtle)]"
                  : "text-[var(--color-text-muted)] hover:text-[var(--color-text-strong)]"
              }`}
            >
              {t("transactions.types.transfer")}
            </button>
          </div>
        </div>
      ),
      actions: <AddTransactionButton />,
    },
    [activeType, activeAccountId, activeCategoryId, activeFilterChoice, activeFrom, activeTo, historyQuery, pageSize, t],
  );

  const queryError = transactionsError || accountsError || categoriesError;

  const displayError =
    error ||
    (queryError
      ? extractErrorMessage(queryError, t) ||
        (accountsError || categoriesError
          ? t("transactions.errors.loadRefs")
          : t("transactions.errors.loadTransactions"))
      : null);

  return (
    <>
      <div className="mx-auto w-full max-w-7xl space-y-4">
        <div className="flex flex-wrap items-center justify-between gap-3 rounded-[16px] border border-[var(--color-border-subtle)] bg-[var(--color-surface-default)] p-3 shadow-xs">
          <div className="flex flex-1 items-center gap-2.5 min-w-[260px] max-w-lg">
            <div className="relative w-full">
              <Search className="pointer-events-none absolute left-3.5 top-1/2 h-4 w-4 -translate-y-1/2 text-[var(--color-text-muted)]" />
              <input
                value={historyInput}
                onChange={(e) => {
                  setHistoryInput(e.target.value);
                  if (e.target.value === "") {
                    handleClearSearch();
                  }
                }}
                onKeyDown={(e) => {
                  if (e.key === "Enter") {
                    e.preventDefault();
                    handleSearchSubmit();
                  }
                }}
                placeholder={t("transactions.search.placeholder")}
                className={`h-10 w-full rounded-[12px] border border-[var(--color-border-default)] bg-[var(--color-surface-default)] pl-10 ${historyInput ? "pr-9" : "pr-3.5"} text-sm text-[var(--color-text-strong)] outline-none transition placeholder:text-[var(--color-text-muted)] focus:border-[var(--color-primary-400)] focus:ring-4 focus:ring-[var(--focus-ring)]`}
              />
              {historyInput ? (
                <button
                  type="button"
                  onClick={handleClearSearch}
                  className="absolute right-2.5 top-1/2 -translate-y-1/2 flex h-6 w-6 items-center justify-center rounded-full text-[var(--color-text-muted)] hover:bg-[var(--color-surface-muted)] hover:text-[var(--color-text-strong)] transition active:scale-95"
                  title={t("transactions.buttons.clearSearch")}
                  aria-label={t("transactions.buttons.clearSearch")}
                >
                  <X className="h-3.5 w-3.5 stroke-[2.5]" />
                </button>
              ) : null}
            </div>
            <button
              type="button"
              onClick={() => setShowFilterModal(true)}
              className="inline-flex h-10 shrink-0 items-center justify-center gap-2 rounded-[12px] border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-4 text-sm font-semibold text-[var(--color-text-base)] shadow-xs transition hover:border-[var(--color-border-strong)] hover:bg-[var(--color-surface-muted)]"
            >
              <SlidersHorizontal className="h-4 w-4" />
              {t("transactions.buttons.filter")}
              {activeFilterCount > 0 ? (
                <span className="inline-flex h-5 min-w-5 items-center justify-center rounded-full bg-[var(--color-primary-600)] px-1.5 text-[11px] font-bold leading-none text-white">
                  {activeFilterCount}
                </span>
              ) : null}
            </button>
            <Link
              href="/tools/import-csv"
              className="inline-flex h-10 shrink-0 items-center justify-center gap-2 rounded-[12px] border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-3.5 text-sm font-semibold text-[var(--color-text-base)] shadow-xs transition hover:border-[var(--color-border-strong)] hover:bg-[var(--color-surface-muted)]"
              title="Import file CSV"
            >
              <Upload className="h-4 w-4" />
              <span className="hidden sm:inline">Import CSV</span>
            </Link>
            <Link
              href="/tools/export"
              className="inline-flex h-10 shrink-0 items-center justify-center gap-2 rounded-[12px] border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-3.5 text-sm font-semibold text-[var(--color-text-base)] shadow-xs transition hover:border-[var(--color-border-strong)] hover:bg-[var(--color-surface-muted)]"
              title="Xuất dữ liệu giao dịch"
            >
              <Download className="h-4 w-4" />
              <span className="hidden sm:inline">Export</span>
            </Link>
          </div>

          <div
            data-testid="transaction-result-summary"
            className="flex flex-wrap items-center gap-x-5 gap-y-1 text-sm"
          >
            <span className="font-medium text-[var(--color-text-muted)]">
              {total} {t("transactions.list.countSuffix")}
            </span>
            {visibleSummaries.map((summary) => (
              <span key={summary.currency} className="inline-flex items-center gap-2 font-bold tabular-nums">
                {summary.income > 0 ? (
                  <span className="text-[var(--color-success-600)]">
                    +{formatMoney(summary.income, summary.currency, { locale: defaultLocale })}
                  </span>
                ) : null}
                {summary.expense > 0 ? (
                  <span className="text-[var(--color-error-700)]">
                    -{formatMoney(summary.expense, summary.currency, { locale: defaultLocale })}
                  </span>
                ) : null}
              </span>
            ))}
            {visibleSummaries.length > 0 ? (
              <span className="text-xs font-medium text-[var(--color-text-muted)]">
                {t("transactions.filters.scopeNotice")}
              </span>
            ) : null}
            {hasActiveFilters ? (
              <button
                type="button"
                onClick={resetAdvancedFilters}
                className="font-semibold text-[var(--color-text-muted)] transition hover:text-[var(--color-text-base)] hover:underline"
              >
                {t("transactions.filters.reset")}
              </button>
            ) : null}
          </div>
        </div>

        {hasActiveFilters ? (
          <div
            data-testid="active-filter-chips"
            className="flex flex-wrap items-center gap-2"
            aria-label={t("transactions.filters.activeCount", { count: activeFilterCount })}
          >
            <span className="sr-only">{t("transactions.filters.activeCount", { count: activeFilterCount })}</span>
            {activeFilterChoice !== "all" || activeFrom || activeTo ? (
              <div className="inline-flex items-center rounded-full border border-[var(--color-border-default)] bg-[var(--color-surface-default)] text-xs font-semibold text-[var(--color-text-base)] shadow-xs overflow-hidden transition hover:border-[var(--color-border-strong)]">
                <button
                  type="button"
                  onClick={() => setShowFilterModal(true)}
                  className="inline-flex items-center pl-3 pr-2 py-1 hover:bg-[var(--color-surface-muted)] transition"
                  title={t("transactions.filters.editFilter", {
                    name:
                      activeFilterChoice === "1m"
                        ? t("filters.last1Month")
                        : activeFilterChoice === "3m"
                          ? t("filters.last3Months")
                          : `${activeFrom || "…"} – ${activeTo || "…"}`,
                  })}
                >
                  {activeFilterChoice === "1m"
                    ? t("filters.last1Month")
                    : activeFilterChoice === "3m"
                      ? t("filters.last3Months")
                      : `${activeFrom || "…"} – ${activeTo || "…"}`}
                </button>
                <span className="w-px h-3.5 bg-[var(--color-border-default)] shrink-0" aria-hidden="true" />
                <button
                  type="button"
                  onClick={() => removeFilter("date")}
                  className="flex h-6 w-6 items-center justify-center text-[var(--color-text-muted)] hover:bg-red-500/10 hover:text-red-600 transition"
                  aria-label={t("transactions.filters.removeFilter", {
                    name: t(`filters.${activeFilterChoice === "1m" ? "last1Month" : activeFilterChoice === "3m" ? "last3Months" : "customRange"}`),
                  })}
                  title={t("transactions.filters.removeFilter", {
                    name: t(`filters.${activeFilterChoice === "1m" ? "last1Month" : activeFilterChoice === "3m" ? "last3Months" : "customRange"}`),
                  })}
                >
                  <X className="h-3 w-3 stroke-[2.5]" />
                </button>
              </div>
            ) : null}
            {historyQuery.trim() ? (
              <div className="inline-flex items-center rounded-full border border-[var(--color-border-default)] bg-[var(--color-surface-default)] text-xs font-semibold text-[var(--color-text-base)] shadow-xs overflow-hidden transition hover:border-[var(--color-border-strong)]">
                <button
                  type="button"
                  onClick={() => {
                    const inputEl = document.querySelector<HTMLInputElement>('input[placeholder*="' + t("transactions.search.placeholder") + '"]');
                    inputEl?.focus();
                  }}
                  className="inline-flex items-center pl-3 pr-2 py-1 hover:bg-[var(--color-surface-muted)] transition"
                  title={t("transactions.filters.editFilter", { name: historyQuery.trim() })}
                >
                  {t("transactions.filters.searchQuery", { query: historyQuery.trim() })}
                </button>
                <span className="w-px h-3.5 bg-[var(--color-border-default)] shrink-0" aria-hidden="true" />
                <button
                  type="button"
                  onClick={() => removeFilter("query")}
                  className="flex h-6 w-6 items-center justify-center text-[var(--color-text-muted)] hover:bg-red-500/10 hover:text-red-600 transition"
                  aria-label={t("transactions.filters.removeFilter", { name: historyQuery.trim() })}
                  title={t("transactions.filters.removeFilter", { name: historyQuery.trim() })}
                >
                  <X className="h-3 w-3 stroke-[2.5]" />
                </button>
              </div>
            ) : null}
            {activeType ? (
              <div className="inline-flex items-center rounded-full border border-[var(--color-border-default)] bg-[var(--color-surface-default)] text-xs font-semibold text-[var(--color-text-base)] shadow-xs overflow-hidden transition hover:border-[var(--color-border-strong)]">
                <button
                  type="button"
                  onClick={() => setShowFilterModal(true)}
                  className="inline-flex items-center pl-3 pr-2 py-1 hover:bg-[var(--color-surface-muted)] transition"
                  title={t("transactions.filters.editFilter", { name: t(`transactions.types.${activeType}`) })}
                >
                  {t(`transactions.types.${activeType}`)}
                </button>
                <span className="w-px h-3.5 bg-[var(--color-border-default)] shrink-0" aria-hidden="true" />
                <button
                  type="button"
                  onClick={() => removeFilter("type")}
                  className="flex h-6 w-6 items-center justify-center text-[var(--color-text-muted)] hover:bg-red-500/10 hover:text-red-600 transition"
                  aria-label={t("transactions.filters.removeFilter", { name: t(`transactions.types.${activeType}`) })}
                  title={t("transactions.filters.removeFilter", { name: t(`transactions.types.${activeType}`) })}
                >
                  <X className="h-3 w-3 stroke-[2.5]" />
                </button>
              </div>
            ) : null}
            {activeAccountId ? (
              <div className="inline-flex items-center rounded-full border border-[var(--color-border-default)] bg-[var(--color-surface-default)] text-xs font-semibold text-[var(--color-text-base)] shadow-xs overflow-hidden transition hover:border-[var(--color-border-strong)]">
                <button
                  type="button"
                  onClick={() => setShowFilterModal(true)}
                  className="inline-flex items-center pl-3 pr-2 py-1 hover:bg-[var(--color-surface-muted)] transition"
                  title={t("transactions.filters.editFilter", { name: accountName(activeAccountId) })}
                >
                  {accountName(activeAccountId)}
                </button>
                <span className="w-px h-3.5 bg-[var(--color-border-default)] shrink-0" aria-hidden="true" />
                <button
                  type="button"
                  onClick={() => removeFilter("account")}
                  className="flex h-6 w-6 items-center justify-center text-[var(--color-text-muted)] hover:bg-red-500/10 hover:text-red-600 transition"
                  aria-label={t("transactions.filters.removeFilter", { name: accountName(activeAccountId) })}
                  title={t("transactions.filters.removeFilter", { name: accountName(activeAccountId) })}
                >
                  <X className="h-3 w-3 stroke-[2.5]" />
                </button>
              </div>
            ) : null}
            {activeCategoryId && activeType !== "transfer" ? (
              <div className="inline-flex items-center rounded-full border border-[var(--color-border-default)] bg-[var(--color-surface-default)] text-xs font-semibold text-[var(--color-text-base)] shadow-xs overflow-hidden transition hover:border-[var(--color-border-strong)]">
                <button
                  type="button"
                  onClick={() => setShowFilterModal(true)}
                  className="inline-flex items-center pl-3 pr-2 py-1 hover:bg-[var(--color-surface-muted)] transition"
                  title={t("transactions.filters.editFilter", { name: categoryName(activeCategoryId) })}
                >
                  {categoryName(activeCategoryId)}
                </button>
                <span className="w-px h-3.5 bg-[var(--color-border-default)] shrink-0" aria-hidden="true" />
                <button
                  type="button"
                  onClick={() => removeFilter("category")}
                  className="flex h-6 w-6 items-center justify-center text-[var(--color-text-muted)] hover:bg-red-500/10 hover:text-red-600 transition"
                  aria-label={t("transactions.filters.removeFilter", { name: categoryName(activeCategoryId) })}
                  title={t("transactions.filters.removeFilter", { name: categoryName(activeCategoryId) })}
                >
                  <X className="h-3 w-3 stroke-[2.5]" />
                </button>
              </div>
            ) : null}
            <button
              type="button"
              onClick={clearAllFilters}
              className="inline-flex items-center rounded-full px-2 py-1 text-xs font-semibold text-[var(--color-text-muted)] hover:text-[var(--color-text-strong)] hover:underline"
            >
              {t("transactions.filters.clearAll")}
            </button>
          </div>
        ) : null}

        {displayError ? <ErrorState title={displayError} /> : null}

        {loading && transactions.length === 0 ? <LoadingState label={t("common.loading")} /> : null}

        {isFetching && transactions.length > 0 ? (
          <div className="flex items-center justify-end gap-2 text-xs text-[var(--color-text-muted)]" role="status">
            <span className="h-3 w-3 animate-spin rounded-full border border-[var(--color-border-strong)]/40 border-t-[var(--color-primary-700)]" aria-hidden="true" />
            {t("common.loading")}
          </div>
        ) : null}

        {!loading && transactions.length === 0 && !displayError ? (
          <EmptyState
            title={hasActiveFilters ? t("transactions.empty.noMatches") : t("transactions.noData")}
            description={hasActiveFilters ? t("transactions.empty.noMatchesDesc") : t("transactions.description")}
          />
        ) : null}

        {transactions.length > 0 ? (
          <div className="overflow-hidden rounded-[18px] border border-[var(--color-border-subtle)] bg-[var(--color-surface-default)] shadow-[var(--shadow-soft)]">
            {groupedTransactions.map(([dateKey, items], groupIndex) => (
              <section key={dateKey}>
                <div
                  className={`flex items-center justify-between px-4 pb-2 pt-4 md:px-6 ${groupIndex > 0 ? "border-t border-[var(--color-border-subtle)]" : ""}`}
                >
                  <div>
                    <p className="label-lg text-[var(--color-text-muted)]">{dateGroupLabel(dateKey)}</p>
                    <p className="supporting-text mt-0.5 text-[var(--color-text-muted)]">
                      {t("transactions.list.countLabel", { count: items.length })}
                    </p>
                  </div>
                  <div className="flex flex-wrap justify-end gap-x-3 gap-y-1 text-[13px] font-bold">
                    {summarizeVisibleTransactions(items).map((summary) => (
                      <span key={summary.currency} className="inline-flex items-center gap-2 tabular-nums">
                        {summary.income > 0 ? (
                          <span className="text-[var(--color-success-600)]">
                            +{formatMoney(summary.income, summary.currency, { locale: defaultLocale })}
                          </span>
                        ) : null}
                        {summary.expense > 0 ? (
                          <span className="text-[var(--color-error-700)]">
                            -{formatMoney(summary.expense, summary.currency, { locale: defaultLocale })}
                          </span>
                        ) : null}
                      </span>
                    ))}
                  </div>
                </div>

                <div>
                  {items.map((txn) => {
                    const fromAcc = accountName(txn.accountId);
                    const toAcc = accountName(txn.toAccountId);
                    const transferDirection = `${fromAcc} → ${toAcc}`;
                    const title =
                      txn.note?.trim() ||
                      txn.counterpartyName?.trim() ||
                      (txn.type === "transfer"
                        ? transferDirection
                        : categoryName(txn.categoryId));

                    const postingStatusLabel = getPostingStatusLabel(txn.postingStatus, {
                      posted: t("transactions.review.statusPosted") || "Posted",
                      pending: t("transactions.review.statusPending") || "Pending",
                    });

                    const isConvertedTransfer = txn.originKind === "account_deletion_transfer";
                    const originDirectionText = isConvertedTransfer
                      ? txn.originTransferDirection === "in"
                        ? t("transactions.convertedTransfer.fromDeletedWallet", {
                            name: txn.originAccountName || "—",
                          })
                        : t("transactions.convertedTransfer.toDeletedWallet", {
                            name: txn.originAccountName || "—",
                          })
                      : null;

                    const subtitle =
                      txn.type === "transfer"
                        ? (title === transferDirection
                            ? [t("transactions.types.transfer"), postingStatusLabel]
                            : [t("transactions.types.transfer"), transferDirection, postingStatusLabel]
                          )
                            .filter(Boolean)
                            .join(" · ")
                        : isConvertedTransfer
                          ? [originDirectionText, accountName(txn.accountId), postingStatusLabel]
                              .filter(Boolean)
                              .join(" · ")
                          : [categoryName(txn.categoryId), accountName(txn.accountId), postingStatusLabel]
                              .filter(Boolean)
                              .join(" · ");

                    const amountPrefix = txn.type === "income" ? "+" : txn.type === "transfer" ? "" : "-";
                    const TypeIcon = getTransactionTypeIcon(txn.type);
                    const itemCurrency = txn.currency || accountCurrency(txn.accountId) || "VND";
                    const formattedSignedAmount = `${amountPrefix}${formatMoney(
                      Math.abs(txn.amount ?? 0),
                      itemCurrency,
                      { locale: defaultLocale },
                    )}`;

                    return (
                      <TransactionRow
                        key={txn.transactionId}
                        tone={txn.type}
                        leading={<TypeIcon className="h-5 w-5" strokeWidth={2.25} />}
                        title={title}
                        badge={
                          <div className="inline-flex items-center gap-1.5">
                            <TransactionSourceBadge source={txn.source} />
                            <ConvertedTransferBadge
                              originKind={txn.originKind}
                              originTransferDirection={txn.originTransferDirection}
                              originAccountName={txn.originAccountName}
                            />
                          </div>
                        }
                        subtitle={subtitle}
                        amount={formattedSignedAmount}
                        amountMeta={txn.txnDate ? parseDateKey(txn.txnDate).toLocaleDateString(defaultLocale) : "—"}
                        ariaLabel={t("transactions.review.openItem", {
                          title,
                          amount: formattedSignedAmount,
                        })}
                        onActivate={() => {
                          setReviewTxn(txn);
                          setReviewOpen(true);
                        }}
                        className="border-b border-[var(--color-border-subtle)] px-4 last:border-b-0 md:px-6"
                        actions={
                          <button
                            type="button"
                            onClick={() => setPendingDeleteTxn(txn)}
                            className="inline-flex h-8 w-8 items-center justify-center rounded-[8px] text-[var(--color-text-muted)] transition hover:bg-[var(--color-surface-muted)] hover:text-[var(--color-error-700)]"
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
          <div className="flex items-center justify-center gap-3 rounded-[16px] border border-[var(--color-border-subtle)] bg-[var(--color-surface-default)] px-4 py-3">
            <button
              type="button"
              onClick={() => {
                const nextPage = Math.max(0, page - 1);
                setPage(nextPage);
                const compatibleCategoryId = getCompatibleCategoryId(categories, activeCategoryId, activeType);
                const nextUrl = buildTransactionsUrl({
                  page: nextPage,
                  size: pageSize,
                  from: activeFrom,
                  to: activeTo,
                  accountId: activeAccountId,
                  categoryId: compatibleCategoryId,
                  type: activeType,
                  query: historyQuery,
                });
                router.replace(nextUrl, { scroll: false });
                navigationState.setFilters(filterStatePath, {
                  activeFilterChoice,
                  activeFrom,
                  activeTo,
                  activeType,
                  activeAccountId,
                  activeCategoryId: compatibleCategoryId,
                  historyQuery,
                  page: nextPage,
                  pageSize,
                });
              }}
              disabled={page === 0 || loading}
              aria-label={t("transactions.pagination.prev")}
              className="inline-flex h-9 w-9 items-center justify-center rounded-[10px] border border-[var(--color-border-default)] bg-[var(--color-surface-default)] text-[var(--color-text-base)] transition hover:border-[var(--color-border-strong)] hover:bg-[var(--color-surface-muted)] disabled:cursor-not-allowed disabled:opacity-40"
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
                const nextPage = Math.min(maxPage, page + 1);
                setPage(nextPage);
                const compatibleCategoryId = getCompatibleCategoryId(categories, activeCategoryId, activeType);
                const nextUrl = buildTransactionsUrl({
                  page: nextPage,
                  size: pageSize,
                  from: activeFrom,
                  to: activeTo,
                  accountId: activeAccountId,
                  categoryId: compatibleCategoryId,
                  type: activeType,
                  query: historyQuery,
                });
                router.replace(nextUrl, { scroll: false });
                navigationState.setFilters(filterStatePath, {
                  activeFilterChoice,
                  activeFrom,
                  activeTo,
                  activeType,
                  activeAccountId,
                  activeCategoryId: compatibleCategoryId,
                  historyQuery,
                  page: nextPage,
                  pageSize,
                });
              }}
              disabled={loading || (page + 1) * pageSize >= total}
              aria-label={t("transactions.pagination.next")}
              className="inline-flex h-9 w-9 items-center justify-center rounded-[10px] border border-[var(--color-border-default)] bg-[var(--color-surface-default)] text-[var(--color-text-base)] transition hover:border-[var(--color-border-strong)] hover:bg-[var(--color-surface-muted)] disabled:cursor-not-allowed disabled:opacity-40"
            >
              <ChevronRight className="h-4 w-4" />
            </button>
          </div>
        ) : null}
      </div>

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
            <div className="fixed inset-0 bg-black/40 backdrop-blur-xs" aria-hidden="true" />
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
              <Dialog.Panel className="relative w-full max-w-md rounded-2xl border border-[var(--color-border-default)] bg-[var(--color-surface-default)] p-6 shadow-xl">
                <button
                  type="button"
                  onClick={() => setPendingDeleteTxn(null)}
                  className="absolute top-5 right-5 flex h-9 w-9 items-center justify-center rounded-full border border-[var(--color-border-subtle)] bg-[var(--color-surface-muted)] text-[var(--color-text-muted)] hover:bg-[var(--color-border-default)] hover:text-[var(--color-text-strong)] transition active:scale-95"
                  title={t("common.close") || "Close"}
                  aria-label={t("common.close") || "Close"}
                >
                  <X className="h-4 w-4 stroke-[2.5]" />
                </button>

                <div className="flex items-start gap-3.5">
                  <div className="flex h-11 w-11 shrink-0 items-center justify-center rounded-2xl border border-red-200/60 bg-red-50 text-red-600">
                    <Trash2 className="h-5 w-5 stroke-[2]" />
                  </div>
                  <div className="flex-1 pr-8">
                    <Dialog.Title className="text-lg font-bold text-[var(--color-text-strong)]">
                      {t("transactions.confirm.deleteTitle")}
                    </Dialog.Title>
                    <Dialog.Description className="mt-1 text-sm text-[var(--color-text-muted)]">
                      {t("transactions.confirm.deleteDescription")}
                    </Dialog.Description>
                  </div>
                </div>

                {pendingDeleteTxn ? (
                  <div className="mt-4 rounded-xl border border-[var(--color-border-subtle)] bg-[var(--color-surface-muted)]/60 p-3.5 space-y-2">
                    <div className="flex items-baseline justify-between gap-3">
                      <span className="font-semibold text-sm text-[var(--color-text-strong)] truncate">
                        {pendingDeleteTxn.note?.trim() ||
                          pendingDeleteTxn.counterpartyName?.trim() ||
                          (pendingDeleteTxn.type === "transfer"
                            ? `${accountName(pendingDeleteTxn.accountId)} → ${accountName(pendingDeleteTxn.toAccountId)}`
                            : categoryName(pendingDeleteTxn.categoryId) || accountName(pendingDeleteTxn.accountId))}
                      </span>
                      <span
                        className={`text-base font-bold tabular-nums shrink-0 ${
                          pendingDeleteTxn.type === "income"
                            ? "text-[var(--color-success-600)]"
                            : pendingDeleteTxn.type === "transfer"
                              ? "text-[var(--color-primary-600)]"
                              : "text-[var(--color-error-700)]"
                        }`}
                      >
                        {pendingDeleteTxn.type === "income" ? "+" : pendingDeleteTxn.type === "transfer" ? "" : "-"}
                        {formatMoney(
                          Math.abs(pendingDeleteTxn.amount ?? 0),
                          pendingDeleteTxn.currency || accountCurrency(pendingDeleteTxn.accountId) || "VND",
                          { locale: defaultLocale },
                        )}
                      </span>
                    </div>
                    <div className="flex flex-wrap items-center gap-x-2.5 gap-y-1 text-xs text-[var(--color-text-muted)]">
                      <span>{pendingDeleteTxn.txnDate}</span>
                      <span>•</span>
                      <span>{accountName(pendingDeleteTxn.accountId)}</span>
                      {pendingDeleteTxn.categoryId && pendingDeleteTxn.type !== "transfer" ? (
                        <>
                          <span>•</span>
                          <span className="inline-flex items-center rounded-md bg-[var(--color-surface-default)] px-1.5 py-0.5 font-medium border border-[var(--color-border-subtle)]">
                            {categoryName(pendingDeleteTxn.categoryId)}
                          </span>
                        </>
                      ) : null}
                    </div>
                  </div>
                ) : null}

                <div className="mt-5 flex justify-end gap-3">
                  <button
                    type="button"
                    onClick={() => setPendingDeleteTxn(null)}
                    className="rounded-lg border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-4 py-2 text-sm font-semibold text-[var(--color-text-base)] hover:bg-[var(--color-surface-muted)] transition"
                  >
                    {t("common.cancel")}
                  </button>
                  <button
                    type="button"
                    onClick={confirmDelete}
                    disabled={deleteMutation.isPending}
                    className="inline-flex items-center gap-1.5 rounded-lg bg-[var(--color-error-700)] px-4 py-2 text-sm font-semibold text-white hover:bg-[var(--color-error-800)] disabled:opacity-50 transition shadow-xs"
                  >
                    <Trash2 className="h-4 w-4" />
                    <span>{t("transactions.confirm.deleteAction")}</span>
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
                <Dialog.Panel className="w-full max-w-lg rounded-2xl border border-[var(--color-border-default)] bg-[var(--color-surface-default)] p-6 shadow-xl">
                  <div className="flex items-start justify-between gap-4">
                    <div>
                      <Dialog.Title className="text-lg font-bold text-[var(--color-text-strong)]">
                        {t("transactions.filters.title")}
                      </Dialog.Title>
                      <Dialog.Description className="text-sm text-[var(--color-text-muted)]">
                        {t("transactions.filters.description")}
                      </Dialog.Description>
                    </div>
                    <button
                      type="button"
                      onClick={() => setShowFilterModal(false)}
                      aria-label={t("common.close") || "Close"}
                      title={t("common.close") || "Close"}
                      className="flex h-9 w-9 shrink-0 items-center justify-center rounded-full border border-[var(--color-border-subtle)] bg-[var(--color-surface-muted)] text-[var(--color-text-muted)] transition hover:bg-[var(--color-border-default)] hover:text-[var(--color-text-strong)] focus-visible:outline-none focus-visible:ring-4 focus-visible:ring-[var(--focus-ring)] active:scale-95"
                    >
                      <X className="h-4 w-4 stroke-[2.5]" aria-hidden="true" />
                    </button>
                  </div>

                  <div className="mt-4">
                    <TransactionsFilter
                      initialChoice={activeFilterChoice}
                      initialFrom={activeFrom}
                      initialTo={activeTo}
                      initialType={activeType}
                      initialCategoryId={activeCategoryId}
                      initialAccountId={activeAccountId}
                      onApply={({ choice, from, to, type, categoryId, accountId }) => {
                        const nextType = type;
                        const nextCategoryId = getCompatibleCategoryId(categories, categoryId, nextType);
                        let nextFrom = from;
                        let nextTo = to;
                        if (choice === "1m") {
                          nextFrom = shiftDateKey(currentDateInput(), -30);
                          nextTo = currentDateInput();
                        } else if (choice === "3m") {
                          nextFrom = shiftDateKey(currentDateInput(), -90);
                          nextTo = currentDateInput();
                        } else if (choice === "all") {
                          nextFrom = "";
                          nextTo = "";
                        }
                        setActiveFilterChoice(choice);
                        setActiveFrom(nextFrom);
                        setActiveTo(nextTo);
                        setActiveType(nextType);
                        setActiveCategoryId(nextCategoryId);
                        setActiveAccountId(accountId);
                        setPage(0);
                        setShowFilterModal(false);

                        const nextUrl = buildTransactionsUrl({
                          page: 0,
                          size: pageSize,
                          from: nextFrom,
                          to: nextTo,
                          accountId,
                          categoryId: nextCategoryId,
                          type: nextType,
                          query: historyQuery,
                        });
                        router.replace(nextUrl, { scroll: false });
                        navigationState.setFilters(filterStatePath, {
                          activeFilterChoice: choice,
                          activeFrom: nextFrom,
                          activeTo: nextTo,
                          activeType: nextType,
                          activeAccountId: accountId,
                          activeCategoryId: nextCategoryId,
                          historyQuery,
                          page: 0,
                          pageSize,
                        });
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
                <Dialog.Panel className="w-full max-w-3xl rounded-2xl border border-[var(--color-border-default)] bg-[var(--color-surface-default)] p-6 shadow-xl">
                  <Dialog.Title className="text-xl font-bold text-[var(--color-text-strong)]">
                    {editing ? t("transactions.editTitle") : t("transactions.new")}
                  </Dialog.Title>
                  <Dialog.Description className="text-sm text-[var(--color-text-muted)]">
                    {editing ? t("transactions.editDescription") : t("transactions.createDescription")}
                  </Dialog.Description>

                  <form className="mt-4 grid gap-4 md:grid-cols-2" onSubmit={handleSubmit}>
                    <label className="flex flex-col gap-2">
                      <span className="text-sm font-semibold text-[var(--color-text-strong)]">
                        {t("transactions.type") || t("transactions.modal.type")}
                      </span>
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
                        className="rounded-lg border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-3 py-2 text-[var(--color-text-strong)] shadow-sm outline-none focus:border-[var(--color-primary-400)] focus:ring-2 focus:ring-[var(--focus-ring)]"
                      >
                        {typeOptions.map((tOpt) => (
                          <option key={tOpt} value={tOpt}>
                            {tOpt}
                          </option>
                        ))}
                      </select>
                    </label>

                    <label className="flex flex-col gap-2">
                      <span className="text-sm font-semibold text-[var(--color-text-strong)]">
                        {t("transactions.account") || t("transactions.modal.account")}
                      </span>
                      <select
                        value={form.accountId}
                        onChange={(e) => {
                          const nextAccountId = e.target.value;
                          setForm((f) => ({
                            ...f,
                            accountId: nextAccountId,
                            currency: accountCurrency(nextAccountId) || "",
                            toAccountId: f.toAccountId === nextAccountId ? "" : f.toAccountId,
                          }));
                        }}
                        className="rounded-lg border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-3 py-2 text-[var(--color-text-strong)] shadow-sm outline-none focus:border-[var(--color-primary-400)] focus:ring-2 focus:ring-[var(--focus-ring)]"
                        required
                      >
                        <option value="">Select account</option>
                        {accounts
                          .filter((a) => !a.archivedAt || a.id === form.accountId)
                          .map((a) => (
                            <option key={a.id} value={a.id}>
                              {a.name}
                            </option>
                          ))}
                      </select>
                    </label>

                    {form.type === "transfer" && (
                      <label className="flex flex-col gap-2">
                        <span className="text-sm font-semibold text-[var(--color-text-strong)]">
                          {t("transactions.toAccount") || t("transactions.modal.toAccount")}
                        </span>
                        <select
                          value={form.toAccountId}
                          onChange={(e) => setForm((f) => ({ ...f, toAccountId: e.target.value }))}
                          className="rounded-lg border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-3 py-2 text-[var(--color-text-strong)] shadow-sm outline-none focus:border-[var(--color-primary-400)] focus:ring-2 focus:ring-[var(--focus-ring)]"
                        >
                          <option value="">{t("transactions.modal.toAccountPlaceholder")}</option>
                          {accounts
                            .filter((a) => a.id !== form.accountId && (!a.archivedAt || a.id === form.toAccountId))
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
                        <span className="text-sm font-semibold text-[var(--color-text-strong)]">
                          {t("transactions.category") || t("transactions.modal.category")}
                        </span>
                        <select
                          value={form.categoryId}
                          onChange={(e) => setForm((f) => ({ ...f, categoryId: e.target.value }))}
                          className="rounded-lg border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-3 py-2 text-[var(--color-text-strong)] shadow-sm outline-none focus:border-[var(--color-primary-400)] focus:ring-2 focus:ring-[var(--focus-ring)]"
                        >
                          <option value="">{t("transactions.modal.categoryPlaceholder")}</option>
                          {categories
                            .filter((c) =>
                              form.type === "income" ? c.type === "income" : c.type === "expense",
                            )
                            .map((c) => (
                              <option key={c.id} value={c.id}>
                                {c.name}
                              </option>
                            ))}
                        </select>
                      </label>
                    )}

                    <label className="flex flex-col gap-2">
                      <span className="text-sm font-semibold text-[var(--color-text-strong)]">
                        {t("transactions.amount") || t("transactions.modal.amount")}
                      </span>
                      <input
                        type="number"
                        step={
                          getMoneyFractionDigits("currency-default", accountCurrency(form.accountId)) === 0
                            ? "1"
                            : "0.01"
                        }
                        inputMode={
                          getMoneyFractionDigits("currency-default", accountCurrency(form.accountId)) === 0
                            ? "numeric"
                            : "decimal"
                        }
                        value={form.amount}
                        onChange={(e) => setForm((f) => ({ ...f, amount: e.target.value }))}
                        required
                        className="rounded-lg border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-3 py-2 text-[var(--color-text-strong)] shadow-sm outline-none focus:border-[var(--color-primary-400)] focus:ring-2 focus:ring-[var(--focus-ring)]"
                      />
                    </label>

                    <label className="flex flex-col gap-2">
                      <span className="text-sm font-semibold text-[var(--color-text-strong)]">
                        {t("transactions.currency")}
                      </span>
                      <div className="rounded-lg border border-[var(--color-border-default)] bg-[var(--color-surface-muted)] px-3 py-2 text-[var(--color-text-strong)] shadow-sm">
                        {accountCurrency(form.accountId) || "—"}
                      </div>
                    </label>

                    <label className="flex flex-col gap-2">
                      <span className="text-sm font-semibold text-[var(--color-text-strong)]">
                        {t("transactions.date") || t("transactions.modal.date")}
                      </span>
                      <input
                        type="date"
                        value={form.occurredAt}
                        onChange={(e) => setForm((f) => ({ ...f, occurredAt: e.target.value }))}
                        required
                        className="rounded-lg border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-3 py-2 text-[var(--color-text-strong)] shadow-sm outline-none focus:border-[var(--color-primary-400)] focus:ring-2 focus:ring-[var(--focus-ring)]"
                      />
                    </label>

                    <label className="flex flex-col gap-2 md:col-span-2">
                      <span className="text-sm font-semibold text-[var(--color-text-strong)]">
                        {t("transactions.note") || t("transactions.modal.note")}
                      </span>
                      <textarea
                        value={form.note}
                        onChange={(e) => setForm((f) => ({ ...f, note: e.target.value }))}
                        rows={3}
                        className="rounded-lg border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-3 py-2 text-[var(--color-text-strong)] shadow-sm outline-none focus:border-[var(--color-primary-400)] focus:ring-2 focus:ring-[var(--focus-ring)]"
                      />
                    </label>

                    {error && (
                      <div className="md:col-span-2 rounded-lg border border-[var(--color-error-200)] bg-[var(--color-error-50)] px-3 py-2 text-sm text-[var(--color-error-800)]">
                        {error}
                      </div>
                    )}

                    <div className="md:col-span-2 flex justify-end gap-3">
                      <button
                        type="button"
                        className="rounded-lg border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-4 py-2 text-sm font-semibold text-[var(--color-text-base)] hover:bg-[var(--color-surface-muted)]"
                        onClick={closeModal}
                      >
                        {t("common.cancel")}
                      </button>
                      <button
                        type="submit"
                        disabled={submitting}
                        className="rounded-lg bg-[var(--color-primary-800)] px-4 py-2 text-sm font-semibold text-[var(--color-text-inverse)] shadow-sm transition hover:bg-[var(--color-primary-900)] disabled:cursor-not-allowed disabled:opacity-70"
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

      <TransactionScopedReviewSurface
        isOpen={reviewOpen}
        onClose={() => {
          closeEdit();
          setReviewOpen(false);
          setReviewTxn(null);
        }}
        selectedTransaction={reviewTxn}
        transactions={transactions}
        onSelectTransaction={(txn) => setReviewTxn(txn)}
        editingTransaction={editing}
        editContent={
          editing ? (
            <TransactionEditorForm
              form={editForm}
              setForm={setEditForm}
              accounts={accounts}
              categories={categories}
              preserveCategoryId={editing.categoryId}
              errors={editErrors}
              errorMessage={editError}
              submitting={updateMutation.isPending}
              onSubmit={saveReviewEdit}
              onCancel={closeEdit}
              submitLabel={t("transactions.buttons.save")}
              submittingLabel={t("common.saving")}
            />
          ) : null
        }
        onEdit={openEdit}
        onDelete={(txn) => {
          closeEdit();
          setReviewOpen(false);
          setReviewTxn(null);
          setPendingDeleteTxn(txn);
        }}
        accountName={accountName}
        categoryName={categoryName}
        accountCurrency={accountCurrency}
      />
    </>
  );
}
