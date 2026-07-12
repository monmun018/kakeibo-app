"use client";

import { Dialog, Transition } from "@headlessui/react";
import { Fragment, FormEvent, useCallback, useEffect, useMemo, useState } from "react";
import { Plus } from "lucide-react";
import { useI18n } from "../../../components/i18n-provider";
import { useNotification } from "../../../components/notification-provider";
import { ProtectedShell } from "../../../components/protected-shell";
import { Skeleton } from "../../../components/skeleton";
import { useIsPhone } from "../../../hooks/use-is-phone";
import { getCategoryIcon, ICON_OPTIONS } from "../../../lib/category-icons";
import { formatNumberAmount } from "../../../lib/money-format";
import { extractErrorMessage, localizedFetch } from "../../../lib/api-error";
import { getAccessToken } from "../../../lib/auth-client";
import { Button } from "../../../components/button";
import { EmptyState, LoadingState } from "../../../components/ui/empty-state";

type AccountType = "cash" | "bank" | "card" | "ewallet";
type Account = {
  id: string;
  name: string;
  type: AccountType;
  currency: string;
  startingBalance?: number;
  startingBalanceAt?: string;
  currentBalance?: number;
  icon?: string;
  color?: string;
  createdAt?: string;
  updatedAt?: string;
};

type ApiListResponse<T> = { items?: T[] };

const DEFAULT_API_BASE_URL = process.env.NEXT_PUBLIC_API_BASE_URL ?? "/api";
const API_BASE_URL = sanitizeBaseUrl(DEFAULT_API_BASE_URL);

function sanitizeBaseUrl(url: string) {
  return url.trim().replace(/\/+$/, "");
}

function formatAmount(value?: number) {
  if (value === undefined || value === null || Number.isNaN(value)) return formatNumberAmount(0);
  return formatNumberAmount(value);
}

export default function AccountsPage() {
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
    currency: "USD",
    startingBalance: "0",
    icon: "wallet",
    color: `var(--color-primary-500)`,
  });

  const token = useMemo(() => (getAccessToken()), []);
  const isPhone = useIsPhone();
  const notification = useNotification();

  const request = useCallback(
    async <T,>(path: string, options?: RequestInit): Promise<T> => {
      const endpoint = API_BASE_URL;
      const res = await localizedFetch(t, `${endpoint}${path}`, {
        ...options,
        headers: {
          "Content-Type": "application/json",
          ...(options?.headers || {}),
          ...(token ? { Authorization: `Bearer ${token}` } : {}),
        },
      });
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

  const loadAccounts = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const res = await request<ApiListResponse<Account> | Account[]>("/accounts");
      const items = Array.isArray(res) ? res : res.items || [];
      setAccounts(items);
    } catch (err: any) {
      setError(err?.message || t("accountsPage.errors.load"));
    } finally {
      setLoading(false);
    }
  }, [request, t]);

  useEffect(() => {
    loadAccounts();
  }, [loadAccounts]);

  const openCreate = () => {
    setEditing(null);
    setForm({
      name: "",
      type: "cash",
      currency: "USD",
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
      currency: account.currency || "USD",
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
        await request(`/accounts/${editing.id}`, { method: "PATCH", body: JSON.stringify(body) });
      } else {
        await request("/accounts", { method: "POST", body: JSON.stringify(body) });
      }
      await loadAccounts();
      closeModal();
      notification.success(editing ? t("accountsPage.status.updated") : t("accountsPage.status.created"));
    } catch (err: any) {
      setError(err?.message || t("accountsPage.errors.save"));
    } finally {
      setSubmitting(false);
    }
  };

  const handleDelete = async (account: Account) => {
    if (!confirm(t("accountsPage.confirmDelete").replace("%s", account.name))) return;
    setError(null);
    try {
      await request(`/accounts/${account.id}/delete`, { method: "POST" });
      await loadAccounts();
      notification.success(t("accountsPage.status.deleted"));
    } catch (err: any) {
      setError(err?.message || t("accountsPage.errors.delete"));
    }
  };

  const filteredAccounts = useMemo(() => {
    if (activeFilter === "all") return accounts;
    return accounts.filter((account) => account.type === activeFilter);
  }, [accounts, activeFilter]);

  const filterOptions: { key: typeof activeFilter; label: string }[] = [
    { key: "all", label: t("accountsPage.filters.all") },
    { key: "cash", label: t("accountsPage.filters.cash") },
    { key: "bank", label: t("accountsPage.filters.bank") },
    { key: "card", label: t("accountsPage.filters.card") },
    { key: "ewallet", label: t("accountsPage.filters.ewallet") },
  ];

  return (
    <ProtectedShell title={t("accountsPage.title")} hideContentHeader>
      <div className="mx-auto w-full max-w-6xl">
        <div className="border-b border-[var(--color-border-subtle)] px-1 py-4 md:px-2">
          <div className="flex flex-col gap-3 md:flex-row md:items-center md:justify-between">
            <h1 className="text-[18px] font-extrabold tracking-[var(--tracking-medium)] text-[var(--color-text-strong)] md:text-[20px]">
              {t("accountsPage.title")}
            </h1>
            <button
              type="button"
              onClick={openCreate}
              className="inline-flex h-10 items-center gap-2 self-start rounded-[12px] bg-[linear-gradient(135deg,var(--color-primary-800)_0%,var(--color-primary-500)_100%)] px-4 text-[14px] font-semibold text-white shadow-[var(--shadow-button-primary)] transition hover:brightness-[0.98] md:self-auto"
            >
              <Plus className="h-4 w-4" />
              {t("accountsPage.newAccount")}
            </button>
          </div>
          <div className="mt-3 flex flex-wrap items-center gap-2">
            {filterOptions.map((item) => {
              const active = activeFilter === item.key;
              return (
                <button
                  key={item.key}
                  type="button"
                  onClick={() => setActiveFilter(item.key)}
                  className={`inline-flex items-center rounded-full border px-3.5 py-1.5 text-[13px] font-semibold transition ${
                    active
                      ? "border-[var(--color-primary-300)] bg-[var(--color-primary-50)] text-[var(--color-primary-900)]"
                      : "border-[var(--color-border-default)] bg-white text-[var(--color-text-base)] hover:border-[var(--color-border-strong)] hover:bg-[var(--color-surface-muted)]"
                  }`}
                >
                  {item.label}
                </button>
              );
            })}
          </div>
        </div>
      </div>

      {error ? (
        <div className="mx-auto mt-4 w-full max-w-6xl rounded-[16px] border border-[var(--color-error-200)] bg-[var(--color-error-50)] px-4 py-3 text-[14px] text-[var(--color-error-800)]">
          {error}
        </div>
      ) : null}

      <div className="mx-auto mt-4 w-full max-w-6xl overflow-hidden rounded-[18px] border border-[var(--color-border-subtle)] bg-[var(--color-surface-default)] shadow-[var(--shadow-soft)]">
        {!isPhone && (
          <div className="overflow-x-auto">
            <table className="min-w-full text-[14px]">
              <caption className="sr-only">{t("accountsPage.title")}</caption>
              <thead className="bg-[var(--color-surface-muted)]">
                <tr>
                  <th
                    scope="col"
                    className="px-4 py-3 text-left text-[11px] font-semibold uppercase tracking-[0.08em] text-[var(--color-text-muted)] md:px-6"
                  >
                    {t("accountsPage.table.name")}
                  </th>
                  <th
                    scope="col"
                    className="px-4 py-3 text-left text-[11px] font-semibold uppercase tracking-[0.08em] text-[var(--color-text-muted)]"
                  >
                    {t("accountsPage.table.type")}
                  </th>
                  <th
                    scope="col"
                    className="px-4 py-3 text-left text-[11px] font-semibold uppercase tracking-[0.08em] text-[var(--color-text-muted)]"
                  >
                    {t("accountsPage.table.currency")}
                  </th>
                  <th
                    scope="col"
                    className="px-4 py-3 text-right text-[11px] font-semibold uppercase tracking-[0.08em] text-[var(--color-text-muted)]"
                  >
                    {t("dashboard.cards.balance")}
                  </th>
                  <th scope="col" className="px-4 py-3 md:px-6"></th>
                </tr>
              </thead>
              <tbody>
                {loading && filteredAccounts.length === 0 && (
                  <>
                    {Array.from({ length: 3 }).map((_, idx) => (
                      <tr key={idx} className="border-t border-[var(--color-border-subtle)]">
                        <td className="px-4 py-3 md:px-6">
                          <Skeleton className="h-4 w-32" />
                        </td>
                        <td className="px-4 py-3">
                          <Skeleton className="h-6 w-20" />
                        </td>
                        <td className="px-4 py-3">
                          <Skeleton className="h-4 w-16" />
                        </td>
                        <td className="px-4 py-3 text-right">
                          <Skeleton className="ml-auto h-4 w-20" />
                        </td>
                        <td className="px-4 py-3 md:px-6">
                          <Skeleton className="ml-auto h-8 w-24" />
                        </td>
                      </tr>
                    ))}
                  </>
                )}

                {!loading && filteredAccounts.length === 0 ? (
                  <tr>
                    <td colSpan={5} className="px-4 py-6 md:px-6">
                      <EmptyState title={t("transactions.noData")} description={t("accountsPage.description")} />
                    </td>
                  </tr>
                ) : null}

                {filteredAccounts.map((account, idx) => (
                  <tr
                    key={account.id}
                    className={`transition hover:bg-[var(--color-surface-muted)] ${
                      idx > 0 || !loading ? "border-t border-[var(--color-border-subtle)]" : ""
                    }`}
                  >
                    <td className="px-4 py-3 md:px-6">
                      <span className="inline-flex items-center gap-2">
                        <span
                          className="inline-flex h-8 w-8 items-center justify-center rounded-[10px] border border-[var(--color-border-subtle)]"
                          style={{
                            backgroundColor: account.color ? `${account.color}1A` : "var(--color-surface-muted)",
                          }}
                        >
                          {(() => {
                            const Icon = getCategoryIcon(account.icon || "wallet");
                            return (
                              <Icon
                                className="h-4 w-4"
                                style={{ color: account.color || `var(--color-primary-500)` }}
                              />
                            );
                          })()}
                        </span>
                        <span className="text-[14px] font-semibold text-[var(--color-text-strong)]">
                          {account.name}
                        </span>
                      </span>
                    </td>
                    <td className="px-4 py-3">
                      <span className="inline-flex rounded-full bg-[var(--color-surface-muted)] px-2.5 py-0.5 text-[12px] font-semibold capitalize text-[var(--color-text-base)]">
                        {account.type}
                      </span>
                    </td>
                    <td className="px-4 py-3 text-[14px] text-[var(--color-text-base)]">{account.currency}</td>
                    <td className="px-4 py-3 text-right text-[14px] font-extrabold tracking-[var(--tracking-medium)] text-[var(--color-text-strong)] tabular-nums">
                      {formatAmount(account.currentBalance)}
                    </td>
                    <td className="px-4 py-3 text-right md:px-6">
                      <div className="flex justify-end gap-2">
                        <button
                          className="rounded-[10px] border border-[var(--color-border-default)] bg-white px-3 py-1.5 text-[13px] font-semibold text-[var(--color-text-base)] transition hover:border-[var(--color-border-strong)] hover:bg-[var(--color-surface-muted)]"
                          onClick={() => openEdit(account)}
                        >
                          {t("transactions.buttons.edit")}
                        </button>
                        <button
                          className="rounded-[10px] border border-[var(--color-error-200)] bg-white px-3 py-1.5 text-[13px] font-semibold text-[var(--color-error-700)] transition hover:bg-[var(--color-error-50)]"
                          onClick={() => handleDelete(account)}
                        >
                          {t("transactions.buttons.delete")}
                        </button>
                      </div>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}

        {isPhone && (
          <div className="divide-y divide-[var(--color-border-subtle)]">
            {loading && filteredAccounts.length === 0 ? (
              <div className="px-4 py-6">
                <LoadingState label={t("common.loading")} />
              </div>
            ) : null}

            {!loading && filteredAccounts.length === 0 ? (
              <div className="px-4 py-6">
                <EmptyState title={t("transactions.noData")} description={t("accountsPage.description")} />
              </div>
            ) : null}

            {filteredAccounts.map((account) => (
              <div key={account.id} className="px-4 py-4">
                <div className="flex items-start justify-between gap-3">
                  <div className="flex items-start gap-3">
                    <span
                      className="inline-flex h-10 w-10 items-center justify-center rounded-[12px] border border-[var(--color-border-subtle)]"
                      style={{
                        backgroundColor: account.color ? `${account.color}1A` : "var(--color-surface-muted)",
                      }}
                    >
                      {(() => {
                        const Icon = getCategoryIcon(account.icon || "wallet");
                        return (
                          <Icon className="h-5 w-5" style={{ color: account.color || `var(--color-primary-500)` }} />
                        );
                      })()}
                    </span>
                    <div>
                      <p className="text-[15px] font-bold tracking-[var(--tracking-medium)] text-[var(--color-text-strong)]">
                        {account.name}
                      </p>
                      <p className="mt-0.5 text-[13px] text-[var(--color-text-muted)]">{account.currency}</p>
                    </div>
                  </div>
                  <span className="inline-flex rounded-full bg-[var(--color-surface-muted)] px-2.5 py-0.5 text-[12px] font-semibold capitalize text-[var(--color-text-base)]">
                    {account.type}
                  </span>
                </div>

                <dl className="mt-3 grid gap-1.5 text-[13px]">
                  <div className="flex items-center justify-between gap-3">
                    <dt className="text-[var(--color-text-muted)]">{t("dashboard.cards.balance")}</dt>
                    <dd className="text-right text-[14px] font-extrabold tracking-[var(--tracking-medium)] text-[var(--color-text-strong)]">
                      {formatAmount(account.currentBalance)}
                    </dd>
                  </div>
                  <div className="flex items-center justify-between gap-3">
                    <dt className="text-[var(--color-text-muted)]">{t("accountsPage.table.initialBalance")}</dt>
                    <dd className="text-right text-[var(--color-text-base)]">
                      {formatAmount(account.startingBalance)}
                    </dd>
                  </div>
                </dl>

                <div className="mt-3 flex flex-wrap gap-2">
                  <button
                    className="flex-1 rounded-[10px] border border-[var(--color-border-default)] bg-white px-3 py-2 text-[13px] font-semibold text-[var(--color-text-base)] transition hover:border-[var(--color-border-strong)] hover:bg-[var(--color-surface-muted)]"
                    onClick={() => openEdit(account)}
                  >
                    {t("transactions.buttons.edit")}
                  </button>
                  <button
                    className="flex-1 rounded-[10px] border border-[var(--color-error-200)] bg-white px-3 py-2 text-[13px] font-semibold text-[var(--color-error-700)] transition hover:bg-[var(--color-error-50)]"
                    onClick={() => handleDelete(account)}
                  >
                    {t("transactions.buttons.delete")}
                  </button>
                </div>
              </div>
            ))}
          </div>
        )}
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
                        className="w-full rounded-[12px] border border-[var(--color-border-default)] bg-white px-3 py-2 text-[14px] text-[var(--color-text-strong)] outline-none transition focus:border-[var(--color-primary-400)] focus:ring-4 focus:ring-[var(--focus-ring)]"
                      />
                    </label>

                    <label className="block space-y-2">
                      <span className="text-[12px] font-semibold text-[var(--color-text-muted)]">
                        {t("accountsPage.table.type")}
                      </span>
                      <select
                        value={form.type}
                        onChange={(e) => setForm((f) => ({ ...f, type: e.target.value as AccountType }))}
                        className="w-full rounded-[12px] border border-[var(--color-border-default)] bg-white px-3 py-2 text-[14px] text-[var(--color-text-strong)] outline-none transition focus:border-[var(--color-primary-400)] focus:ring-4 focus:ring-[var(--focus-ring)]"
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
                      <input
                        value={form.currency}
                        onChange={(e) => setForm((f) => ({ ...f, currency: e.target.value }))}
                        required
                        className="w-full rounded-[12px] border border-[var(--color-border-default)] bg-white px-3 py-2 text-[14px] text-[var(--color-text-strong)] outline-none transition focus:border-[var(--color-primary-400)] focus:ring-4 focus:ring-[var(--focus-ring)]"
                      />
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
                        className="w-full rounded-[12px] border border-[var(--color-border-default)] bg-white px-3 py-2 text-[14px] text-[var(--color-text-strong)] outline-none transition focus:border-[var(--color-primary-400)] focus:ring-4 focus:ring-[var(--focus-ring)]"
                      />
                    </label>

                    <div className="space-y-2">
                      <span className="text-[12px] font-semibold text-[var(--color-text-muted)]">Icon</span>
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
                                    : "border-[var(--color-border-subtle)] bg-white text-[var(--color-text-muted)] hover:bg-[var(--color-surface-muted)]"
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

                    <label className="block space-y-2">
                      <span className="text-[12px] font-semibold text-[var(--color-text-muted)]">Color</span>
                      <div className="flex items-center gap-2">
                        <input
                          type="color"
                          value={form.color}
                          onChange={(e) => setForm((f) => ({ ...f, color: e.target.value }))}
                          className="h-10 w-14 cursor-pointer rounded-[10px] border border-[var(--color-border-default)] bg-white p-1"
                        />
                        <input
                          value={form.color}
                          onChange={(e) => setForm((f) => ({ ...f, color: e.target.value }))}
                          maxLength={7}
                          className="w-full rounded-[12px] border border-[var(--color-border-default)] bg-white px-3 py-2 text-[14px] text-[var(--color-text-strong)] outline-none transition focus:border-[var(--color-primary-400)] focus:ring-4 focus:ring-[var(--focus-ring)]"
                        />
                      </div>
                    </label>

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
