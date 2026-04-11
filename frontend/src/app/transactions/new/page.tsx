"use client";

import { FormEvent, useCallback, useEffect, useMemo, useState } from "react";
import { AlertTriangle, CheckCircle2, Loader2 } from "lucide-react";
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

export default function NewTransactionPage() {
  const { t } = useI18n();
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
          const safeType: TransactionFormCategory["type"] = normalizedType === "income" || normalizedType === "expense" ? normalizedType : "expense";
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
      <div className="space-y-6">
        <div className="grid gap-6 xl:grid-cols-[minmax(0,1.2fr)_380px] xl:items-start">
          <div className="space-y-4 xl:sticky xl:top-28">
            <section className="app-card overflow-hidden px-5 py-5 md:px-6 md:py-6">
              <div className="space-y-5">
                <div className="space-y-2">
                  <p className="eyebrow-label">{t("transactions.rapid.modeRapid")}</p>
                  <h2 className="max-w-2xl text-[28px] font-semibold leading-[1.08] tracking-[-0.03em] text-slate-950 md:text-[34px]">
                    {t("transactions.rapid.heroTitle")}
                  </h2>
                  <p className="max-w-2xl text-sm leading-6 text-slate-600 md:text-[15px]">{t("transactions.rapid.heroDescription")}</p>
                </div>

                <div className="grid gap-3 md:grid-cols-3">
                  {[t("transactions.rapid.habit1"), t("transactions.rapid.habit2"), t("transactions.rapid.habit3")].map((habit, index) => (
                    <div
                      key={habit}
                      className="rounded-[24px] border border-[color:var(--border-soft)] bg-[linear-gradient(180deg,rgba(255,255,255,0.96),rgba(246,249,252,0.96))] px-4 py-4 shadow-[0_12px_28px_rgba(15,23,42,0.05)]"
                    >
                      <span className="inline-flex h-7 w-7 items-center justify-center rounded-full bg-[var(--brand-soft)] text-xs font-bold text-[var(--brand-strong)]">
                        {index + 1}
                      </span>
                      <p className="mt-3 text-sm leading-6 text-slate-600">{habit}</p>
                    </div>
                  ))}
                </div>
              </div>
            </section>

            <form onSubmit={handleRapidSubmit} className="space-y-4">
              <section className="app-card px-5 py-5 md:px-6 md:py-6">
                <div className="mb-5 flex flex-wrap items-start justify-between gap-4">
                  <div>
                    <p className="eyebrow-label">{t("transactions.rapid.modeRapid")}</p>
                    <h2 className="mt-2 text-xl font-semibold text-slate-950">{t("transactions.rapid.laneTitle")}</h2>
                  </div>
                  <div className="rounded-2xl border border-[color:var(--border-soft)] bg-[var(--brand-soft)] px-3 py-2 text-right">
                    <p className="text-[11px] font-semibold uppercase tracking-[0.2em] text-[var(--brand-strong)]">{t("transactions.rapid.date")}</p>
                    <p className="text-sm font-semibold text-slate-900">{rapidForm.txnDate}</p>
                  </div>
                </div>

                <TransactionFormFields
                  form={rapidForm}
                  setForm={setRapidForm}
                  accounts={accounts}
                  categories={categories}
                  showManageCategories={false}
                />

                <div className="mt-5 flex flex-wrap items-center justify-between gap-3 border-t border-slate-200/80 pt-4">
                  <p className="text-xs font-medium text-slate-500">{t("transactions.rapid.hintEnter")}</p>
                  <Button
                    type="submit"
                    variant="primary"
                    size="lg"
                    loading={rapidSaving}
                    loadingLabel={t("transactions.rapid.state.processing")}
                    disabled={rapidSaving || loadingRefs}
                  >
                    {t("transactions.rapid.saveNext")}
                  </Button>
                </div>
              </section>
            </form>

            {loadingRefs && <div className="app-card-subtle px-4 py-3 text-sm text-slate-500">{t("common.loading")}</div>}
            {rapidError && <div className="rounded-2xl border border-rose-200 bg-rose-50 px-4 py-3 text-sm text-rose-700 shadow-sm">{rapidError}</div>}
            {rapidStatus && !rapidError && <div className="rounded-2xl border border-emerald-200 bg-emerald-50 px-4 py-3 text-sm text-emerald-700 shadow-sm">{rapidStatus}</div>}
          </div>

          <section className="app-card px-4 py-4 md:px-5 md:py-5">
            <div className="flex items-start justify-between gap-3">
              <div>
                <p className="eyebrow-label">{t("transactions.rapid.recentTitle")}</p>
                <h2 className="mt-2 text-lg font-semibold text-slate-950">{t("transactions.rapid.trailTitle")}</h2>
                <p className="mt-2 max-w-sm text-sm leading-6 text-slate-500">{t("transactions.rapid.trailDescription")}</p>
              </div>
              <p className="inline-flex min-w-[44px] items-center justify-center rounded-full border border-slate-200 bg-white px-3 py-1 text-xs font-semibold text-slate-500">
                {recentCaptures.length}
              </p>
            </div>

            {recentCaptures.length === 0 && (
              <div className="mt-5 rounded-[24px] border border-dashed border-slate-300 bg-[linear-gradient(180deg,rgba(255,255,255,0.9),rgba(248,250,252,0.92))] px-4 py-8 text-center">
                <p className="text-sm font-semibold text-slate-800">{t("transactions.rapid.recentEmptyTitle")}</p>
                <p className="mt-1 text-sm text-slate-500">{t("transactions.rapid.recentEmpty")}</p>
              </div>
            )}

            <div className="mt-5 max-h-[70vh] space-y-3 overflow-y-auto pr-1">
              {recentCaptures.map((item) => {
                const subtitle =
                  item.type === "transfer"
                    ? `${accountName(item.accountId)} -> ${accountName(item.toAccountId)}`
                    : `${categoryName(item.categoryId)} • ${accountName(item.accountId)}`;
                return (
                  <div
                    key={item.id}
                    className={`rounded-[24px] border px-4 py-3 shadow-sm ${
                      item.saveState === "saved"
                        ? "border-emerald-200 bg-[linear-gradient(180deg,rgba(236,253,245,0.98),rgba(255,255,255,0.96))]"
                        : item.saveState === "error"
                          ? "border-rose-200 bg-[linear-gradient(180deg,rgba(255,241,242,0.98),rgba(255,255,255,0.96))]"
                          : "border-slate-200 bg-[linear-gradient(180deg,rgba(239,246,255,0.9),rgba(255,255,255,0.96))]"
                    }`}
                  >
                    <div className="flex items-start justify-between gap-3">
                      <div>
                        <p className="text-sm font-semibold text-slate-900">{typeLabel(item.type)}</p>
                        <p className="text-xs text-slate-500">{subtitle}</p>
                        {item.note ? <p className="mt-2 rounded-xl bg-white/70 px-2.5 py-1.5 text-xs text-slate-500">{item.note}</p> : null}
                      </div>
                      <div className="text-right">
                        <p className="text-sm font-semibold text-slate-950">
                          {item.currency ? `${item.currency} ` : ""}
                          {formatAmount(item.amount)}
                        </p>
                        <div className="mt-2">{rapidStateBadge(item)}</div>
                      </div>
                    </div>
                    {item.error ? <p className="mt-3 rounded-xl bg-rose-50 px-3 py-2 text-xs text-rose-700">{item.error}</p> : null}
                  </div>
                );
              })}
            </div>
          </section>
        </div>
      </div>
    </ProtectedShell>
  );
}
