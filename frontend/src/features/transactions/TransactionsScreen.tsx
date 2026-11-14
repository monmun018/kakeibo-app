"use client";

import { FormEvent, useCallback, useMemo, useState, useSyncExternalStore } from "react";
import { usePathname, useRouter } from "next/navigation";
import { AddTransactionButton } from "../../components/add-transaction-button";
import { useI18n } from "../../components/i18n-provider";
import { useNotification } from "../../components/notification-provider";
import { TransactionScopedReviewSurface } from "./components/TransactionScopedReviewSurface";
import { TransactionEditorForm } from "./components/TransactionEditorForm";
import type { TransactionFormErrors, TransactionFormModel } from "./components/TransactionFormFields";
import {
  TransactionsDeleteDialog,
  TransactionsFilterDialog,
  TransactionsFormDialog,
  type TransactionLegacyFormState,
} from "./components/TransactionsDialogs";
import { TransactionsFeedList } from "./components/TransactionsFeedList";
import { TransactionsToolbar } from "./components/TransactionsToolbar";
import { useTransactionListFilters } from "./hooks/useTransactionListFilters";
import { currentDateInput, generateCommandKey, toEditorForm } from "./transaction-list-helpers";
import { navigationState } from "../../lib/navigation-state";
import { getMoneyFractionDigits } from "../../lib/money-format";
import { EmptyState, ErrorState, LoadingState } from "../../components/ui/empty-state";
import { usePageHeader } from "../../hooks/use-page-header";
import { extractErrorMessage } from "../../lib/api-error";
import { parseDateKey, shiftDateKey, toDateInputValue } from "../../lib/date-utils";
import { createTransactionFormSchema } from "../../lib/form-schemas";
import { type AccountOption, useAccounts } from "../accounts";
import { type CategoryOption, useCategories } from "../categories";
import { updateTransactionWithSourceUnlock } from "./source-unlock";
import { getTransaction } from "./api";
import {
  useCreateTransactionMutation,
  useDeleteTransactionMutation,
  useTransactions,
  useUpdateTransactionMutation,
} from "./queries";
import type { Transaction, TransactionMutationInput, TransactionType } from "./model";

const EMPTY_ACCOUNTS: AccountOption[] = [];
const EMPTY_CATEGORIES: CategoryOption[] = [];
const EMPTY_TRANSACTIONS: Transaction[] = [];

export function TransactionsScreen() {
  const router = useRouter();
  const pathname = usePathname();

  const { t, lang } = useI18n();
  const defaultLocale = lang === "ja" ? "ja-JP" : lang === "vi" ? "vi-VN" : "en-US";
  const notification = useNotification();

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
  const [pendingDeleteTxn, setPendingDeleteTxn] = useState<Transaction | null>(null);
  const [form, setForm] = useState<TransactionLegacyFormState>({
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

  const {
    highlightId,
    setHighlightId,
    page,
    pageSize,
    activeFilterChoice,
    activeFrom,
    activeTo,
    activeType,
    activeAccountId,
    activeCategoryId,
    historyQuery,
    historyInput,
    setHistoryInput,
    queryFilters,
    hasActiveFilters,
    activeFilterCount,
    handleSearchSubmit,
    resetAdvancedFilters,
    updateTypeFilter,
    removeFilter,
    handleClearSearch,
    clearAllFilters,
    applyAdvancedFilters,
    goToPage,
  } = useTransactionListFilters(categories);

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

  const updateWithSourceUnlock = (transactionId: string, data: TransactionMutationInput): Promise<unknown> =>
    updateTransactionWithSourceUnlock(
      (nextData) => updateMutation.mutateAsync({ transactionId, data: nextData }),
      data,
      (message) => window.confirm(message),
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
    [highlightId, transactions, loading, router, notification, setHighlightId],
  );
  useSyncExternalStore(
    subscribeHighlightLookup,
    () => null,
    () => null,
  );

  if (reviewTxn && !editing) {
    const updated = transactions.find((t) => t.transactionId === reviewTxn.transactionId);
    if (updated && updated !== reviewTxn) {
      setReviewTxn(updated);
    }
  }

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
  useSyncExternalStore(
    subscribeImportRedirect,
    () => null,
    () => null,
  );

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
  useSyncExternalStore(
    subscribeScrollRestoration,
    () => null,
    () => null,
  );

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
        if (
          field === "amount" ||
          field === "accountId" ||
          field === "toAccountId" ||
          field === "categoryId"
        ) {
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

  const totalPages = Math.max(1, Math.ceil(total / pageSize));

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
    [
      activeType,
      activeAccountId,
      activeCategoryId,
      activeFilterChoice,
      activeFrom,
      activeTo,
      historyQuery,
      pageSize,
      t,
    ],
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
        <TransactionsToolbar
          historyInput={historyInput}
          onHistoryInputChange={setHistoryInput}
          onSearchSubmit={handleSearchSubmit}
          onClearSearch={handleClearSearch}
          onOpenFilterModal={() => setShowFilterModal(true)}
          activeFilterCount={activeFilterCount}
          total={total}
          transactions={transactions}
          defaultLocale={defaultLocale}
          hasActiveFilters={hasActiveFilters}
          onResetAdvancedFilters={resetAdvancedFilters}
          activeFilterChoice={activeFilterChoice}
          activeFrom={activeFrom}
          activeTo={activeTo}
          historyQuery={historyQuery}
          activeType={activeType}
          activeAccountId={activeAccountId}
          activeCategoryId={activeCategoryId}
          accountName={accountName}
          categoryName={categoryName}
          onRemoveFilter={removeFilter}
          onClearAllFilters={clearAllFilters}
        />

        {displayError ? <ErrorState title={displayError} /> : null}

        {loading && transactions.length === 0 ? <LoadingState label={t("common.loading")} /> : null}

        {isFetching && transactions.length > 0 ? (
          <div
            className="flex items-center justify-end gap-2 text-xs text-[var(--color-text-muted)]"
            role="status"
          >
            <span
              className="h-3 w-3 animate-spin rounded-full border border-[var(--color-border-strong)]/40 border-t-[var(--color-primary-700)]"
              aria-hidden="true"
            />
            {t("common.loading")}
          </div>
        ) : null}

        {!loading && transactions.length === 0 && !displayError ? (
          <EmptyState
            title={hasActiveFilters ? t("transactions.empty.noMatches") : t("transactions.noData")}
            description={
              hasActiveFilters ? t("transactions.empty.noMatchesDesc") : t("transactions.description")
            }
          />
        ) : null}

        {transactions.length > 0 ? (
          <TransactionsFeedList
            groupedTransactions={groupedTransactions}
            dateGroupLabel={dateGroupLabel}
            defaultLocale={defaultLocale}
            accountName={accountName}
            categoryName={categoryName}
            accountCurrency={accountCurrency}
            onActivateTransaction={(txn) => {
              setReviewTxn(txn);
              setReviewOpen(true);
            }}
            onRequestDelete={(txn) => setPendingDeleteTxn(txn)}
            total={total}
            page={page}
            totalPages={totalPages}
            pageSize={pageSize}
            loading={loading}
            onPreviousPage={() => goToPage(Math.max(0, page - 1))}
            onNextPage={() => goToPage(Math.min(Math.max(0, Math.ceil(total / pageSize) - 1), page + 1))}
          />
        ) : null}
      </div>

      <TransactionsDeleteDialog
        pendingDeleteTxn={pendingDeleteTxn}
        onClose={() => setPendingDeleteTxn(null)}
        onConfirm={confirmDelete}
        deleting={deleteMutation.isPending}
        defaultLocale={defaultLocale}
        accountName={accountName}
        categoryName={categoryName}
        accountCurrency={accountCurrency}
      />

      <TransactionsFilterDialog
        open={showFilterModal}
        onClose={() => setShowFilterModal(false)}
        initialChoice={activeFilterChoice}
        initialFrom={activeFrom}
        initialTo={activeTo}
        initialType={activeType}
        initialCategoryId={activeCategoryId}
        initialAccountId={activeAccountId}
        onApply={(nextFilters) => {
          applyAdvancedFilters(nextFilters);
          setShowFilterModal(false);
        }}
      />

      <TransactionsFormDialog
        open={showModal}
        onClose={closeModal}
        editing={editing}
        form={form}
        setForm={setForm}
        accounts={accounts}
        categories={categories}
        accountCurrency={accountCurrency}
        error={error}
        submitting={submitting}
        onSubmit={handleSubmit}
      />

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
