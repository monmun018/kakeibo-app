"use client";

import { Dialog, Transition } from "@headlessui/react";
import { Fragment, FormEvent, useCallback, useEffect, useMemo, useState } from "react";
import { Plus, Check } from "lucide-react";
import { useI18n } from "../../components/i18n-provider";
import { useNotification } from "../../components/notification-provider";
import { ProtectedShell } from "../../components/protected-shell";
import { Skeleton } from "../../components/skeleton";
import { useIsPhone } from "../../hooks/use-is-phone";
import { getCategoryIcon, ICON_OPTIONS } from "../../lib/category-icons";
import { formatNumberAmount } from "../../lib/money-format";
import { extractErrorMessage } from "../../lib/api-error";
import { Button } from "../../components/button";
import { EmptyState, LoadingState } from "../../components/ui/empty-state";
import { CompactHeader } from "../../components/ui/compact-header";
import { SegmentedTabs } from "../../components/ui/segmented-tabs";
import { AccountCard, AddAccountCard } from "./components/AccountCard";
import type { Account, AccountType } from "./model";
import { listAccounts, createAccount, updateAccount, deleteAccount } from "./api";

function formatAmount(value?: number) {
  if (value === undefined || value === null || Number.isNaN(value)) return formatNumberAmount(0);
  return formatNumberAmount(value);
}

const CURRENCY_OPTIONS = ["VND", "JPY", "USD"] as const;

const ACCOUNT_COLORS = [
  "#ef4444", "#f97316", "#f59e0b", "#10b981", "#06b6d4",
  "#3b82f6", "#6366f1", "#8b5cf6", "#ec4899", "#64748b",
];

export function AccountsScreen() {
  const { t } = useI18n();
  const [accounts, setAccounts] = useState<Account[]>([]);
  const [activeFilter, setActiveFilter] = useState<"all" | "cash" | "bank" | "card" | "ewallet">("all");
  const [loading, setLoading] = useState(false);
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [showModal, setShowModal] = useState(false);
  const [editing, setEditing] = useState<Account | null>(null);
  const [form, setForm] = useState<{
    name: string;
    type: AccountType;
    currency: string;
    startingBalance: string;
    icon: string;
    color: string;
  }>({
    name: "",
    type: "cash",
    currency: "VND",
    startingBalance: "0",
    icon: "wallet",
    color: `var(--color-primary-500)`,
  });

  const isPhone = useIsPhone();
  const notification = useNotification();

  const loadAccounts = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const items = await listAccounts();
      setAccounts(items);
    } catch (err: any) {
      setError(extractErrorMessage(err, t) || t("accountsPage.errors.load"));
    } finally {
      setLoading(false);
    }
  }, [t]);

  useEffect(() => {
    loadAccounts();
  }, [loadAccounts]);

  const openCreate = () => {
    setEditing(null);
    setForm({
      name: "",
      type: "cash",
      currency: "VND",
      startingBalance: "0",
      icon: "wallet",
      color: `var(--color-primary-500)`,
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
      color: account.color || `var(--color-primary-500)`,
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
      const body = {
        name: form.name.trim(),
        type: form.type,
        currency: form.currency.trim().toUpperCase(),
        startingBalance: Number(form.startingBalance || 0),
        icon: form.icon.trim() || "wallet",
        color: form.color.trim() || `var(--color-primary-500)`,
      };
      if (!body.name) {
        setError(t("accountsPage.errors.nameRequired"));
        setSubmitting(false);
        return;
      }
      if (!body.currency) {
        setError(t("accountsPage.errors.currencyRequired"));
        setSubmitting(false);
        return;
      }
      if (editing) {
        await updateAccount(editing.id, body);
      } else {
        await createAccount(body);
      }
      await loadAccounts();
      closeModal();
      notification.success(editing ? t("accountsPage.status.updated") : t("accountsPage.status.created"));
    } catch (err: any) {
      setError(extractErrorMessage(err, t) || t("accountsPage.errors.save"));
    } finally {
      setSubmitting(false);
    }
  };

  const handleDelete = async (account: Account) => {
    if (!confirm(t("accountsPage.confirmDelete").replace("%s", account.name))) return;
    setError(null);
    try {
      await deleteAccount(account.id);
      await loadAccounts();
      notification.success(t("accountsPage.status.deleted"));
    } catch (err: any) {
      setError(extractErrorMessage(err, t) || t("accountsPage.errors.delete"));
    }
  };

  const filteredAccounts = useMemo(() => {
    if (activeFilter === "all") return accounts;
    return accounts.filter((account) => account.type === activeFilter);
  }, [accounts, activeFilter]);

  const filterOptions = [
    { value: "all" as const, label: t("accountsPage.filters.all") },
    { value: "cash" as const, label: t("accountsPage.filters.cash") },
    { value: "bank" as const, label: t("accountsPage.filters.bank") },
    { value: "card" as const, label: t("accountsPage.filters.card") },
    { value: "ewallet" as const, label: t("accountsPage.filters.ewallet") },
  ];

  return (
    <ProtectedShell title={t("accountsPage.title")} hideContentHeader>
      <div className="mx-auto w-full max-w-7xl space-y-4">
        <CompactHeader
          title={t("accountsPage.title")}
          controls={
            <SegmentedTabs
              value={activeFilter}
              onChange={(val) => setActiveFilter(val as typeof activeFilter)}
              options={filterOptions}
            />
          }
          actions={
            <button
              type="button"
              onClick={openCreate}
              className="inline-flex h-10 w-10 shrink-0 items-center justify-center gap-1.5 whitespace-nowrap rounded-[12px] bg-[linear-gradient(135deg,var(--color-primary-800)_0%,var(--color-primary-500)_100%)] text-sm font-semibold text-white shadow-[var(--shadow-button-primary)] transition hover:brightness-[0.98] sm:w-auto sm:px-4"
            >
              <Plus className="h-4 w-4 shrink-0" />
              <span className="hidden sm:inline">{t("accountsPage.newAccount")}</span>
            </button>
          }
        />

        {error ? (
          <div className="rounded-[16px] border border-[var(--color-error-200)] bg-[var(--color-error-50)] px-4 py-3 text-sm text-[var(--color-error-800)]">
            {error}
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
                <Button variant="primary" onClick={openCreate}>
                  {t("accountsPage.newAccount")}
                </Button>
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
              />
            ))}
            <AddAccountCard onClick={openCreate} />
          </div>
        ) : null}
      </div>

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
                    {editing ? t("accountsPage.modal.editDescription") : t("accountsPage.modal.newDescription")}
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
                        loadingLabel={editing ? t("accountsPage.modal.saving") : t("accountsPage.modal.creating")}
                      >
                        {editing ? t("accountsPage.modal.saveChanges") : t("accountsPage.modal.createAccount")}
                      </Button>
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
