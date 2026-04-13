"use client";

import { Dialog, Transition } from "@headlessui/react";
import { Fragment, FormEvent, useCallback, useEffect, useMemo, useState } from "react";
import { useI18n } from "../../components/i18n-provider";
import { useNotification } from "../../components/notification-provider";
import { ProtectedShell } from "../../components/protected-shell";
import { Skeleton } from "../../components/skeleton";
import { useIsPhone } from "../../hooks/use-is-phone";
import { getCategoryIcon, ICON_OPTIONS } from "../../lib/category-icons";
import { formatNumberAmount } from "../../lib/money-format";
import { Button } from "../../components/button";
import { Surface } from "../../components/ui/surface";
import { EmptyState, LoadingState } from "../../components/ui/empty-state";
import { isUiDemoMode } from "../../lib/ui-demo-mode";
import { demoAccounts, formatVnd } from "../../lib/ui-demo-data";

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
type ApiError = { error?: { code?: string; message?: string }; code?: string; message?: string };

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

function formatAmount(value?: number) {
  if (value === undefined || value === null || Number.isNaN(value)) return formatNumberAmount(0);
  return formatNumberAmount(value);
}

export default function AccountsPage() {
  const { t } = useI18n();
  if (isUiDemoMode()) {
    return (
      <ProtectedShell title={t("accountsPage.title")} description={t("accountsPage.description")}>
        <Surface padding="md">
          <div className="flex items-start justify-between gap-4">
            <div>
              <p className="eyebrow-label">{t("shell.workspace")}</p>
              <h2 className="headline-sm mt-2 text-[var(--color-text-strong)]">{t("accountsPage.heading")}</h2>
              <p className="body-md mt-2 text-[var(--color-text-muted)]">
                Demo mode: create/edit actions are disabled. Use this screen to review layout and hierarchy.
              </p>
            </div>
            <Button type="button" variant="primary" disabled>
              {t("accountsPage.newAccount")}
            </Button>
          </div>

          <div className="mt-4 grid gap-2">
            {demoAccounts.map((acc) => (
              <div
                key={acc.id}
                className="flex flex-wrap items-center justify-between gap-3 rounded-[16px] border border-[var(--color-border-default)] bg-white px-4 py-3 shadow-[var(--shadow-soft)]"
              >
                <div className="min-w-0">
                  <p className="title-sm truncate text-[var(--color-text-strong)]">{acc.name}</p>
                  <p className="body-sm text-[var(--color-text-muted)]">
                    {acc.type.toUpperCase()} · {acc.currency}
                  </p>
                </div>
                <div className="shrink-0 text-right">
                  <p className="title-sm text-[var(--color-text-strong)]">{formatVnd(acc.currentBalance)}đ</p>
                  <p className="body-sm text-[var(--color-text-muted)]">Balance</p>
                </div>
              </div>
            ))}
          </div>
        </Surface>
      </ProtectedShell>
    );
  }
  const [accounts, setAccounts] = useState<Account[]>([]);
  const [activeFilter, setActiveFilter] = useState<"all" | "cash" | "bank" | "card" | "ewallet">("all");
  const [loading, setLoading] = useState(false);
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [showModal, setShowModal] = useState(false);
  const [editing, setEditing] = useState<Account | null>(null);
  const [form, setForm] = useState<{ name: string; type: AccountType; currency: string; startingBalance: string; icon: string; color: string }>({
    name: "",
    type: "cash",
    currency: "USD",
    startingBalance: "0",
    icon: "wallet",
    color: "#0ea5e9",
  });

  const token = useMemo(() => (typeof window !== "undefined" ? localStorage.getItem("accessToken") || "" : ""), []);
  const isPhone = useIsPhone();
  const notification = useNotification();

  const request = useCallback(async <T,>(path: string, options?: RequestInit): Promise<T> => {
    const endpoint = API_BASE_URL;
    const res = await fetch(`${endpoint}${path}`, {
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
      throw new Error(extractErrorMessage(payload));
    }
    return payload;
  }, [token]);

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
    setForm({ name: "", type: "cash", currency: "USD", startingBalance: "0", icon: "wallet", color: "#0ea5e9" });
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
      color: account.color || "#0ea5e9",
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
        color: form.color.trim() || "#0ea5e9",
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

  return (
    <ProtectedShell
      title={t("accountsPage.title")}
      description={t("accountsPage.description")}
      actions={
        <Button type="button" variant="primary" onClick={openCreate}>
          {t("accountsPage.newAccount")}
        </Button>
      }
    >
      {error ? (
        <div className="rounded-[16px] border border-[var(--color-error-200)] bg-[var(--color-error-50)] px-4 py-3 text-sm text-[var(--color-error-800)]">
          {error}
        </div>
      ) : null}

      <Surface padding="none" className="overflow-hidden">
        <div className="flex flex-col gap-3 border-b border-[var(--color-border-subtle)] bg-[var(--color-surface-default)] px-4 py-4 sm:flex-row sm:items-center sm:justify-between">
          <div className="flex flex-wrap items-center gap-2">
            <span className="title-sm text-[var(--color-text-strong)]">{t("accountsPage.heading")}</span>
            <div className="inline-flex rounded-[14px] border border-[var(--color-border-default)] bg-[var(--color-surface-muted)] p-1">
              {[
                { key: "all", label: t("accountsPage.filters.all") },
                { key: "cash", label: t("accountsPage.filters.cash") },
                { key: "bank", label: t("accountsPage.filters.bank") },
                { key: "card", label: t("accountsPage.filters.card") },
                { key: "ewallet", label: t("accountsPage.filters.ewallet") },
              ].map((item) => {
                const active = activeFilter === (item.key as typeof activeFilter);
                return (
                  <button
                    key={item.key}
                    type="button"
                    onClick={() => setActiveFilter(item.key as typeof activeFilter)}
                    className={`label-md rounded-[12px] px-3 py-2 transition ${
                      active
                        ? "bg-[var(--color-text-strong)] text-[var(--color-text-inverse)] shadow-[var(--shadow-soft)]"
                        : "text-[var(--color-text-muted)] hover:bg-white"
                    }`}
                  >
                    {item.label}
                  </button>
                );
              })}
            </div>
          </div>
        </div>
        {!isPhone && (
          <div className="overflow-x-auto">
            <table className="min-w-full divide-y divide-slate-200 text-sm">
              <thead className="bg-slate-50">
                <tr>
                  <th scope="col" className="px-4 py-3 text-left font-semibold uppercase tracking-wide text-slate-500">
                    {t("accountsPage.table.name")}
                  </th>
                  <th scope="col" className="px-4 py-3 text-left font-semibold uppercase tracking-wide text-slate-500">
                    {t("accountsPage.table.type")}
                  </th>
                  <th scope="col" className="px-4 py-3 text-left font-semibold uppercase tracking-wide text-slate-500">
                    {t("accountsPage.table.currency")}
                  </th>
                  <th scope="col" className="px-4 py-3 text-right font-semibold uppercase tracking-wide text-slate-500">
                    {t("dashboard.cards.balance")}
                  </th>
          <th scope="col" className="px-4 py-3 text-right font-semibold uppercase tracking-wide text-slate-500">
            {t("profile.createdAt")}
          </th>
          <th scope="col" className="px-4 py-3 text-right font-semibold uppercase tracking-wide text-slate-500">
            {t("profile.updatedAt")}
          </th>
          <th scope="col" className="px-4 py-3"></th>
        </tr>
      </thead>
      <tbody className="divide-y divide-slate-200">
                {loading && filteredAccounts.length === 0 && (
                  <>
                    {Array.from({ length: 3 }).map((_, idx) => (
                      <tr key={idx}>
                        <td className="px-4 py-3">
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
          <td className="px-4 py-3 text-right">
            <Skeleton className="ml-auto h-4 w-24" />
          </td>
          <td className="px-4 py-3 text-right">
            <Skeleton className="ml-auto h-4 w-24" />
          </td>
          <td className="px-4 py-3">
            <Skeleton className="ml-auto h-8 w-24" />
          </td>
        </tr>
      ))}
                  </>
                )}

                {!loading && filteredAccounts.length === 0 ? (
                  <tr>
                    <td colSpan={7} className="px-4 py-6">
                      <EmptyState title={t("transactions.noData")} description={t("accountsPage.description")} />
                    </td>
                  </tr>
                ) : null}

                {filteredAccounts.map((account) => (
                  <tr key={account.id} className="hover:bg-slate-50/60">
                    <td className="px-4 py-3 text-slate-900">
                      <span className="inline-flex items-center gap-2">
                        <span
                          className="inline-flex h-7 w-7 items-center justify-center rounded-md border border-slate-200"
                          style={{ backgroundColor: account.color ? `${account.color}1A` : "#f8fafc" }}
                        >
                          {(() => {
                            const Icon = getCategoryIcon(account.icon || "wallet");
                            return <Icon className="h-4 w-4" style={{ color: account.color || "#0ea5e9" }} />;
                          })()}
                        </span>
                        <span className="font-medium">{account.name}</span>
                      </span>
                    </td>
                    <td className="px-4 py-3">
                      <span className="inline-flex rounded-full bg-slate-100 px-3 py-1 text-xs font-semibold capitalize text-slate-700">
                        {account.type}
                      </span>
                    </td>
                    <td className="px-4 py-3 text-slate-700">{account.currency}</td>
                    <td className="px-4 py-3 text-right font-semibold text-slate-900">{formatAmount(account.currentBalance)}</td>
          <td className="px-4 py-3 text-right text-slate-600">
            {account.createdAt ? new Date(account.createdAt).toLocaleDateString() : "—"}
          </td>
          <td className="px-4 py-3 text-right text-slate-600">
            {account.updatedAt ? new Date(account.updatedAt).toLocaleDateString() : "—"}
          </td>
          <td className="px-4 py-3 text-right">
            <div className="flex justify-end gap-2">
              <button
                          className="rounded-lg border border-slate-200 px-3 py-1.5 text-sm font-semibold text-slate-700 hover:bg-slate-50"
                          onClick={() => openEdit(account)}
                        >
                          {t("transactions.buttons.edit")}
                        </button>
                        <button
                          className="rounded-lg border border-rose-200 px-3 py-1.5 text-sm font-semibold text-rose-700 hover:bg-rose-50"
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
          <div className="grid gap-3 px-4 py-4">
            {loading && filteredAccounts.length === 0 ? <LoadingState label={t("common.loading")} /> : null}

            {!loading && filteredAccounts.length === 0 ? (
              <EmptyState title={t("transactions.noData")} description={t("accountsPage.description")} />
            ) : null}

            {filteredAccounts.map((account) => (
              <div key={account.id} className="rounded-lg border border-slate-200 bg-white p-4 shadow-sm">
                <div className="flex items-start justify-between gap-3">
                  <div className="flex items-start gap-2">
                    <span
                      className="inline-flex h-8 w-8 items-center justify-center rounded-md border border-slate-200"
                      style={{ backgroundColor: account.color ? `${account.color}1A` : "#f8fafc" }}
                    >
                      {(() => {
                        const Icon = getCategoryIcon(account.icon || "wallet");
                        return <Icon className="h-4 w-4" style={{ color: account.color || "#0ea5e9" }} />;
                      })()}
                    </span>
                    <div>
                      <p className="text-base font-semibold text-slate-900">{account.name}</p>
                      <p className="text-sm text-slate-600">{account.currency}</p>
                    </div>
                  </div>
                  <span className="inline-flex rounded-full bg-slate-100 px-3 py-1 text-xs font-semibold capitalize text-slate-700">
                    {account.type}
                  </span>
                </div>

                <dl className="mt-3 grid gap-2 text-sm text-slate-700">
                  <div className="flex items-center justify-between gap-3">
                    <dt className="text-slate-500">{t("dashboard.cards.balance")}</dt>
                    <dd className="text-right font-semibold text-slate-900">{formatAmount(account.currentBalance)}</dd>
                  </div>
                  <div className="flex items-center justify-between gap-3">
                    <dt className="text-slate-500">{t("accountsPage.table.initialBalance")}</dt>
                    <dd className="text-right text-slate-700">{formatAmount(account.startingBalance)}</dd>
                  </div>
                  <div className="flex items-center justify-between gap-3">
                    <dt className="text-slate-500">{t("profile.createdAt")}</dt>
                    <dd className="text-right text-slate-700">
                      {account.createdAt ? new Date(account.createdAt).toLocaleDateString() : "—"}
                    </dd>
                  </div>
                  <div className="flex items-center justify-between gap-3">
                    <dt className="text-slate-500">{t("profile.updatedAt")}</dt>
                    <dd className="text-right text-slate-700">
                      {account.updatedAt ? new Date(account.updatedAt).toLocaleDateString() : "—"}
                    </dd>
                  </div>
                </dl>

                <div className="mt-3 flex flex-wrap gap-2">
                  <button
                    className="flex-1 rounded-lg border border-slate-200 px-3 py-2 text-sm font-semibold text-slate-700 hover:bg-slate-50"
                    onClick={() => openEdit(account)}
                  >
                    {t("transactions.buttons.edit")}
                  </button>
                  <button
                    className="flex-1 rounded-lg border border-rose-200 px-3 py-2 text-sm font-semibold text-rose-700 hover:bg-rose-50"
                    onClick={() => handleDelete(account)}
                  >
                    {t("transactions.buttons.delete")}
                  </button>
                </div>
              </div>
            ))}
          </div>
        )}
      </Surface>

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
                <Dialog.Panel className="w-full max-w-lg rounded-2xl border border-slate-200 bg-white p-6 shadow-xl">
                  <Dialog.Title className="text-xl font-bold text-slate-900">{editing ? t("accountsPage.modal.editTitle") : t("accountsPage.modal.newTitle")}</Dialog.Title>
                  <Dialog.Description className="text-sm text-slate-600">
                    {editing ? t("accountsPage.modal.editDescription") : t("accountsPage.modal.newDescription")}
                  </Dialog.Description>

                  <form className="mt-4 space-y-4" onSubmit={handleSubmit}>
                    <label className="block space-y-2">
                      <span className="text-sm font-semibold text-slate-700">{t("accountsPage.table.name")}</span>
                      <input
                        value={form.name}
                        onChange={(e) => setForm((f) => ({ ...f, name: e.target.value }))}
                        required
                        className="w-full rounded-lg border border-slate-200 px-3 py-2 text-slate-900 shadow-sm outline-none focus:border-blue-500 focus:ring-2 focus:ring-blue-100"
                      />
                    </label>

                    <label className="block space-y-2">
                      <span className="text-sm font-semibold text-slate-700">{t("accountsPage.table.type")}</span>
                      <select
                        value={form.type}
                        onChange={(e) => setForm((f) => ({ ...f, type: e.target.value as AccountType }))}
                        className="w-full rounded-lg border border-slate-200 px-3 py-2 text-slate-900 shadow-sm outline-none focus:border-blue-500 focus:ring-2 focus:ring-blue-100"
                      >
                        <option value="cash">{t("accountsPage.filters.cash")}</option>
                        <option value="bank">{t("accountsPage.filters.bank")}</option>
                        <option value="card">{t("accountsPage.filters.card")}</option>
                        <option value="ewallet">{t("accountsPage.filters.ewallet")}</option>
                      </select>
                    </label>

                    <label className="block space-y-2">
                      <span className="text-sm font-semibold text-slate-700">{t("accountsPage.table.currency")}</span>
                      <input
                        value={form.currency}
                        onChange={(e) => setForm((f) => ({ ...f, currency: e.target.value }))}
                        required
                        className="w-full rounded-lg border border-slate-200 px-3 py-2 text-slate-900 shadow-sm outline-none focus:border-blue-500 focus:ring-2 focus:ring-blue-100"
                      />
                    </label>

                    <label className="block space-y-2">
                      <span className="text-sm font-semibold text-slate-700">{t("accountsPage.table.initialBalance")}</span>
                      <input
                        type="number"
                        step="0.01"
                        value={form.startingBalance}
                        onChange={(e) => setForm((f) => ({ ...f, startingBalance: e.target.value }))}
                        className="w-full rounded-lg border border-slate-200 px-3 py-2 text-slate-900 shadow-sm outline-none focus:border-blue-500 focus:ring-2 focus:ring-blue-100"
                      />
                    </label>

                    <div className="space-y-2">
                      <span className="text-sm font-semibold text-slate-700">Icon</span>
                      <div className="rounded-xl border border-slate-200 bg-slate-50/40 p-3">
                        <div className="grid grid-cols-6 gap-2">
                          {ICON_OPTIONS.map((option) => {
                            const selected = form.icon === option;
                            const Icon = getCategoryIcon(option);
                            return (
                              <button
                                key={option}
                                type="button"
                                onClick={() => setForm((f) => ({ ...f, icon: option }))}
                                className={`inline-flex h-10 w-10 items-center justify-center rounded-lg border transition ${
                                  selected ? "border-blue-300 bg-blue-50 text-blue-700" : "border-slate-200 bg-white text-slate-600 hover:bg-slate-50"
                                }`}
                                title={option}
                              >
                                <Icon className="h-4 w-4" style={{ color: selected ? undefined : form.color || "#64748b" }} />
                              </button>
                            );
                          })}
                        </div>
                      </div>
                    </div>

                    <label className="block space-y-2">
                      <span className="text-sm font-semibold text-slate-700">Color</span>
                      <div className="flex items-center gap-2">
                        <input
                          type="color"
                          value={form.color}
                          onChange={(e) => setForm((f) => ({ ...f, color: e.target.value }))}
                          className="h-10 w-14 cursor-pointer rounded border border-slate-200 bg-white p-1"
                        />
                        <input
                          value={form.color}
                          onChange={(e) => setForm((f) => ({ ...f, color: e.target.value }))}
                          maxLength={7}
                          className="w-full rounded-lg border border-slate-200 px-3 py-2 text-sm text-slate-900 shadow-sm outline-none focus:border-blue-500 focus:ring-2 focus:ring-blue-100"
                        />
                      </div>
                    </label>

                    {error && <div className="rounded-lg border border-rose-200 bg-rose-50 px-3 py-2 text-sm text-rose-700">{error}</div>}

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
