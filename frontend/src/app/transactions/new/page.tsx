"use client";

import { FormEvent, useCallback, useEffect, useMemo, useState } from "react";
import { AlertTriangle, ArrowDownLeft, ArrowLeftRight, ArrowUpRight, CheckCircle2, Info, Loader2, Sparkles, X } from "lucide-react";
import { Button } from "../../../components/button";
import { ProtectedShell } from "../../../components/protected-shell";
import { useI18n } from "../../../components/i18n-provider";
import {
  TransactionFormAccount,
  TransactionFormCategory,
  TransactionFormFields,
  TransactionFormModel,
  TransactionType,
} from "../../../components/transaction-form-fields";
import { formatNumberAmount } from "../../../lib/money-format";
import { isUiDemoMode } from "../../../lib/ui-demo-mode";
import { demoAccounts, demoCategories, demoTransactions, formatVnd } from "../../../lib/ui-demo-data";
import { Surface } from "../../../components/ui/surface";
import { EmptyState } from "../../../components/ui/empty-state";

type ApiListResponse<T> = { items?: T[] };
type ApiError = { error?: { code?: string; message?: string }; code?: string; message?: string };
type RapidCaptureState = "processing" | "saved" | "error";

type RapidCaptureItem = {
  id: string;
  type: TransactionType;
  accountId: string;
  toAccountId: string;
  categoryId: string;
  amount: number;
  currency: string;
  note: string;
  txnDate: string;
  saveState: RapidCaptureState;
  error: string | null;
  createdAt: number;
};

type TxnInput = {
  type: TransactionType;
  accountId: string;
  toAccountId: string;
  categoryId: string;
  amount: string;
  note: string;
};

const DEFAULT_API_BASE_URL = process.env.NEXT_PUBLIC_API_BASE_URL ?? "/api";
const API_BASE_URL = DEFAULT_API_BASE_URL.trim().replace(/\/+$/, "");

function currentDateInput() {
  const now = new Date();
  const y = now.getFullYear();
  const m = String(now.getMonth() + 1).padStart(2, "0");
  const d = String(now.getDate()).padStart(2, "0");
  return `${y}-${m}-${d}`;
}

function extractErrorMessage(payload: unknown): string {
  if (!payload) return "Request failed. The server did not return a response.";
  if (typeof payload === "string") return payload;
  if (typeof payload === "object") {
    const err = payload as ApiError;
    if (err.error) return [err.error.code, err.error.message].filter(Boolean).join(" — ") || "Request failed.";
    return [err.code, err.message].filter(Boolean).join(" — ") || "Request failed.";
  }
  return "Request failed.";
}

function createRowId() {
  if (typeof crypto !== "undefined" && typeof crypto.randomUUID === "function") {
    return crypto.randomUUID();
  }
  return `${Date.now()}-${Math.random().toString(16).slice(2)}`;
}

function generateCommandKey(prefix: string) {
  if (typeof crypto !== "undefined" && typeof crypto.randomUUID === "function") {
    return `${prefix}-${crypto.randomUUID()}`;
  }
  return `${prefix}-${Date.now()}-${Math.random().toString(16).slice(2)}`;
}

function formatAmount(value: number) {
  return formatNumberAmount(Number(value || 0));
}

function formatDisplayDate(value: string, locale: string) {
  const parsed = new Date(`${value}T00:00:00`);
  if (Number.isNaN(parsed.getTime())) return value;
  return new Intl.DateTimeFormat(locale, {
    weekday: "long",
    year: "numeric",
    month: "long",
    day: "numeric",
  }).format(parsed);
}

export default function NewTransactionPage() {
  const { t, lang } = useI18n();
  if (isUiDemoMode()) {
    const locale = lang === "vi" ? "vi-VN" : lang === "ja" ? "ja-JP" : "en-US";
    return (
      <ProtectedShell title={t("transactions.new")} showRouteBreadcrumb={false} hideContentHeader>
        <Surface padding="md" className="space-y-4">
          <div className="flex items-start justify-between gap-4">
            <div>
              <p className="eyebrow-label">{t("shell.capture")}</p>
              <h1 className="headline-lg mt-2 text-[var(--color-text-strong)]">{t("transactions.new")}</h1>
              <p className="body-md mt-2 text-[var(--color-text-muted)]">
                Demo mode: saving is disabled. Use this screen to validate layout, copy, and interaction affordances.
              </p>
            </div>
            <Button variant="primary" disabled>
              {lang === "vi" ? "Lưu giao dịch" : t("transactions.buttons.create")}
            </Button>
          </div>

          <div className="grid gap-4 lg:grid-cols-2">
            <Surface padding="md" className="space-y-3">
              <p className="eyebrow-label">{t("transactions.rapid.laneTitle")}</p>
              <div className="grid gap-3 md:grid-cols-2">
                <label className="block">
                  <span className="field-label">{t("transactions.modal.type")}</span>
                  <select className="body-md mt-2 w-full rounded-[14px] border border-[var(--color-border-default)] bg-white px-3.5 py-3 shadow-[var(--shadow-soft)]">
                    <option value="expense">{t("calendar.type.expense")}</option>
                    <option value="income">{t("calendar.type.income")}</option>
                    <option value="transfer">{t("calendar.type.transfer")}</option>
                  </select>
                </label>
                <label className="block">
                  <span className="field-label">{t("transactions.modal.account")}</span>
                  <select className="body-md mt-2 w-full rounded-[14px] border border-[var(--color-border-default)] bg-white px-3.5 py-3 shadow-[var(--shadow-soft)]">
                    {demoAccounts.map((a) => (
                      <option key={a.id} value={a.id}>
                        {a.name} ({a.currency})
                      </option>
                    ))}
                  </select>
                </label>
                <label className="block md:col-span-2">
                  <span className="field-label">{t("transactions.modal.category")}</span>
                  <select className="body-md mt-2 w-full rounded-[14px] border border-[var(--color-border-default)] bg-white px-3.5 py-3 shadow-[var(--shadow-soft)]">
                    {demoCategories.map((c) => (
                      <option key={c.id} value={c.id}>
                        {c.name} ({c.type})
                      </option>
                    ))}
                  </select>
                </label>
                <label className="block">
                  <span className="field-label">{t("transactions.modal.amount")}</span>
                  <input
                    inputMode="numeric"
                    placeholder="0"
                    className="body-md mt-2 w-full rounded-[14px] border border-[var(--color-border-default)] bg-white px-3.5 py-3 shadow-[var(--shadow-soft)]"
                  />
                </label>
                <label className="block">
                  <span className="field-label">{t("transactions.modal.date")}</span>
                  <input
                    type="date"
                    defaultValue={new Date().toISOString().slice(0, 10)}
                    className="body-md mt-2 w-full rounded-[14px] border border-[var(--color-border-default)] bg-white px-3.5 py-3 shadow-[var(--shadow-soft)]"
                  />
                </label>
                <label className="block md:col-span-2">
                  <span className="field-label">{t("transactions.modal.note")}</span>
                  <textarea
                    rows={3}
                    placeholder={lang === "vi" ? "Ví dụ: bữa trưa" : "Example: lunch"}
                    className="body-md mt-2 w-full rounded-[14px] border border-[var(--color-border-default)] bg-white px-3.5 py-3 shadow-[var(--shadow-soft)]"
                  />
                </label>
              </div>
            </Surface>

            <Surface padding="md" className="space-y-3">
              <p className="eyebrow-label">{t("transactions.rapid.trailTitle")}</p>
              {demoTransactions.length === 0 ? (
                <EmptyState title={t("transactions.rapid.recentEmptyTitle")} description={t("transactions.rapid.recentEmpty")} />
              ) : (
                <div className="grid gap-2">
                  {demoTransactions.slice(0, 5).map((tx) => (
                    <div key={tx.id} className="rounded-[14px] border border-[var(--color-border-subtle)] bg-[var(--color-surface-muted)] px-4 py-3">
                      <div className="flex items-start justify-between gap-3">
                        <div className="min-w-0">
                          <p className="title-sm truncate text-[var(--color-text-strong)]">{tx.title}</p>
                          <p className="body-sm truncate text-[var(--color-text-muted)]">{tx.subtitle}</p>
                        </div>
                        <p className="title-sm shrink-0 text-[var(--color-text-strong)]">{formatVnd(tx.amount)}đ</p>
                      </div>
                      <p className="body-sm mt-2 text-[var(--color-text-muted)]">
                        {new Date(`${tx.dateKey}T00:00:00`).toLocaleDateString(locale)} · {tx.timeLabel}
                      </p>
                    </div>
                  ))}
                </div>
              )}
            </Surface>
          </div>
        </Surface>
      </ProtectedShell>
    );
  }
  const [accounts, setAccounts] = useState<TransactionFormAccount[]>([]);
  const [categories, setCategories] = useState<TransactionFormCategory[]>([]);
  const [loadingRefs, setLoadingRefs] = useState(false);

  const [rapidForm, setRapidForm] = useState<TransactionFormModel>({
    type: "expense",
    accountId: "",
    toAccountId: "",
    categoryId: "",
    amount: "",
    txnDate: currentDateInput(),
    note: "",
  });
  const [rapidSaving, setRapidSaving] = useState(false);
  const [rapidError, setRapidError] = useState<string | null>(null);
  const [rapidStatus, setRapidStatus] = useState<string | null>(null);
  const [recentCaptures, setRecentCaptures] = useState<RapidCaptureItem[]>([]);
  const [showHint, setShowHint] = useState(false);

  const token = useMemo(() => (typeof window !== "undefined" ? localStorage.getItem("accessToken") || "" : ""), []);

  const request = useCallback(
    async <T,>(path: string, options?: RequestInit): Promise<T> => {
      const headers = new Headers(options?.headers || {});
      if (token) headers.set("Authorization", `Bearer ${token}`);
      if (!(options?.body instanceof FormData) && !headers.has("Content-Type")) {
        headers.set("Content-Type", "application/json");
      }
      const res = await fetch(`${API_BASE_URL}${path}`, { ...options, headers });
      const text = await res.text();
      let payload: unknown = null;
      try {
        payload = text ? JSON.parse(text) : null;
      } catch {
        payload = text;
      }
      if (!res.ok) throw new Error(extractErrorMessage(payload));
      return payload as T;
    },
    [token],
  );

  useEffect(() => {
    if (typeof window === "undefined") return;
    const params = new URLSearchParams(window.location.search);
    const date = params.get("date");
    if (!date || !/^\d{4}-\d{2}-\d{2}$/.test(date)) return;
    setRapidForm((prev) => ({ ...prev, txnDate: date }));
  }, []);

  useEffect(() => {
    const loadRefs = async () => {
      setLoadingRefs(true);
      setRapidError(null);
      try {
        const [acctRes, catRes] = await Promise.all([
          request<ApiListResponse<TransactionFormAccount> | TransactionFormAccount[]>("/accounts"),
          request<ApiListResponse<TransactionFormCategory> | TransactionFormCategory[]>("/categories"),
        ]);
        const acctItems = Array.isArray(acctRes) ? acctRes : acctRes.items || [];
        const catItemsRaw = (Array.isArray(catRes) ? catRes : catRes.items || (catRes as any).data || []) as TransactionFormCategory[];
        const catItems = catItemsRaw.map((cat) => {
          const normalizedType = typeof cat.type === "string" ? cat.type.toLowerCase() : cat.type;
          const safeType: TransactionFormCategory["type"] =
            normalizedType === "income" || normalizedType === "expense" ? normalizedType : "expense";
          return { ...cat, type: safeType };
        });
        setAccounts(acctItems);
        setCategories(catItems);
      } catch (err: any) {
        setRapidError(err?.message || t("transactions.errors.loadRefs"));
      } finally {
        setLoadingRefs(false);
      }
    };
    loadRefs();
  }, [request, t]);

  const accountCurrency = useCallback(
    (id?: string) => accounts.find((account) => account.id === id)?.currency || "",
    [accounts],
  );

  const validateInput = useCallback(
    (input: TxnInput) => {
      const amount = Number(input.amount || 0);
      if (!input.accountId) return t("transactions.errors.accountRequired");
      if (input.type === "transfer") {
        if (!input.toAccountId) return t("transactions.errors.toAccountRequired");
        if (input.toAccountId === input.accountId) return t("transactions.errors.toAccountRequired");
      } else {
        if (!input.categoryId) return t("transactions.errors.categoryRequired");
        const currency = accountCurrency(input.accountId);
        if (!currency) return t("transactions.errors.accountCurrencyMissing");
      }
      if (!Number.isFinite(amount) || amount <= 0) return t("transactions.errors.amountInvalid");
      return null;
    },
    [accountCurrency, t],
  );

  const submitTransaction = useCallback(
    async (input: TxnInput, dateKey: string) => {
      const amount = Number(input.amount || 0);
      if (input.type === "transfer") {
        await request("/transactions", {
          method: "POST",
          body: JSON.stringify({
            commandKey: generateCommandKey("transfer"),
            type: "transfer",
            accountId: input.accountId,
            toAccountId: input.toAccountId,
            amount,
            txnDate: dateKey || null,
            note: input.note || null,
          }),
        });
        return;
      }

      const currency = accountCurrency(input.accountId).trim().toUpperCase();
      await request("/transactions", {
        method: "POST",
        body: JSON.stringify({
          commandKey: generateCommandKey("record"),
          type: input.type,
          accountId: input.accountId,
          categoryId: input.categoryId || null,
          amount,
          currency,
          txnDate: dateKey || null,
          note: input.note || null,
        }),
      });
    },
    [accountCurrency, request],
  );

  const clearRapidDraft = () => {
    setRapidForm((prev) => ({
      ...prev,
      amount: "",
      note: "",
      categoryId: prev.type === "transfer" ? "" : prev.categoryId,
      toAccountId: prev.type === "transfer" ? "" : prev.toAccountId,
    }));
  };

  const handleRapidSubmit = async (event: FormEvent) => {
    event.preventDefault();
    if (rapidSaving || loadingRefs) return;

    setRapidError(null);
    setRapidStatus(null);

    const issue = validateInput(rapidForm);
    if (issue) {
      setRapidError(issue);
      return;
    }

    const itemId = createRowId();
    const amount = Number(rapidForm.amount || 0);
    const currency = rapidForm.type === "transfer" ? "" : accountCurrency(rapidForm.accountId).trim().toUpperCase();

    setRapidSaving(true);
    const nextCapture: RapidCaptureItem = {
      id: itemId,
      type: rapidForm.type,
      accountId: rapidForm.accountId,
      toAccountId: rapidForm.toAccountId,
      categoryId: rapidForm.categoryId,
      amount,
      currency,
      note: rapidForm.note,
      txnDate: rapidForm.txnDate,
      saveState: "processing",
      error: null,
      createdAt: Date.now(),
    };
    setRecentCaptures((prev) => [nextCapture, ...prev].slice(0, 20));

    try {
      await submitTransaction(rapidForm, rapidForm.txnDate);
      setRecentCaptures((prev) =>
        prev.map((item) => (item.id === itemId ? { ...item, saveState: "saved", error: null } : item)),
      );
      setRapidStatus(t("transactions.rapid.saved"));
      setRapidForm((prev) => ({ ...prev, amount: "", note: "" }));
    } catch (err: any) {
      const message = err?.message || t("transactions.errors.saveFailed");
      setRapidError(message);
      setRecentCaptures((prev) =>
        prev.map((item) => (item.id === itemId ? { ...item, saveState: "error", error: message } : item)),
      );
    } finally {
      setRapidSaving(false);
    }
  };

  const typeLabel = (value: TransactionType) => t(`calendar.type.${value}`);
  const accountName = (id: string) => accounts.find((account) => account.id === id)?.name || id;
  const categoryName = (id: string) => categories.find((category) => category.id === id)?.name || t("calendar.labels.uncategorized");
  const locale = lang === "vi" ? "vi-VN" : lang === "ja" ? "ja-JP" : "en-US";
  const displayDate = formatDisplayDate(rapidForm.txnDate, locale);
  const hintCards = [
    {
      title: `${t("calendar.type.expense")} / ${t("calendar.type.income")} / ${t("calendar.type.transfer")}`,
      description: t("transactions.rapid.habit1"),
    },
    {
      title: t("transactions.rapid.hintEnter"),
      description: t("transactions.rapid.habit2"),
    },
    {
      title: t("transactions.rapid.trailTitle"),
      description: t("transactions.rapid.habit3"),
    },
  ];
  const summaryIncome = recentCaptures.filter((item) => item.type === "income").reduce((sum, item) => sum + item.amount, 0);
  const summaryExpense = recentCaptures
    .filter((item) => item.type === "expense" || item.type === "transfer")
    .reduce((sum, item) => sum + item.amount, 0);
  const summaryProgress = summaryIncome > 0 ? Math.min(100, Math.round((Math.abs(summaryExpense) / summaryIncome) * 100)) : 0;

  const rapidStateBadge = (item: RapidCaptureItem) => {
    if (item.saveState === "processing") {
      return (
        <span className="inline-flex items-center gap-1 rounded-full bg-blue-50 px-2 py-1 text-[11px] font-semibold text-blue-700">
          <Loader2 className="h-3.5 w-3.5 animate-spin" />
          {t("transactions.rapid.state.processing")}
        </span>
      );
    }
    if (item.saveState === "saved") {
      return (
        <span className="inline-flex items-center gap-1 rounded-full bg-emerald-50 px-2 py-1 text-[11px] font-semibold text-emerald-700">
          <CheckCircle2 className="h-3.5 w-3.5" />
          {t("transactions.rapid.state.saved")}
        </span>
      );
    }
    return (
      <span className="inline-flex items-center gap-1 rounded-full bg-rose-50 px-2 py-1 text-[11px] font-semibold text-rose-700">
        <AlertTriangle className="h-3.5 w-3.5" />
        {t("transactions.rapid.state.error")}
      </span>
    );
  };

  return (
    <ProtectedShell title={t("transactions.new")} showRouteBreadcrumb={false} hideContentHeader>
      <div className="grid min-h-[calc(100vh-73px)] gap-0 xl:grid-cols-[minmax(0,1fr)_312px]">
        <div className="min-w-0 space-y-5">
          <div className="flex items-start justify-between gap-4">
            <div>
              <h1 className="text-lg font-extrabold text-[var(--color-text-strong)]">{t("transactions.new")}</h1>
              <p className="mt-1 text-sm text-[var(--color-text-muted)]">{displayDate}</p>
            </div>
            <button
              type="button"
              onClick={() => setShowHint((value) => !value)}
              className={`inline-flex items-center gap-1.5 rounded-full border px-3 py-2 text-xs font-semibold transition ${
                showHint
                  ? "border-[var(--color-border-default)] bg-[var(--color-bg-subtle)] text-[var(--color-text-base)]"
                  : "border-[var(--color-border-default)] bg-transparent text-[var(--color-text-muted)] hover:bg-[var(--color-surface-muted)]"
              }`}
            >
              <Info className="h-3.5 w-3.5" />
              {lang === "vi" ? "Hướng dẫn" : "Help"}
            </button>
          </div>

          {showHint ? (
            <div className="relative grid gap-4 rounded-xl border border-[var(--color-primary-100)] bg-[var(--color-primary-50)] px-5 py-4 md:grid-cols-3">
              <button
                type="button"
                onClick={() => setShowHint(false)}
                className="absolute right-2 top-2 inline-flex h-7 w-7 items-center justify-center rounded-md text-[var(--color-text-muted)] transition hover:bg-white/70"
              >
                <X className="h-3.5 w-3.5" />
              </button>
              {hintCards.map((item) => (
                <div key={item.title}>
                  <div className="mb-1 text-xs font-bold text-[var(--color-primary-900)]">{item.title}</div>
                  <p className="text-xs leading-5 text-[var(--color-text-muted)]">{item.description}</p>
                </div>
              ))}
            </div>
          ) : null}

          {loadingRefs ? <div className="rounded-xl border border-[var(--color-border-default)] bg-white px-4 py-3 text-sm text-slate-500">{t("common.loading")}</div> : null}
          {rapidError ? <div className="rounded-xl border border-rose-200 bg-rose-50 px-4 py-3 text-sm text-rose-700">{rapidError}</div> : null}
          {rapidStatus && !rapidError ? <div className="rounded-xl border border-emerald-200 bg-emerald-50 px-4 py-3 text-sm text-emerald-700">{rapidStatus}</div> : null}

          <form onSubmit={handleRapidSubmit}>
            <section className="overflow-hidden rounded-[20px] border border-[var(--color-border-default)] bg-[var(--color-surface-default)] shadow-[0_8px_28px_rgba(17,19,18,0.06)]">
              <TransactionFormFields
                form={rapidForm}
                setForm={setRapidForm}
                accounts={accounts}
                categories={categories}
                showManageCategories={false}
              />

              <div className="flex gap-2 px-5 py-4">
                <Button
                  type="submit"
                  variant="primary"
                  size="lg"
                  className="h-12 flex-1 rounded-[12px] bg-[linear-gradient(135deg,var(--color-primary-800)_0%,#36b28e_100%)] text-sm font-bold shadow-[0_8px_20px_rgba(29,140,112,0.24)]"
                  loading={rapidSaving}
                  loadingLabel={t("transactions.rapid.state.processing")}
                  disabled={rapidSaving || loadingRefs}
                  leftIcon={<Sparkles className="h-4 w-4" />}
                >
                  {lang === "vi" ? "Lưu giao dịch" : t("transactions.rapid.saveNext")}
                </Button>
                <button
                  type="button"
                  onClick={clearRapidDraft}
                  className="rounded-[10px] border border-[var(--color-border-default)] px-5 text-sm font-semibold text-[var(--color-text-muted)] transition hover:bg-[var(--color-surface-muted)]"
                >
                  {lang === "vi" ? "Xóa" : "Clear"}
                </button>
              </div>
            </section>
          </form>
        </div>

        <aside className="mt-[-1px] flex min-h-[calc(100vh-73px)] flex-col overflow-hidden border-l border-[var(--color-border-subtle)] bg-[var(--color-surface-default)]">
          <div className="border-b border-[var(--color-border-subtle)] px-4 py-4">
            <div className="flex items-center justify-between">
              <div className="flex items-center gap-2">
                <Sparkles className="h-3.5 w-3.5 text-[var(--color-primary-600)]" />
                <span className="text-xs font-bold text-[var(--color-text-base)]">
                  {lang === "vi" ? "Vừa ghi nhận" : t("transactions.rapid.recentTitle")}
                </span>
              </div>
              <span className="rounded-full border border-[var(--color-primary-100)] bg-[var(--color-primary-100)] px-2 py-0.5 text-[11px] font-bold text-[var(--color-primary-900)]">
                {recentCaptures.length}
              </span>
            </div>
            <p className="mt-2 text-xs leading-5 text-[var(--color-text-muted)]">
              {lang === "vi" ? "Kiểm tra lại để phát hiện phân loại nhầm." : t("transactions.rapid.trailDescription")}
            </p>
          </div>

          <div className="flex flex-1 flex-col gap-2 overflow-y-auto px-3 py-3">
            {recentCaptures.length === 0 ? (
              <div className="flex flex-1 flex-col items-center justify-center px-5 py-10 text-center text-[var(--color-text-muted)]">
                <div className="mb-3 inline-flex h-11 w-11 items-center justify-center rounded-xl border border-[var(--color-border-default)] bg-[var(--color-bg-subtle)]">
                  <Sparkles className="h-4.5 w-4.5 text-[var(--color-primary-400)]" />
                </div>
                <div className="text-sm font-bold text-[var(--color-text-base)]">{t("transactions.rapid.recentEmptyTitle")}</div>
                <div className="mt-1 text-xs leading-5">{t("transactions.rapid.recentEmpty")}</div>
              </div>
            ) : (
              recentCaptures.map((item) => {
                const subtitle =
                  item.type === "transfer"
                    ? `${accountName(item.accountId)} -> ${accountName(item.toAccountId)}`
                    : `${categoryName(item.categoryId)} • ${accountName(item.accountId)}`;
                return (
                  <div
                    key={item.id}
                    className={`flex items-center gap-3 rounded-[10px] border px-3 py-3 ${
                      item.saveState === "saved"
                        ? "border-[var(--color-border-subtle)] bg-[var(--color-surface-muted)]"
                        : item.saveState === "error"
                          ? "border-rose-200 bg-rose-50"
                          : "border-slate-200 bg-slate-50"
                    }`}
                  >
                    <div
                      className={`inline-flex h-8 w-8 shrink-0 items-center justify-center rounded-lg border ${
                        item.type === "expense"
                          ? "border-[var(--color-error-300)] bg-[var(--color-error-50)] text-[var(--color-error-700)]"
                          : item.type === "income"
                            ? "border-[var(--color-success-200)] bg-[var(--color-success-50)] text-[var(--color-success-700)]"
                            : "border-[var(--color-primary-400)] bg-[var(--color-primary-50)] text-[var(--color-primary-700)]"
                      }`}
                    >
                      {item.type === "expense" ? <ArrowDownLeft className="h-3.5 w-3.5" /> : null}
                      {item.type === "income" ? <ArrowUpRight className="h-3.5 w-3.5" /> : null}
                      {item.type === "transfer" ? <ArrowLeftRight className="h-3.5 w-3.5" /> : null}
                    </div>
                    <div className="min-w-0 flex-1">
                      <div className="flex items-start justify-between gap-3">
                        <div className="min-w-0">
                          <p className="truncate text-sm font-semibold text-[var(--color-text-strong)]">
                            {item.note || typeLabel(item.type)}
                          </p>
                          <p className="truncate text-xs text-[var(--color-text-muted)]">{subtitle}</p>
                        </div>
                        <div className="shrink-0 text-right">
                          <p
                            className={`text-sm font-semibold ${
                              item.type === "income" ? "text-emerald-600" : "text-rose-600"
                            }`}
                          >
                            {item.currency ? `${item.currency} ` : ""}
                            {item.type === "income" ? "+" : "-"}
                            {formatAmount(item.amount)}
                          </p>
                          <div className="mt-1">{rapidStateBadge(item)}</div>
                        </div>
                      </div>
                      {item.error ? <p className="mt-2 rounded-lg bg-rose-50 px-2.5 py-2 text-xs text-rose-700">{item.error}</p> : null}
                    </div>
                  </div>
                );
              })
            )}
          </div>

          <div className="border-t border-[var(--color-border-subtle)] bg-[var(--color-surface-muted)] p-3">
            <div className="rounded-2xl border border-[var(--color-primary-100)] bg-[linear-gradient(180deg,#f8fffc_0%,#f4faf7_100%)] px-4 py-4">
              <p className="text-[12px] font-semibold uppercase tracking-[0.04em] text-[var(--color-text-base)]">
                {lang === "vi" ? "Tháng 4 — Tổng quan" : "Monthly summary"}
              </p>
              <div className="mt-3 grid grid-cols-2 gap-4">
                <div>
                  <p className="text-xs text-[var(--color-text-muted)]">{t("calendar.type.expense")}</p>
                  <p className="mt-1 text-[15px] font-bold text-rose-600">-{formatAmount(summaryExpense)}</p>
                </div>
                <div>
                  <p className="text-xs text-[var(--color-text-muted)]">{t("calendar.type.income")}</p>
                  <p className="mt-1 text-[15px] font-bold text-emerald-600">+{formatAmount(summaryIncome)}</p>
                </div>
              </div>
              <div className="mt-4 h-1.5 rounded-full bg-white">
                <div className="h-full rounded-full bg-[linear-gradient(90deg,#2cb896_0%,#9de0c8_100%)]" style={{ width: `${summaryProgress}%` }} />
              </div>
              <p className="mt-2 text-[11px] text-[var(--color-text-muted)]">
                {lang === "vi" ? `${summaryProgress}% thu nhập đã chi` : `${summaryProgress}% income spent`}
              </p>
            </div>
          </div>
        </aside>
      </div>
    </ProtectedShell>
  );
}
