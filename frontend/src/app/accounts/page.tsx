"use client";

import { Dialog, Transition } from "@headlessui/react";
import { Fragment, FormEvent, useCallback, useEffect, useMemo, useState } from "react";
import { ProtectedShell } from "../../components/protected-shell";
import { Skeleton } from "../../components/skeleton";
import { useIsPhone } from "../../hooks/use-is-phone";
import { getCategoryIcon, ICON_OPTIONS } from "../../lib/category-icons";
import { formatNumberAmount } from "../../lib/money-format";

type AccountType = "cash" | "bank" | "card" | "ewallet";
type Account = {
  id: string;
  name: string;
  type: AccountType;
  currency: string;
  balanceSnapshot?: number;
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
  const [accounts, setAccounts] = useState<Account[]>([]);
  const [activeFilter, setActiveFilter] = useState<"all" | "cash" | "bank" | "card" | "ewallet">("all");
  const [loading, setLoading] = useState(false);
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [status, setStatus] = useState<string | null>(null);
  const [showModal, setShowModal] = useState(false);
  const [editing, setEditing] = useState<Account | null>(null);
  const [form, setForm] = useState<{ name: string; type: AccountType; currency: string; balanceSnapshot: string; icon: string; color: string }>({
    name: "",
    type: "cash",
    currency: "USD",
    balanceSnapshot: "0",
    icon: "wallet",
    color: "#0ea5e9",
  });

  const token = useMemo(() => (typeof window !== "undefined" ? localStorage.getItem("accessToken") || "" : ""), []);
  const isPhone = useIsPhone();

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
      setError(err?.message || "Failed to load accounts.");
    } finally {
      setLoading(false);
    }
  }, [request]);

  useEffect(() => {
    loadAccounts();
  }, [loadAccounts]);

  const openCreate = () => {
    setEditing(null);
    setForm({ name: "", type: "cash", currency: "USD", balanceSnapshot: "0", icon: "wallet", color: "#0ea5e9" });
    setStatus(null);
    setError(null);
    setShowModal(true);
  };

  const openEdit = (account: Account) => {
    setEditing(account);
    setForm({
      name: account.name || "",
      type: account.type || "cash",
      currency: account.currency || "USD",
      balanceSnapshot: account.balanceSnapshot !== undefined ? String(account.balanceSnapshot) : "0",
      icon: account.icon || "wallet",
      color: account.color || "#0ea5e9",
    });
    setStatus(null);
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
    setStatus(null);
    setError(null);
    try {
      const body = {
        name: form.name.trim(),
        type: form.type,
        currency: form.currency.trim().toUpperCase(),
        balanceSnapshot: Number(form.balanceSnapshot || 0),
        icon: form.icon.trim() || "wallet",
        color: form.color.trim() || "#0ea5e9",
      };
      if (!body.name) {
        setError("Name is required.");
        setSubmitting(false);
        return;
      }
      if (!body.currency) {
        setError("Currency is required.");
        setSubmitting(false);
        return;
      }
      if (editing) {
        await request(`/accounts/${editing.id}`, { method: "PATCH", body: JSON.stringify(body) });
        setStatus("Account updated.");
      } else {
        await request("/accounts", { method: "POST", body: JSON.stringify(body) });
        setStatus("Account created.");
      }
      await loadAccounts();
      closeModal();
    } catch (err: any) {
      setError(err?.message || "Save failed.");
    } finally {
      setSubmitting(false);
    }
  };

  const handleDelete = async (account: Account) => {
    if (!confirm(`Delete account "${account.name}"? This cannot be undone.`)) return;
    setStatus(null);
    setError(null);
    try {
      await request(`/accounts/${account.id}/delete`, { method: "POST" });
      setStatus("Account deleted.");
      await loadAccounts();
    } catch (err: any) {
      setError(err?.message || "Delete failed.");
    }
  };

  const filteredAccounts = useMemo(() => {
    if (activeFilter === "all") return accounts;
    return accounts.filter((account) => account.type === activeFilter);
  }, [accounts, activeFilter]);

  return (
    <ProtectedShell
      title="Accounts"
      description="Create, update, or remove accounts before recording transactions."
      actions={
        <button
          className="inline-flex w-full items-center justify-center rounded-xl bg-blue-600 px-4 py-2 text-white shadow-sm transition hover:bg-blue-700 focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-blue-500 sm:w-auto"
          onClick={openCreate}
        >
          New account
        </button>
      }
    >
      {error && <div className="rounded-lg border border-rose-200 bg-rose-50 px-4 py-3 text-sm text-rose-700">{error}</div>}
      {status && !error && <div className="rounded-lg border border-emerald-200 bg-emerald-50 px-4 py-3 text-sm text-emerald-700">{status}</div>}

      <div className="overflow-hidden rounded-xl border border-slate-200 bg-white shadow-sm">
        <div className="flex flex-col gap-2 border-b border-slate-200 px-4 py-3 sm:flex-row sm:items-center sm:justify-between">
          <div className="flex flex-wrap items-center gap-2">
            <span className="text-sm font-semibold text-slate-700">Accounts</span>
            <div className="inline-flex rounded-lg border border-slate-200 bg-slate-50 p-1">
              {[
                { key: "all", label: "All" },
                { key: "cash", label: "Cash" },
                { key: "bank", label: "Bank" },
                { key: "card", label: "Card" },
                { key: "ewallet", label: "E-wallet" },
              ].map((item) => {
                const active = activeFilter === (item.key as typeof activeFilter);
                return (
                  <button
                    key={item.key}
                    type="button"
                    onClick={() => setActiveFilter(item.key as typeof activeFilter)}
                    className={`rounded-md px-2.5 py-1.5 text-xs font-semibold transition ${
                      active ? "bg-slate-900 text-white" : "text-slate-600 hover:bg-slate-100"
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
                    Name
                  </th>
                  <th scope="col" className="px-4 py-3 text-left font-semibold uppercase tracking-wide text-slate-500">
                    Type
                  </th>
                  <th scope="col" className="px-4 py-3 text-left font-semibold uppercase tracking-wide text-slate-500">
                    Currency
                  </th>
                  <th scope="col" className="px-4 py-3 text-right font-semibold uppercase tracking-wide text-slate-500">
                    Initial balance
                  </th>
          <th scope="col" className="px-4 py-3 text-right font-semibold uppercase tracking-wide text-slate-500">
            Created
          </th>
          <th scope="col" className="px-4 py-3 text-right font-semibold uppercase tracking-wide text-slate-500">
            Updated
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

                {!loading && filteredAccounts.length === 0 && (
                  <tr>
                    <td colSpan={7} className="px-4 py-6 text-center text-slate-500">
                      No accounts in this filter.
                    </td>
                  </tr>
                )}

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
                    <td className="px-4 py-3 text-right font-semibold text-slate-900">{formatAmount(account.balanceSnapshot)}</td>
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
                          Edit
                        </button>
                        <button
                          className="rounded-lg border border-rose-200 px-3 py-1.5 text-sm font-semibold text-rose-700 hover:bg-rose-50"
                          onClick={() => handleDelete(account)}
                        >
                          Delete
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
            {loading && filteredAccounts.length === 0 && (
              <>
                {Array.from({ length: 3 }).map((_, idx) => (
                  <div key={idx} className="rounded-lg border border-slate-200 bg-white p-4 shadow-sm">
                    <Skeleton className="h-5 w-32" />
                    <div className="mt-3 flex items-center justify-between gap-3">
                      <Skeleton className="h-6 w-16" />
                      <Skeleton className="h-5 w-20" />
                    </div>
                    <div className="mt-3 grid gap-2 text-sm">
                      <Skeleton className="h-4 w-28" />
                      <Skeleton className="h-4 w-24" />
                    </div>
                  </div>
                ))}
              </>
            )}

            {!loading && filteredAccounts.length === 0 && (
              <p className="text-sm text-slate-600">No accounts in this filter.</p>
            )}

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
                    <dt className="text-slate-500">Initial balance</dt>
                    <dd className="text-right font-semibold text-slate-900">{formatAmount(account.balanceSnapshot)}</dd>
                  </div>
                  <div className="flex items-center justify-between gap-3">
                    <dt className="text-slate-500">Created</dt>
                    <dd className="text-right text-slate-700">
                      {account.createdAt ? new Date(account.createdAt).toLocaleDateString() : "—"}
                    </dd>
                  </div>
                  <div className="flex items-center justify-between gap-3">
                    <dt className="text-slate-500">Updated</dt>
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
                    Edit
                  </button>
                  <button
                    className="flex-1 rounded-lg border border-rose-200 px-3 py-2 text-sm font-semibold text-rose-700 hover:bg-rose-50"
                    onClick={() => handleDelete(account)}
                  >
                    Delete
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
                  <Dialog.Title className="text-xl font-bold text-slate-900">{editing ? "Edit account" : "New account"}</Dialog.Title>
                  <Dialog.Description className="text-sm text-slate-600">
                    {editing ? "Update this account's details." : "Create an account before adding transactions."}
                  </Dialog.Description>

                  <form className="mt-4 space-y-4" onSubmit={handleSubmit}>
                    <label className="block space-y-2">
                      <span className="text-sm font-semibold text-slate-700">Name</span>
                      <input
                        value={form.name}
                        onChange={(e) => setForm((f) => ({ ...f, name: e.target.value }))}
                        required
                        className="w-full rounded-lg border border-slate-200 px-3 py-2 text-slate-900 shadow-sm outline-none focus:border-blue-500 focus:ring-2 focus:ring-blue-100"
                      />
                    </label>

                    <label className="block space-y-2">
                      <span className="text-sm font-semibold text-slate-700">Type</span>
                      <select
                        value={form.type}
                        onChange={(e) => setForm((f) => ({ ...f, type: e.target.value as AccountType }))}
                        className="w-full rounded-lg border border-slate-200 px-3 py-2 text-slate-900 shadow-sm outline-none focus:border-blue-500 focus:ring-2 focus:ring-blue-100"
                      >
                        <option value="cash">Cash</option>
                        <option value="bank">Bank</option>
                        <option value="card">Card</option>
                        <option value="ewallet">E-wallet</option>
                      </select>
                    </label>

                    <label className="block space-y-2">
                      <span className="text-sm font-semibold text-slate-700">Currency</span>
                      <input
                        value={form.currency}
                        onChange={(e) => setForm((f) => ({ ...f, currency: e.target.value }))}
                        required
                        className="w-full rounded-lg border border-slate-200 px-3 py-2 text-slate-900 shadow-sm outline-none focus:border-blue-500 focus:ring-2 focus:ring-blue-100"
                      />
                    </label>

                    <label className="block space-y-2">
                      <span className="text-sm font-semibold text-slate-700">Initial balance</span>
                      <input
                        type="number"
                        step="0.01"
                        value={form.balanceSnapshot}
                        onChange={(e) => setForm((f) => ({ ...f, balanceSnapshot: e.target.value }))}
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
                    {status && !error && <div className="rounded-lg border border-emerald-200 bg-emerald-50 px-3 py-2 text-sm text-emerald-700">{status}</div>}

                    <div className="flex justify-end gap-3">
                      <button
                        type="button"
                        className="rounded-lg border border-slate-200 px-4 py-2 text-sm font-semibold text-slate-700 hover:bg-slate-50"
                        onClick={closeModal}
                      >
                        Cancel
                      </button>
                      <button
                        type="submit"
                        disabled={submitting}
                        className="rounded-lg bg-blue-600 px-4 py-2 text-sm font-semibold text-white shadow-sm transition hover:bg-blue-700 focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-blue-500 disabled:cursor-not-allowed disabled:opacity-70"
                      >
                        {submitting ? (editing ? "Saving…" : "Creating…") : editing ? "Save changes" : "Create account"}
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
