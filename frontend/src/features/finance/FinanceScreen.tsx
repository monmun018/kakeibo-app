"use client";

import { generateUuid } from "../../lib/uuid";

import { Dialog, DialogPanel, DialogTitle } from "@headlessui/react";
import { useCallback, useEffect, useRef, useState, type FormEvent, type ReactNode } from "react";
import Link from "next/link";
import { useI18n } from "../../components/i18n-provider";
import { useNotification } from "../../components/notification-provider";
import { Button } from "../../components/button";
import { usePageHeader } from "../../hooks/use-page-header";
import { financeCopy } from "../../i18n/finance";
import { listAccounts } from "../accounts";
import type { Account } from "../accounts";
import { listCategories } from "../categories";
import type { Category } from "../categories";
import { listTransactions } from "../transactions";
import type { Transaction } from "../transactions";
import {
  executeFinance,
  getFinance,
  previewFinance,
  type FinanceAction,
  type FinanceCommand,
  type FinancePreview,
  type FinanceSummary,
} from "./api";

const EMPTY: FinanceSummary = {
  version: 0,
  loans: [],
  cards: [],
  reconciliations: [],
  reversedOperations: [],
};
const inputClass =
  "w-full rounded-xl border border-[var(--color-border)] bg-[var(--color-surface)] px-3 py-2 text-sm disabled:opacity-60";
type FormState = {
  action: FinanceAction;
  title: string;
  key: string;
  values: Record<string, string>;
  opening: boolean;
};
const localDate = () => {
  const d = new Date();
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}-${String(d.getDate()).padStart(2, "0")}`;
};
function Field({ label, children }: { label: string; children: ReactNode }) {
  return (
    <label className="grid gap-1.5 text-sm font-medium">
      {label}
      {children}
    </label>
  );
}

export function FinanceScreen() {
  const { lang } = useI18n();
  const c = financeCopy[lang];
  const notifications = useNotification();
  const [data, setData] = useState(EMPTY),
    [accounts, setAccounts] = useState<Account[]>([]),
    [categories, setCategories] = useState<Category[]>([]);
  const [loading, setLoading] = useState(true),
    [error, setError] = useState<string | null>(null),
    [busy, setBusy] = useState(false);
  const [form, setForm] = useState<FormState | null>(null),
    [preview, setPreview] = useState<{ value: FinancePreview; command: FinanceCommand } | null>(null);
  const [search, setSearch] = useState(""),
    [transactions, setTransactions] = useState<Transaction[]>([]),
    [searching, setSearching] = useState(false);
  const generation = useRef(0),
    loadGeneration = useRef(0);
  usePageHeader({ title: c.title }, [lang]);
  const message = (e: unknown) => {
    const text =
      e instanceof Error ? `${e.message} ${"serverMessage" in e ? e.serverMessage : ""}` : JSON.stringify(e);
    if (/VERSION|PREVIEW|409/.test(text)) return c.conflict;
    if (/SOURCE_UNLOCK|ALREADY_LINKED|source.lock/i.test(text)) return c.sourceLocked;
    if (/CLOSING_DATE/.test(text)) return c.notDue;
    if (/DEPENDENT|REOPEN|FINANCE_LINKED|HAS_HISTORY/.test(text)) return c.dependency;
    if (/400|Invalid|Principal|currency|required|precedes/i.test(text)) return c.invalid;
    return c.error;
  };
  const load = useCallback(async () => {
    const current = ++loadGeneration.current;
    const [summary, wallets, cats] = await Promise.all([getFinance(), listAccounts("all"), listCategories()]);
    if (current === loadGeneration.current) {
      setData(summary);
      setAccounts(wallets);
      setCategories(cats);
    }
  }, []);
  useEffect(() => {
    let live = true;
    load()
      .catch(() => {
        if (live) setError(c.error);
      })
      .finally(() => {
        if (live) setLoading(false);
      });
    return () => {
      live = false;
      loadGeneration.current++;
    };
  }, [load, c.error]);
  const money = (value: number, currency = "JPY") =>
    new Intl.NumberFormat(lang === "vi" ? "vi-VN" : lang === "ja" ? "ja-JP" : "en-US", {
      style: "currency",
      currency,
    }).format(value);
  const moneyAccounts = accounts.filter(
    (a) => !a.archivedAt && a.type !== "card" && !data.cards.some((card) => card.accountId === a.id),
  );
  const activeAccounts = accounts.filter((a) => !a.archivedAt);
  const name = (id: string) => accounts.find((a) => a.id === id)?.name ?? "—";
  const open = (action: FinanceAction, title: string, values: Record<string, string> = {}) => {
    generation.current++;
    setPreview(null);
    setError(null);
    setSearch("");
    setForm({
      action,
      title,
      key: generateUuid(),
      opening: false,
      values: {
        direction: "borrow",
        currency: "JPY",
        date: localDate(),
        closingDay: "26",
        dueDay: "27",
        ...values,
      },
    });
  };
  const close = () => {
    if (busy) return;
    generation.current++;
    setForm(null);
    setPreview(null);
    setError(null);
  };
  const change = (key: string, value: string) => {
    setPreview(null);
    setForm((f) => (f ? { ...f, key: generateUuid(), values: { ...f.values, [key]: value } } : f));
  };
  const input = (key: string, label: string, type = "text", required = false) => (
    <Field label={label}>
      <input
        aria-label={label}
        className={inputClass}
        type={type}
        step={type === "number" ? "any" : undefined}
        required={required}
        value={form?.values[key] ?? ""}
        onChange={(e) => change(key, e.target.value)}
        max={key === "date" ? localDate() : undefined}
      />
    </Field>
  );
  const select = (key: string, label: string, options: { id: string; name: string }[], required = true) => (
    <Field label={label}>
      <select
        aria-label={label}
        className={inputClass}
        required={required}
        value={form?.values[key] ?? ""}
        onChange={(e) => change(key, e.target.value)}
      >
        <option value="">{c.select}</option>
        {options.map((o) => (
          <option key={o.id} value={o.id}>
            {o.name}
          </option>
        ))}
      </select>
    </Field>
  );
  useEffect(() => {
    if (form?.action !== "convert") return;
    let live = true;
    setSearching(true);
    const timeout = setTimeout(() => {
      listTransactions({ page: 0, size: 50, query: search })
        .then((p) => {
          if (live)
            setTransactions(
              p.items.filter(
                (t) =>
                  (t.type === "income" || t.type === "expense") &&
                  (!t.originKind || t.originKind === "regular"),
              ),
            );
        })
        .catch(() => {
          if (live) setError(c.error);
        })
        .finally(() => {
          if (live) setSearching(false);
        });
    }, 200);
    return () => {
      live = false;
      clearTimeout(timeout);
    };
  }, [form?.action, search, c.error]);
  const buildCommand = (): FinanceCommand => {
    if (!form) throw new Error("No form");
    const v = form.values;
    const command: FinanceCommand = { commandKey: form.key, expectedVersion: data.version };
    for (const key of [
      "targetId",
      "accountId",
      "toAccountId",
      "feeCategoryId",
      "date",
      "counterparty",
      "currency",
      "dueDate",
      "note",
      "transactionId",
      "kind",
    ] as const)
      if (v[key]) command[key] = v[key];
    for (const key of ["amount", "fee", "closingDay", "dueDay"] as const)
      if (v[key] !== undefined && v[key] !== "") command[key] = Number(v[key]);
    if (form.action === "create_loan") {
      command.direction = v.direction as "borrow" | "lend";
      command.openingOnly = form.opening;
    }
    if (
      [
        "activate_card",
        "reconcile",
        "convert",
        "reverse",
        "reopen_statement",
        "close_statement",
        "archive_loan",
      ].includes(form.action)
    )
      delete command.date;
    return command;
  };
  const review = async (e: FormEvent) => {
    e.preventDefault();
    if (!form || busy) return;
    setBusy(true);
    setError(null);
    const current = generation.current;
    try {
      const command = buildCommand();
      const value = await previewFinance(form.action, command);
      if (current === generation.current)
        setPreview({ value, command: { ...command, revision: value.revision } });
    } catch (e) {
      if (current === generation.current) {
        const detail =
          e instanceof Error ? `${e.message} ${"serverMessage" in e ? e.serverMessage : ""}` : "";
        if (
          /VERSION|PREVIEW/.test(detail) ||
          (typeof e === "object" && e !== null && "status" in e && e.status === 409)
        ) {
          try {
            await load();
          } catch {
            /* Preserve entered values if refresh fails. */
          }
        }
        setError(message(e));
      }
    } finally {
      if (current === generation.current) setBusy(false);
    }
  };
  const commit = async () => {
    if (!form || !preview || busy) return;
    setBusy(true);
    setError(null);
    try {
      await executeFinance(form.action, preview.command);
      notifications.success(c.saved);
      generation.current++;
      setForm(null);
      setPreview(null);
      await load();
    } catch (e) {
      const detail = e instanceof Error ? `${e.message} ${"serverMessage" in e ? e.serverMessage : ""}` : "";
      if (
        /VERSION|PREVIEW/.test(detail) ||
        (typeof e === "object" && e !== null && "status" in e && e.status === 409)
      ) {
        setPreview(null);
        try {
          await load();
        } catch {
          /* Keep the draft available when refresh also fails. */
        }
      }
      setError(message(e));
    } finally {
      setBusy(false);
    }
  };
  const actionButton = (action: FinanceAction, title: string, values: Record<string, string> = {}) => (
    <Button
      type="button"
      variant="secondary"
      onClick={() => open(action, title, values)}
      disabled={loading || busy}
    >
      {title}
    </Button>
  );
  const showMoneyForm =
    form && ["create_loan", "pay_loan", "pay_card", "reconcile", "transfer"].includes(form.action);
  const selectedAccount = accounts.find((a) => a.id === form?.values.accountId);
  const currency = selectedAccount?.currency ?? form?.values.currency ?? "JPY";
  const targetLoan = data.loans.find((l) => l.id === form?.values.targetId);
  const targetCard = data.cards.find((card) => card.accountId === form?.values.targetId);

  return (
    <div className="mx-auto grid max-w-6xl gap-6 px-4 pb-12 pt-4 sm:px-6">
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div>
          <h1 className="text-2xl font-semibold">{c.title}</h1>
          <p className="mt-1 text-sm text-[var(--color-text-muted)]">{c.description}</p>
        </div>
        <Button
          variant="secondary"
          disabled={loading || busy}
          onClick={() => {
            setError(null);
            setLoading(true);
            load()
              .catch((e) => setError(message(e)))
              .finally(() => setLoading(false));
          }}
        >
          {c.reload}
        </Button>
      </div>
      {error && !form && (
        <div role="alert" className="rounded-xl border border-red-300 p-3 text-sm">
          {error}
        </div>
      )}
      {loading ? (
        <p role="status">{c.loading}</p>
      ) : (
        <>
          <div className="flex flex-wrap gap-2">
            {actionButton("create_loan", c.addLoan)}
            {actionButton("activate_card", c.addCard)}
            {actionButton("reconcile", c.reconcile)}
            {actionButton("transfer", c.transfer)}
            {actionButton("convert", c.convert)}
            <Link className="self-center px-2 text-sm underline" href="/accounts?create=1">
              {c.createAccount}
            </Link>
          </div>
          <section aria-labelledby="finance-loans" className="grid gap-3">
            <h2 id="finance-loans" className="text-lg font-semibold">
              {c.loans}
            </h2>
            {!data.loans.length && (
              <p className="rounded-2xl border border-dashed p-5 text-sm text-[var(--color-text-muted)]">
                {c.emptyLoans}
              </p>
            )}
            <div className="grid gap-3 md:grid-cols-2">
              {data.loans.map((l) => (
                <article key={l.id} className="rounded-2xl border bg-[var(--color-surface)] p-5">
                  <div className="flex justify-between gap-3">
                    <div>
                      <h3 className="font-semibold">{l.counterparty}</h3>
                      <p className="text-sm text-[var(--color-text-muted)]">
                        {l.direction === "borrow" ? c.borrow : c.lend}
                        {l.archived ? ` · ${c.archived}` : ""}
                        {l.dueDate ? ` · ${c.dueDate}: ${l.dueDate}` : ""}
                      </p>
                    </div>
                    <div className="text-right">
                      <div className="text-xs text-[var(--color-text-muted)]">{c.outstanding}</div>
                      <strong className="text-xl tabular-nums">{money(l.outstanding, l.currency)}</strong>
                    </div>
                  </div>
                  <p className="mt-3 text-sm">
                    {c.initial}: {money(l.openingPrincipal, l.currency)}
                  </p>
                  <div className="mt-4 flex flex-wrap gap-2">
                    {!l.archived &&
                      l.outstanding > 0 &&
                      actionButton("pay_loan", l.direction === "borrow" ? c.pay : c.collect, {
                        targetId: l.id,
                        currency: l.currency,
                      })}
                    {!l.archived &&
                      l.outstanding === 0 &&
                      actionButton("archive_loan", c.archive, { targetId: l.id })}
                    {l.events.length === 0 && actionButton("reverse", c.reverse, { targetId: l.id })}
                  </div>
                  <details className="mt-4 border-t pt-3 text-sm">
                    <summary className="cursor-pointer">{c.history}</summary>
                    {!l.events.length && <p className="mt-2">{c.emptyHistory}</p>}
                    {l.events.map((e) => (
                      <div
                        key={e.operationId}
                        className="mt-3 flex flex-wrap items-center justify-between gap-2"
                      >
                        <span>
                          {e.date} · {money(e.principal, l.currency)}
                          {e.reversed ? ` · ${c.reversed}` : ""}
                        </span>
                        {!e.reversed && actionButton("reverse", c.reverse, { targetId: e.operationId })}
                      </div>
                    ))}
                  </details>
                </article>
              ))}
            </div>
          </section>
          <section aria-labelledby="finance-cards" className="grid gap-3">
            <h2 id="finance-cards" className="text-lg font-semibold">
              {c.cards}
            </h2>
            {!data.cards.length && (
              <p className="rounded-2xl border border-dashed p-5 text-sm text-[var(--color-text-muted)]">
                {c.emptyCards}
              </p>
            )}
            {data.cards.map((card) => (
              <article key={card.accountId} className="rounded-2xl border bg-[var(--color-surface)] p-5">
                <div className="flex flex-wrap items-start justify-between gap-3">
                  <div>
                    <h3 className="font-semibold">{card.name}</h3>
                    <p className="mt-1 text-sm">
                      {c.closingDay}: {card.closingDay} · {c.dueDay}: {card.dueDay}
                    </p>
                    {card.baselineStale && (
                      <div className="mt-2 text-sm text-amber-700">
                        <p>{c.stale}</p>
                        {actionButton("rebase_card", c.reconcile, { targetId: card.accountId })}
                      </div>
                    )}
                  </div>
                  {actionButton("pay_card", c.payCard, { targetId: card.accountId, currency: card.currency })}
                </div>
                <dl className="mt-4 grid grid-cols-2 gap-4 text-sm sm:grid-cols-4">
                  {[
                    [c.posted, card.postedBalance],
                    [c.book, card.bookBalance],
                    [c.carry, card.carriedDebt],
                    [c.credit, card.unallocatedCredit],
                  ].map(([label, value]) => (
                    <div key={String(label)}>
                      <dt className="text-[var(--color-text-muted)]">{label}</dt>
                      <dd className="mt-1 font-semibold tabular-nums">
                        {money(Number(value), card.currency)}
                      </dd>
                    </div>
                  ))}
                </dl>
                <div className="mt-4">
                  {actionButton("close_statement", c.close, { targetId: card.accountId })}{" "}
                  {actionButton("configure_card", c.next, {
                    targetId: card.accountId,
                    closingDay: String(card.closingDay),
                    dueDay: String(card.dueDay),
                  })}
                </div>
                {card.statements.map((s) => (
                  <div
                    key={s.id}
                    className="mt-4 flex flex-wrap items-center justify-between gap-3 border-t pt-3 text-sm"
                  >
                    <div>
                      <p>
                        {s.from} — {s.to} · {c.dueDate}: {s.dueDate}
                      </p>
                      <p className="mt-1">
                        {c.remaining}: <strong>{money(s.remaining, card.currency)}</strong> · {c.paid}:{" "}
                        {money(s.paid, card.currency)}
                        {s.stale ? ` · ${c.stale}` : ""}
                        {s.open ? ` · ${c.open}` : ""}
                      </p>
                    </div>
                    {actionButton(
                      s.open ? "close_statement" : "reopen_statement",
                      s.open ? c.reclose : c.reopen,
                      { targetId: card.accountId, transactionId: s.id },
                    )}
                  </div>
                ))}
                <details className="mt-4 border-t pt-3 text-sm">
                  <summary className="cursor-pointer">{c.history}</summary>
                  {card.payments.map((p) => (
                    <div key={p.operationId} className="mt-3 flex flex-wrap justify-between gap-2">
                      <span>
                        {p.date} · {money(p.amount, card.currency)}
                        {p.reversed ? ` · ${c.reversed}` : ""}
                      </span>
                      {!p.reversed && actionButton("reverse", c.reverse, { targetId: p.operationId })}
                    </div>
                  ))}
                </details>
              </article>
            ))}
          </section>
          <section aria-labelledby="finance-reconciliation" className="grid gap-3">
            <h2 id="finance-reconciliation" className="text-lg font-semibold">
              {c.reconciliation}
            </h2>
            {!data.reconciliations.length && (
              <p className="text-sm text-[var(--color-text-muted)]">{c.emptyChecks}</p>
            )}
            {data.reconciliations
              .slice()
              .reverse()
              .map(({ checkpoint: r, stale }) => (
                <div
                  key={r.id}
                  className="flex flex-wrap justify-between gap-3 rounded-2xl border p-4 text-sm"
                >
                  <div>
                    <strong>{name(r.accountId)}</strong> · {r.date}
                    <p className="mt-1">
                      {c.actual}: {money(r.actual, accounts.find((a) => a.id === r.accountId)?.currency)} ·{" "}
                      {c.delta}: {money(r.delta, accounts.find((a) => a.id === r.accountId)?.currency)}
                    </p>
                    <p className="mt-1 text-[var(--color-text-muted)]">
                      {r.reason}
                      {stale ? ` · ${c.stale}` : ""}
                      {r.reversed ? ` · ${c.reversed}` : ""}
                    </p>
                  </div>
                  {!r.reversed && actionButton("reverse", c.reverse, { targetId: r.id })}
                </div>
              ))}
          </section>
          <section aria-labelledby="finance-history" className="grid gap-3">
            <h2 id="finance-history" className="text-lg font-semibold">
              {c.history}
            </h2>
            {(data.operations ?? [])
              .filter((o) => o.action === "transfer" || o.action === "convert")
              .slice()
              .reverse()
              .map((operation) => (
                <article
                  key={operation.id}
                  className="flex flex-wrap items-center justify-between gap-3 rounded-2xl border p-4 text-sm"
                >
                  <span>
                    {operation.action === "transfer" ? c.transfer : c.convert} ·{" "}
                    {new Date(operation.createdAt).toLocaleString(lang)}
                  </span>
                  {operation.reversible ? (
                    actionButton("reverse", c.reverse, { targetId: operation.id })
                  ) : (
                    <span>{c.reversed}</span>
                  )}
                </article>
              ))}
          </section>
        </>
      )}
      <Dialog open={!!form} onClose={close} className="relative z-50">
        <div className="fixed inset-0 bg-black/40" aria-hidden="true" />
        <div className="fixed inset-0 overflow-y-auto p-4 sm:p-8">
          <DialogPanel className="mx-auto max-w-xl rounded-2xl bg-[var(--color-surface)] p-5 shadow-xl sm:p-6">
            <DialogTitle className="text-xl font-semibold">{form?.title}</DialogTitle>
            {form && (
              <form onSubmit={review} className="mt-5 grid gap-4">
                <fieldset disabled={busy || !!preview} className="grid gap-4 disabled:opacity-80">
                  {form.action === "create_loan" && (
                    <>
                      {input("counterparty", c.counterparty, "text", true)}
                      {select("direction", c.direction, [
                        { id: "borrow", name: c.borrow },
                        { id: "lend", name: c.lend },
                      ])}
                      <label className="flex items-start gap-2 text-sm">
                        <input
                          type="checkbox"
                          checked={form.opening}
                          onChange={(e) => {
                            setPreview(null);
                            setForm({ ...form, key: generateUuid(), opening: e.target.checked });
                          }}
                        />
                        {c.opening}
                      </label>
                      {form.opening && (
                        <p className="text-sm text-[var(--color-text-muted)]">{c.openingHint}</p>
                      )}
                      {select("currency", c.currency, [
                        { id: "JPY", name: "JPY" },
                        { id: "VND", name: "VND" },
                        { id: "USD", name: "USD" },
                      ])}
                    </>
                  )}
                  {showMoneyForm && (
                    <>
                      {!(form.action === "create_loan" && form.opening) &&
                        select(
                          "accountId",
                          c.account,
                          moneyAccounts
                            .filter(
                              (a) =>
                                (!targetLoan || a.currency === targetLoan.currency) &&
                                (!targetCard || a.currency === targetCard.currency) &&
                                (form.action !== "create_loan" || a.currency === form.values.currency),
                            )
                            .map((a) => ({ id: a.id, name: `${a.name} (${a.currency})` })),
                        )}
                      {form.action === "transfer" &&
                        select(
                          "toAccountId",
                          c.destination,
                          moneyAccounts.filter(
                            (a) =>
                              a.id !== form.values.accountId &&
                              (!selectedAccount || a.currency === selectedAccount.currency),
                          ),
                        )}
                      {input("amount", form.action === "reconcile" ? c.actual : c.principal, "number", true)}
                      {form.action !== "reconcile" && input("date", c.date, "date", true)}
                      {form.action === "create_loan" && input("dueDate", c.dueDate, "date")}
                    </>
                  )}
                  {(form.action === "activate_card" || form.action === "configure_card") && (
                    <>
                      {form.action === "activate_card" && (
                        <>
                          <p className="text-sm text-[var(--color-text-muted)]">{c.activateHint}</p>
                          {select(
                            "accountId",
                            c.cardTarget,
                            activeAccounts
                              .filter((a) => !data.cards.some((card) => card.accountId === a.id))
                              .map((a) => ({ id: a.id, name: `${a.name} (${a.currency})` })),
                          )}
                        </>
                      )}
                      {input("closingDay", c.closingDay, "number", true)}
                      {input("dueDay", c.dueDay, "number", true)}
                    </>
                  )}

                  {(form.action === "pay_loan" || form.action === "pay_card") && (
                    <>
                      {input("fee", c.fee, "number")}
                      {Number(form.values.fee) > 0 &&
                        select(
                          "feeCategoryId",
                          c.feeCategory,
                          categories.filter(
                            (cat) => cat.type === (targetLoan?.direction === "lend" ? "income" : "expense"),
                          ),
                        )}
                    </>
                  )}
                  {form.action === "convert" && (
                    <>
                      <p className="text-sm text-[var(--color-text-muted)]">{c.noExpense}</p>
                      <Field label={c.search}>
                        <input
                          className={inputClass}
                          value={search}
                          onChange={(e) => setSearch(e.target.value)}
                        />
                      </Field>
                      {searching && (
                        <p role="status" className="text-sm">
                          {c.loading}
                        </p>
                      )}
                      {select(
                        "transactionId",
                        c.transaction,
                        transactions.map((t) => ({
                          id: t.transactionId,
                          name: `${t.txnDate} · ${money(t.amount, t.currency)} · ${t.note || t.counterpartyName || name(t.accountId)}`,
                        })),
                      )}
                      {select("kind", c.conversion, [
                        { id: "card_payment", name: c.cardPayment },
                        { id: "loan_draw", name: c.loanDraw },
                        { id: "loan_repay", name: c.loanRepay },
                        { id: "transfer", name: c.internalTransfer },
                        { id: "adjustment", name: c.adjustment },
                      ])}
                      {form.values.kind === "card_payment" &&
                        select(
                          "targetId",
                          c.cardTarget,
                          data.cards.map((card) => ({ id: card.accountId, name: card.name })),
                        )}
                      {form.values.kind?.startsWith("loan_") &&
                        select(
                          "targetId",
                          c.loanTarget,
                          data.loans
                            .filter((l) => !l.archived)
                            .map((l) => ({ id: l.id, name: `${l.counterparty} (${l.currency})` })),
                        )}
                      {form.values.kind === "transfer" && select("toAccountId", c.destination, moneyAccounts)}
                    </>
                  )}
                  {input(
                    "note",
                    c.note,
                    "text",
                    form.action === "reconcile" || form.values.kind === "adjustment",
                  )}
                </fieldset>
                {preview && (
                  <section
                    className="grid gap-3 rounded-xl border bg-[var(--color-surface-muted)] p-4 text-sm"
                    aria-label={c.review}
                  >
                    <h3 className="font-semibold">{c.review}</h3>
                    <p>{c.reviewHint}</p>
                    {form.action === "reconcile" && (
                      <dl className="grid grid-cols-2 gap-2">
                        {[
                          [c.posted, preview.value.expectedBalance],
                          [c.pending, preview.value.pendingBalance],
                          [c.future, preview.value.futureBalance],
                          [c.actual, preview.value.actualBalance],
                          [c.delta, preview.value.delta],
                        ].map(([label, value]) => (
                          <div key={String(label)}>
                            <dt>{label}</dt>
                            <dd className="font-semibold tabular-nums">{money(Number(value), currency)}</dd>
                          </div>
                        ))}
                      </dl>
                    )}
                    {form.action === "reconcile" && preview.value.delta === 0 && <p>{c.zero}</p>}
                    {preview.value.effects?.map((effect) => (
                      <p key={effect.name}>
                        {effect.kind === "principal"
                          ? c.outstanding
                          : effect.kind === "statement"
                            ? c.remaining
                            : effect.kind === "credit"
                              ? c.credit
                              : c.book}{" "}
                        · {effect.name}: {money(effect.beforeBalance, effect.currency)} →{" "}
                        <strong>{money(effect.afterBalance, effect.currency)}</strong>
                      </p>
                    ))}
                  </section>
                )}
                {error && (
                  <p role="alert" className="rounded-lg border border-red-300 p-3 text-sm">
                    {error}
                  </p>
                )}
                {busy && (
                  <p role="status" className="text-sm">
                    {c.loading}
                  </p>
                )}
                <div className="flex justify-end gap-2 border-t pt-4">
                  <Button type="button" variant="secondary" disabled={busy} onClick={close}>
                    {c.cancel}
                  </Button>
                  {preview ? (
                    <Button type="button" disabled={busy} onClick={commit}>
                      {c.confirm}
                    </Button>
                  ) : (
                    <Button type="submit" disabled={busy}>
                      {c.preview}
                    </Button>
                  )}
                </div>
              </form>
            )}
          </DialogPanel>
        </div>
      </Dialog>
    </div>
  );
}
