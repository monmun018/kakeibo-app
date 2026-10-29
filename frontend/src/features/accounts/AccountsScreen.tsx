"use client";

import { Dialog, Transition } from "@headlessui/react";
import { Fragment, FormEvent, useMemo, useState } from "react";
import { useSearchParams } from "next/navigation";
import { Plus, Check } from "lucide-react";
import { useI18n } from "../../components/i18n-provider";
import { useNotification } from "../../components/notification-provider";
import { Skeleton } from "../../components/skeleton";
import { getCategoryIcon, ICON_OPTIONS } from "../../lib/category-icons";
import { extractErrorMessage } from "../../lib/api-error";
import { Button } from "../../components/button";
import { EmptyState } from "../../components/ui/empty-state";
import { SegmentedTabs } from "../../components/ui/segmented-tabs";
import { usePageHeader } from "../../hooks/use-page-header";
import { AccountCard, AddAccountCard } from "./components/AccountCard";
import { AccountDeletionModal } from "./components/AccountDeletionModal";
import { MoneyText } from "../../components/ui/money-text";
import {
  type Account,
  type AccountType,
  DEFAULT_ACCOUNT_COLOR,
  sanitizeAccountColor,
} from "./model";
import {
  useAccounts,
  useCreateAccountMutation,
  useUpdateAccountMutation,
  useDeleteAccountMutation,
  useArchiveAccountMutation,
  useUnarchiveAccountMutation,
} from "./queries";

const CURRENCY_OPTIONS = ["VND", "JPY", "USD"] as const;

const PROVIDER_OPTIONS = [
  { value: "", label: "なし (標準)" },
  { value: "101", label: "三菱UFJ銀行 (MUFG)" },
  { value: "102", label: "三井住友銀行 (SMBC)" },
  { value: "103", label: "みずほ銀行 (Mizuho)" },
  { value: "201", label: "Suica" },
  { value: "202", label: "PayPay" },
  { value: "301", label: "Paidy" },
] as const;

const ACCOUNT_COLORS = [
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

export function AccountsScreen() {
  const { t } = useI18n();
  const notification = useNotification();

  const [statusFilter, setStatusFilter] = useState<"active" | "archived" | "all">("active");
  const [activeFilter, setActiveFilter] = useState<"all" | "cash" | "bank" | "card" | "ewallet">("all");
  const [error, setError] = useState<string | null>(null);
  const [showModal, setShowModal] = useState(false);
  const [editing, setEditing] = useState<Account | null>(null);
  const [deletingAccount, setDeletingAccount] = useState<Account | null>(null);

  const { data: accounts = [], isLoading: loading, error: queryError } = useAccounts("all");
  const createAccountMutation = useCreateAccountMutation();
  const updateAccountMutation = useUpdateAccountMutation();
  const deleteAccountMutation = useDeleteAccountMutation();
  const archiveAccountMutation = useArchiveAccountMutation();
  const unarchiveAccountMutation = useUnarchiveAccountMutation();

  const searchParams = useSearchParams();
  const [form, setForm] = useState<{
    name: string;
    type: AccountType;
    currency: string;
    startingBalance: string;
    icon: string;
    color: string;
    providerCode?: number | null;
  }>({
    name: "",
    type: "cash",
    currency: "VND",
    startingBalance: "0",
    icon: "wallet",
    color: DEFAULT_ACCOUNT_COLOR,
    providerCode: null,
  });

  const searchParamsKey = searchParams ? searchParams.toString() : null;
  const [prevSearchParamsKey, setPrevSearchParamsKey] = useState<string | null>(null);
  if (searchParams && searchParamsKey !== prevSearchParamsKey) {
    setPrevSearchParamsKey(searchParamsKey);
    const shouldCreate =
      searchParams.get("create") === "1" ||
      searchParams.get("create") === "true" ||
      Boolean(searchParams.get("providerCode")) ||
      Boolean(searchParams.get("provider"));

    if (shouldCreate) {
      const rawProvider = searchParams.get("providerCode") || searchParams.get("provider");
      let providerCode: number | null = null;
      if (rawProvider) {
        if (rawProvider.toLowerCase() === "mufg" || rawProvider === "101") {
          providerCode = 101;
        } else if (!Number.isNaN(Number(rawProvider))) {
          providerCode = Number(rawProvider);
        }
      }

      const defaultName = searchParams.get("name") || (providerCode === 101 ? "三菱UFJ銀行" : "");
      const defaultType = (searchParams.get("type") as AccountType) || (providerCode === 101 ? "bank" : "cash");
      const defaultCurrency = searchParams.get("currency") || (providerCode === 101 ? "JPY" : "VND");

      setEditing(null);
      setForm({
        name: defaultName,
        type: defaultType,
        currency: defaultCurrency,
        startingBalance: "0",
        icon: providerCode === 101 ? "landmark" : "wallet",
        color: providerCode === 101 ? "#ef4444" : DEFAULT_ACCOUNT_COLOR,
        providerCode,
      });
      setError(null);
      setShowModal(true);
    }
  }

  const submitting = createAccountMutation.isPending || updateAccountMutation.isPending;

  const openCreate = () => {
    setEditing(null);
    setForm({
      name: "",
      type: "cash",
      currency: "VND",
      startingBalance: "0",
      icon: "wallet",
      color: DEFAULT_ACCOUNT_COLOR,
      providerCode: null,
    });
    setError(null);
    setShowModal(true);
  };

  const openEdit = (account: Account) => {
    setEditing(account);
    setForm({
      name: account.name || "",
      type: account.type || "cash",
      currency: account.currency || "VND",
      startingBalance: account.startingBalance !== undefined ? String(account.startingBalance) : "0",
      icon: account.icon || "wallet",
      color: sanitizeAccountColor(account.color),
      providerCode: account.providerCode ?? null,
    });
    setError(null);
    setShowModal(true);
  };

  const closeModal = () => {
    setShowModal(false);
    setEditing(null);
    setError(null);
  };

  const handleSubmit = async (e: FormEvent) => {
    e.preventDefault();
    setError(null);
    const body = {
      name: form.name.trim(),
      type: form.type,
      currency: form.currency.trim().toUpperCase(),
      startingBalance: Number(form.startingBalance || 0),
      icon: form.icon.trim() || "wallet",
      color: sanitizeAccountColor(form.color),
      providerCode: form.providerCode ? Number(form.providerCode) : null,
    };
    if (!body.name) {
      setError(t("accountsPage.errors.nameRequired"));
      return;
    }
    if (!body.currency) {
      setError(t("accountsPage.errors.currencyRequired"));
      return;
    }
    try {
      if (editing) {
        await updateAccountMutation.mutateAsync({ id: editing.id, data: body });
      } else {
        await createAccountMutation.mutateAsync(body);
      }
      closeModal();
      notification.success(editing ? t("accountsPage.status.updated") : t("accountsPage.status.created"));
    } catch (err: any) {
      setError(extractErrorMessage(err, t) || t("accountsPage.errors.save"));
    }
  };

  const handleArchive = async (account: Account) => {
    if (!confirm(t("accountsPage.confirmArchive").replace("%s", account.name))) return;
    setError(null);
    try {
      await archiveAccountMutation.mutateAsync(account.id);
      notification.success(t("accountsPage.status.archived"));
    } catch (err: any) {
      setError(extractErrorMessage(err, t) || t("accountsPage.errors.save"));
    }
  };

  const handleUnarchive = async (account: Account) => {
    if (!confirm(t("accountsPage.confirmUnarchive").replace("%s", account.name))) return;
    setError(null);
    try {
      await unarchiveAccountMutation.mutateAsync(account.id);
      notification.success(t("accountsPage.status.unarchived"));
    } catch (err: any) {
      setError(extractErrorMessage(err, t) || t("accountsPage.errors.save"));
    }
  };

  const handleDelete = (account: Account) => {
    setError(null);
    setDeletingAccount(account);
  };

  const balancesByCurrency = useMemo(() => {
    const active: Record<string, number> = {};
    const archived: Record<string, number> = {};
    for (const acc of accounts) {
      const bal = acc.currentBalance ?? acc.startingBalance ?? 0;
      const curr = acc.currency || "VND";
      if (acc.archivedAt) {
        archived[curr] = (archived[curr] || 0) + bal;
      } else {
        active[curr] = (active[curr] || 0) + bal;
      }
    }
    return { active, archived };
  }, [accounts]);

  const filteredAccounts = useMemo(() => {
    return accounts.filter((account) => {
      // Step 1: Filter by status
      if (statusFilter === "active" && account.archivedAt) return false;
      if (statusFilter === "archived" && !account.archivedAt) return false;
      // Step 2: Filter by type
      if (activeFilter !== "all" && account.type !== activeFilter) return false;
      return true;
    });
  }, [accounts, statusFilter, activeFilter]);

  const statusFilterOptions = [
    { value: "active" as const, label: t("accountsPage.statusTabs.active") },
    { value: "archived" as const, label: t("accountsPage.statusTabs.archived") },
    { value: "all" as const, label: t("accountsPage.statusTabs.all") },
  ];

  const filterOptions = [
    { value: "all" as const, label: t("accountsPage.filters.all") },
    { value: "cash" as const, label: t("accountsPage.filters.cash") },
    { value: "bank" as const, label: t("accountsPage.filters.bank") },
    { value: "card" as const, label: t("accountsPage.filters.card") },
    { value: "ewallet" as const, label: t("accountsPage.filters.ewallet") },
  ];

  usePageHeader(
    {
      title: t("nav.accounts"),
      actions: (
        <button
          type="button"
          onClick={openCreate}
          className="inline-flex h-10 w-10 shrink-0 items-center justify-center gap-1.5 whitespace-nowrap rounded-[12px] bg-[var(--color-primary-800)] text-sm font-semibold text-[var(--color-text-inverse)] shadow-[var(--shadow-button-primary)] transition hover:bg-[var(--color-primary-900)] sm:w-auto sm:px-4"
        >
          <Plus className="h-4 w-4 shrink-0" />
          <span className="hidden sm:inline">{t("accountsPage.newAccount")}</span>
        </button>
      ),
    },
    [t],
  );

  const displayError =
    error || (queryError ? extractErrorMessage(queryError, t) || t("accountsPage.errors.load") : null);

  return (
    <div className="mx-auto w-full max-w-7xl space-y-4">
      <div className="flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between">
        <SegmentedTabs
          value={statusFilter}
          onChange={(val) => setStatusFilter(val as typeof statusFilter)}
          options={statusFilterOptions}
        />
        <SegmentedTabs
          value={activeFilter}
          onChange={(val) => setActiveFilter(val as typeof activeFilter)}
          options={filterOptions}
        />
      </div>

      <div className="flex flex-wrap items-center gap-6 rounded-[16px] border border-[var(--color-border-subtle)] bg-[var(--color-surface-default)] px-5 py-3 shadow-[var(--shadow-soft)]">
        <div>
          <span className="text-xs font-medium text-[var(--color-text-muted)]">
            {t("accountsPage.balanceSummary.activeTotal")}
          </span>
          <div className="flex flex-wrap gap-3 font-semibold text-[var(--color-text-strong)]">
            {Object.keys(balancesByCurrency.active).length === 0 ? (
              <span>0</span>
            ) : (
              Object.entries(balancesByCurrency.active).map(([curr, amt]) => (
                <MoneyText key={curr} value={amt} currency={curr} />
              ))
            )}
          </div>
        </div>
        {(statusFilter === "archived" || statusFilter === "all") &&
        Object.keys(balancesByCurrency.archived).length > 0 ? (
          <div className="border-l border-[var(--color-border-subtle)] pl-6">
            <span className="text-xs font-medium text-[var(--color-text-muted)]">
              {t("accountsPage.balanceSummary.archivedTotal")}
            </span>
            <div className="flex flex-wrap gap-3 font-medium text-[var(--color-text-muted)]">
              {Object.entries(balancesByCurrency.archived).map(([curr, amt]) => (
                <MoneyText key={curr} value={amt} currency={curr} />
              ))}
            </div>
          </div>
        ) : null}
      </div>

      {displayError ? (
        <div className="rounded-[16px] border border-[var(--color-error-200)] bg-[var(--color-error-50)] px-4 py-3 text-sm text-[var(--color-error-800)]">
          {displayError}
        </div>
      ) : null}

      {loading && filteredAccounts.length === 0 ? (
        <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3 xl:grid-cols-4">
          {Array.from({ length: 4 }).map((_, idx) => (
            <div
              key={idx}
              className="flex min-h-[160px] flex-col justify-between rounded-[18px] border border-[var(--color-border-subtle)] bg-[var(--color-surface-default)] p-5 shadow-[var(--shadow-soft)]"
            >
              <div className="flex items-center gap-3">
                <Skeleton className="h-10 w-10 rounded-[12px]" />
                <div className="space-y-1.5">
                  <Skeleton className="h-4 w-24" />
                  <Skeleton className="h-3 w-16" />
                </div>
              </div>
              <div className="border-t border-[var(--color-border-subtle)] pt-3">
                <Skeleton className="h-6 w-28" />
              </div>
            </div>
          ))}
        </div>
      ) : null}

      {!loading && filteredAccounts.length === 0 ? (
        <div className="overflow-hidden rounded-[18px] border border-[var(--color-border-subtle)] bg-[var(--color-surface-default)] p-8 shadow-[var(--shadow-soft)]">
          <EmptyState
            title={t("transactions.noData")}
            description={t("accountsPage.description")}
            action={
              statusFilter !== "archived" ? (
                <Button variant="primary" onClick={openCreate}>
                  {t("accountsPage.newAccount")}
                </Button>
              ) : undefined
            }
          />
        </div>
      ) : null}

      {filteredAccounts.length > 0 ? (
        <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3 xl:grid-cols-4">
          {filteredAccounts.map((account) => (
            <AccountCard
              key={account.id}
              account={account}
              onEdit={openEdit}
              onDelete={handleDelete}
              onArchive={handleArchive}
              onUnarchive={handleUnarchive}
            />
          ))}
          {statusFilter !== "archived" ? <AddAccountCard onClick={openCreate} /> : null}
        </div>
      ) : null}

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
            <div
              className="fixed inset-0 bg-[color-mix(in_oklab,var(--color-neutral-900)_40%,transparent)]"
              aria-hidden="true"
            />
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
                <Dialog.Panel className="w-full max-w-lg rounded-[18px] border border-[var(--color-border-subtle)] bg-[var(--color-surface-default)] p-6 shadow-xl">
                  <Dialog.Title className="text-[18px] font-extrabold tracking-[var(--tracking-medium)] text-[var(--color-text-strong)]">
                    {editing ? t("accountsPage.modal.editTitle") : t("accountsPage.modal.newTitle")}
                  </Dialog.Title>
                  <Dialog.Description className="mt-1 text-[13px] text-[var(--color-text-muted)]">
                    {editing
                      ? t("accountsPage.modal.editDescription")
                      : t("accountsPage.modal.newDescription")}
                  </Dialog.Description>

                  <form className="mt-4 space-y-4" onSubmit={handleSubmit}>
                    <label className="block space-y-2">
                      <span className="text-[12px] font-semibold text-[var(--color-text-muted)]">
                        {t("accountsPage.table.name")}
                      </span>
                      <input
                        value={form.name}
                        onChange={(e) => setForm((f) => ({ ...f, name: e.target.value }))}
                        required
                        className="w-full rounded-[12px] border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-3 py-2 text-[14px] text-[var(--color-text-strong)] outline-none transition focus:border-[var(--color-primary-400)] focus:ring-4 focus:ring-[var(--focus-ring)]"
                      />
                    </label>

                    <label className="block space-y-2">
                      <span className="text-[12px] font-semibold text-[var(--color-text-muted)]">
                        {t("accountsPage.table.type")}
                      </span>
                      <select
                        value={form.type}
                        onChange={(e) => setForm((f) => ({ ...f, type: e.target.value as AccountType }))}
                        className="w-full rounded-[12px] border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-3 py-2 text-[14px] text-[var(--color-text-strong)] outline-none transition focus:border-[var(--color-primary-400)] focus:ring-4 focus:ring-[var(--focus-ring)]"
                      >
                        <option value="cash">{t("accountsPage.filters.cash")}</option>
                        <option value="bank">{t("accountsPage.filters.bank")}</option>
                        <option value="card">{t("accountsPage.filters.card")}</option>
                        <option value="ewallet">{t("accountsPage.filters.ewallet")}</option>
                      </select>
                    </label>

                    <label className="block space-y-2">
                      <span className="text-[12px] font-semibold text-[var(--color-text-muted)]">
                        連携プロバイダー
                      </span>
                      <select
                        aria-label="連携プロバイダー"
                        value={form.providerCode ? String(form.providerCode) : ""}
                        onChange={(e) => {
                          const val = e.target.value;
                          const code = val ? Number(val) : null;
                          setForm((f) => ({
                            ...f,
                            providerCode: code,
                            ...(code === 101 && !f.name ? { name: "三菱UFJ銀行" } : {}),
                            ...(code === 101 ? { type: "bank", currency: "JPY" } : {}),
                          }));
                        }}
                        className="w-full rounded-[12px] border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-3 py-2 text-[14px] text-[var(--color-text-strong)] outline-none transition focus:border-[var(--color-primary-400)] focus:ring-4 focus:ring-[var(--focus-ring)]"
                      >
                        {PROVIDER_OPTIONS.map((opt) => (
                          <option key={opt.value} value={opt.value}>
                            {opt.label}
                          </option>
                        ))}
                      </select>
                    </label>

                    <label className="block space-y-2">
                      <span className="text-[12px] font-semibold text-[var(--color-text-muted)]">
                        {t("accountsPage.table.currency")}
                      </span>
                      <select
                        value={form.currency}
                        onChange={(e) => setForm((f) => ({ ...f, currency: e.target.value }))}
                        disabled={editing !== null}
                        className={`w-full rounded-[12px] border border-[var(--color-border-default)] px-3 py-2 text-[14px] outline-none transition focus:border-[var(--color-primary-400)] focus:ring-4 focus:ring-[var(--focus-ring)] ${
                          editing !== null
                            ? "cursor-not-allowed bg-[var(--color-surface-muted)] text-[var(--color-text-muted)]"
                            : "bg-[var(--color-surface-default)] text-[var(--color-text-strong)]"
                        }`}
                      >
                        {CURRENCY_OPTIONS.map((cur) => (
                          <option key={cur} value={cur}>
                            {cur}
                          </option>
                        ))}
                      </select>
                      {editing !== null ? (
                        <p className="text-[11px] text-[var(--color-text-muted)]">
                          {t("accountsPage.modal.currencyLockedHint")}
                        </p>
                      ) : null}
                    </label>

                    <label className="block space-y-2">
                      <span className="text-[12px] font-semibold text-[var(--color-text-muted)]">
                        {t("accountsPage.table.initialBalance")}
                      </span>
                      <input
                        type="number"
                        step="0.01"
                        value={form.startingBalance}
                        onChange={(e) => setForm((f) => ({ ...f, startingBalance: e.target.value }))}
                        className="w-full rounded-[12px] border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-3 py-2 text-[14px] text-[var(--color-text-strong)] outline-none transition focus:border-[var(--color-primary-400)] focus:ring-4 focus:ring-[var(--focus-ring)]"
                      />
                    </label>

                    <div className="space-y-2">
                      <span className="text-[12px] font-semibold text-[var(--color-text-muted)]">
                        {t("accountsPage.modal.icon")}
                      </span>
                      <div className="rounded-[14px] border border-[var(--color-border-subtle)] bg-[var(--color-surface-muted)] p-3">
                        <div className="grid grid-cols-6 gap-2">
                          {ICON_OPTIONS.map((option) => {
                            const selected = form.icon === option;
                            const Icon = getCategoryIcon(option);
                            return (
                              <button
                                key={option}
                                type="button"
                                onClick={() => setForm((f) => ({ ...f, icon: option }))}
                                className={`inline-flex h-10 w-10 items-center justify-center rounded-[10px] border transition ${
                                  selected
                                    ? "border-[var(--color-primary-300)] bg-[var(--color-primary-50)] text-[var(--color-primary-700)]"
                                    : "border-[var(--color-border-subtle)] bg-[var(--color-surface-default)] text-[var(--color-text-muted)] hover:bg-[var(--color-surface-muted)]"
                                }`}
                                title={option}
                              >
                                <Icon
                                  className="h-4 w-4"
                                  style={{
                                    color: selected ? undefined : form.color || "var(--color-text-muted)",
                                  }}
                                />
                              </button>
                            );
                          })}
                        </div>
                      </div>
                    </div>

                    <div className="space-y-2">
                      <span className="text-[12px] font-semibold text-[var(--color-text-muted)]">
                        {t("accountsPage.modal.color")}
                      </span>
                      <div className="flex flex-wrap gap-2">
                        {ACCOUNT_COLORS.map((c) => (
                          <button
                            key={c}
                            type="button"
                            onClick={() => setForm((f) => ({ ...f, color: c }))}
                            className="inline-flex h-8 w-8 items-center justify-center rounded-full transition hover:scale-110"
                            style={{ backgroundColor: c }}
                          >
                            {form.color === c ? <Check className="h-4 w-4 text-white" /> : null}
                          </button>
                        ))}
                      </div>
                    </div>

                    {error && (
                      <div className="rounded-[12px] border border-[var(--color-error-200)] bg-[var(--color-error-50)] px-3 py-2 text-[13px] text-[var(--color-error-800)]">
                        {error}
                      </div>
                    )}

                    <div className="flex justify-end gap-3">
                      <Button type="button" variant="secondary" onClick={closeModal}>
                        {t("common.cancel")}
                      </Button>
                      <Button
                        type="submit"
                        variant="primary"
                        loading={submitting}
                        loadingLabel={
                          editing ? t("accountsPage.modal.saving") : t("accountsPage.modal.creating")
                        }
                      >
                        {editing
                          ? t("accountsPage.modal.saveChanges")
                          : t("accountsPage.modal.createAccount")}
                      </Button>
                    </div>
                  </form>
                </Dialog.Panel>
              </Transition.Child>
            </div>
          </div>
        </Dialog>
      </Transition>

      {deletingAccount ? (
        <AccountDeletionModal
          account={deletingAccount}
          onClose={() => setDeletingAccount(null)}
          onArchive={handleArchive}
          onDeleted={() => {
            setDeletingAccount(null);
          }}
        />
      ) : null}
    </div>
  );
}
