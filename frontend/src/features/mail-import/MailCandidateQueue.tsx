"use client";

import Link from "next/link";
import { useCallback, useEffect, useMemo, useState } from "react";
import { Button } from "../../components/button";
import { useI18n } from "../../components/i18n-provider";
import { useNotification } from "../../components/notification-provider";
import { EmptyState, ErrorState, LoadingState } from "../../components/ui/empty-state";
import { Surface } from "../../components/ui/surface";
import { bulkAction, listCandidates, mailImportErrorMessage } from "./api";
import { MailCandidateDiscardDialog } from "./MailCandidateDiscardDialog";
import type {
  BulkCandidateOutcome,
  CandidateStatus,
  MailCandidate,
  MailCandidatePage,
} from "./mail-import-types";

const tabs: Array<{ status: CandidateStatus; key: string }> = [
  { status: "PENDING_REVIEW", key: "pending" },
  { status: "DEFERRED", key: "deferred" },
  { status: "CONFIRMED", key: "confirmed" },
  { status: "DISCARDED", key: "discarded" },
];

export function MailCandidateQueue() {
  const { t } = useI18n();
  const notification = useNotification();
  const [status, setStatus] = useState<CandidateStatus>("PENDING_REVIEW");
  const [sort, setSort] = useState<"transactionDate,desc" | "transactionDate,asc">("transactionDate,desc");
  const [page, setPage] = useState<MailCandidatePage | null>(null);
  const [cursor, setCursor] = useState<string | undefined>();
  const [back, setBack] = useState<string[]>([]);
  const [selected, setSelected] = useState<Set<string>>(new Set());
  const [outcomes, setOutcomes] = useState<BulkCandidateOutcome[]>([]);
  const [loading, setLoading] = useState(true);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [discardPending, setDiscardPending] = useState(false);
  const load = useCallback(
    async (nextStatus = status, nextCursor?: string, nextSort = sort) => {
      setLoading(true);
      setError("");
      try {
        const next = await listCandidates({
          status: nextStatus,
          sort: nextSort,
          cursor: nextCursor,
          limit: 50,
        });
        setPage(next);
        setCursor(nextCursor);
        setSelected(new Set());
      } catch (reason) {
        setError(mailImportErrorMessage(reason, t, "mailImport.errors.candidates"));
      } finally {
        setLoading(false);
      }
    },
    [sort, status, t],
  );
  useEffect(() => {
    void load();
  }, [load]);
  const current = page?.items || [];
  const selectedCandidates = useMemo(
    () => current.filter((item) => selected.has(item.id)),
    [current, selected],
  );
  const changeTab = (next: CandidateStatus) => {
    setStatus(next);
    setBack([]);
    setOutcomes([]);
    void load(next);
  };
  const toggleAll = () =>
    setSelected(selected.size === current.length ? new Set() : new Set(current.map((item) => item.id)));
  const runBulk = async (action: "confirm" | "defer" | "discard") => {
    if (!selectedCandidates.length || selectedCandidates.length > 50) return;
    const labels = new Map(selectedCandidates.map((item) => [item.id, item.merchant]));
    setBusy(true);
    setError("");
    try {
      const result = await bulkAction(
        action,
        selectedCandidates.map((item) => ({ candidateId: item.id, expectedVersion: item.version })),
      );
      notification.success(t("mailImport.queue.bulkComplete"));
      setBack([]);
      await load(status, undefined);
      setOutcomes(
        result.outcomes.map(
          (outcome) =>
            ({
              ...outcome,
              label: labels.get(outcome.candidateId) || t("mailImport.queue.unknownCandidate"),
            }) as BulkCandidateOutcome & { label: string },
        ),
      );
    } catch (reason) {
      setError(mailImportErrorMessage(reason, t, "mailImport.errors.candidates"));
    } finally {
      setBusy(false);
    }
  };
  if (loading && !page) return <LoadingState label={t("mailImport.queue.loading")} />;
  return (
    <>
      <section className="space-y-4">
        <div role="tablist" aria-label={t("mailImport.queue.tabs")} className="flex flex-wrap gap-2">
          {tabs.map((tab) => (
            <button
              key={tab.status}
              role="tab"
              aria-selected={status === tab.status}
              onClick={() => changeTab(tab.status)}
              className={`label-md rounded-[12px] px-3 py-2 ${status === tab.status ? "bg-[var(--color-primary-700)] text-white" : "border border-[var(--color-border-default)] text-[var(--color-text-muted)]"}`}
            >
              {t(`mailImport.queue.${tab.key}`)}
            </button>
          ))}
        </div>
        <label className="body-sm block text-[var(--color-text-muted)]">
          {t("mailImport.queue.sort")}
          <select
            aria-label={t("mailImport.queue.sort")}
            value={sort}
            onChange={(event) => {
              const next = event.target.value as typeof sort;
              setSort(next);
              setBack([]);
              void load(status, undefined, next);
            }}
            className="ml-2 rounded border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-2 py-1 text-[var(--color-text-strong)]"
          >
            <option value="transactionDate,desc">{t("mailImport.queue.sortNewest")}</option>
            <option value="transactionDate,asc">{t("mailImport.queue.sortOldest")}</option>
          </select>
        </label>
        {error ? (
          <ErrorState
            variant="compact"
            title={error}
            action={
              <Button variant="secondary" onClick={() => void load(status, cursor)}>
                {t("common.refresh")}
              </Button>
            }
          />
        ) : null}
        {page && current.length > 0 ? (
          <Surface padding="md">
            <div className="flex flex-wrap items-center justify-between gap-3">
              <label className="body-sm flex items-center gap-2 text-[var(--color-text-base)]">
                <input
                  type="checkbox"
                  checked={selected.size === current.length && current.length > 0}
                  onChange={toggleAll}
                  aria-label={t("mailImport.queue.selectPage", { count: current.length })}
                />
                {t("mailImport.queue.selectPage", { count: current.length })}
              </label>
              <div className="flex flex-wrap gap-2">
                <Button
                  loading={busy}
                  disabled={!selectedCandidates.length}
                  onClick={() => void runBulk("confirm")}
                >
                  {t("mailImport.queue.confirm", { count: selectedCandidates.length })}
                </Button>
                <Button
                  variant="secondary"
                  loading={busy}
                  disabled={!selectedCandidates.length}
                  onClick={() => void runBulk("defer")}
                >
                  {t("mailImport.queue.defer", { count: selectedCandidates.length })}
                </Button>
                <Button
                  variant="secondary"
                  loading={busy}
                  disabled={!selectedCandidates.length}
                  onClick={() => setDiscardPending(true)}
                >
                  {t("mailImport.queue.discard", { count: selectedCandidates.length })}
                </Button>
              </div>
            </div>
            <div className="mt-4 hidden overflow-x-auto md:block">
              <table className="w-full text-left">
                <thead className="body-sm border-b border-[var(--color-border-default)] text-[var(--color-text-muted)]">
                  <tr>
                    <th className="py-2">{t("mailImport.queue.select")}</th>
                    <th>{t("mailImport.detail.date")}</th>
                    <th>{t("mailImport.detail.merchant")}</th>
                    <th className="text-right">{t("mailImport.detail.amount")}</th>
                    <th>{t("mailImport.queue.status")}</th>
                  </tr>
                </thead>
                <tbody>
                  {current.map((item) => (
                    <CandidateRow
                      key={item.id}
                      item={item}
                      selected={selected.has(item.id)}
                      onToggle={() =>
                        setSelected((old) => {
                          const next = new Set(old);
                          next.has(item.id) ? next.delete(item.id) : next.add(item.id);
                          return next;
                        })
                      }
                      t={t}
                    />
                  ))}
                </tbody>
              </table>
            </div>
            <div className="mt-4 grid gap-3 md:hidden">
              {current.map((item) => (
                <Surface key={item.id} padding="md">
                  <label className="flex gap-3">
                    <input
                      aria-label={t("mailImport.queue.selectItem", { count: 1 })}
                      type="checkbox"
                      checked={selected.has(item.id)}
                      onChange={() =>
                        setSelected((old) => {
                          const next = new Set(old);
                          next.has(item.id) ? next.delete(item.id) : next.add(item.id);
                          return next;
                        })
                      }
                    />
                    <span className="min-w-0">
                      <Link
                        className="title-sm text-[var(--color-text-strong)]"
                        href={`/tools/mail-import/candidates/${item.id}`}
                      >
                        {item.merchant}
                      </Link>
                      <span className="body-sm mt-1 block text-[var(--color-text-muted)]">
                        {item.transactionDate} · {item.amount.toLocaleString()}
                      </span>
                    </span>
                  </label>
                </Surface>
              ))}
            </div>
            <div className="body-sm mt-4 flex items-center justify-between text-[var(--color-text-muted)]">
              <span>{t("mailImport.queue.total", { count: page.total })}</span>
              <div className="flex gap-2">
                <Button
                  variant="secondary"
                  disabled={back.length === 0 || busy}
                  onClick={() => {
                    const prior = back.at(-1);
                    setBack((items) => items.slice(0, -1));
                    void load(status, prior);
                  }}
                >
                  {t("mailImport.queue.previous")}
                </Button>
                <Button
                  variant="secondary"
                  disabled={!page.nextCursor || busy}
                  onClick={() => {
                    if (!page.nextCursor) return;
                    setBack((items) => [...items, cursor || ""]);
                    void load(status, page.nextCursor || undefined);
                  }}
                >
                  {t("mailImport.queue.next")}
                </Button>
              </div>
            </div>
          </Surface>
        ) : !loading ? (
          <EmptyState
            title={t("mailImport.queue.empty")}
            description={t("mailImport.queue.emptyDescription")}
          />
        ) : null}
        {outcomes.length > 0 ? (
          <Surface padding="md">
            <p className="title-sm text-[var(--color-text-strong)]">{t("mailImport.queue.bulkPartial")}</p>
            <ol className="body-sm mt-2 space-y-1 text-[var(--color-text-muted)]">
              {outcomes.map((outcome) => (
                <li key={outcome.candidateId}>
                  {(outcome as BulkCandidateOutcome & { label: string }).label}:{" "}
                  {t(`mailImport.queue.outcome.${outcome.status}`)}
                </li>
              ))}
            </ol>
          </Surface>
        ) : null}
      </section>
      {discardPending ? (
        <MailCandidateDiscardDialog
          title={t("mailImportDiscard.queueTitle")}
          description={t("mailImportDiscard.queueDescription", { count: selectedCandidates.length })}
          cancelLabel={t("common.cancel")}
          confirmLabel={t("mailImportDiscard.confirm")}
          busy={busy}
          onCancel={() => setDiscardPending(false)}
          onConfirm={() => {
            setDiscardPending(false);
            void runBulk("discard");
          }}
        />
      ) : null}
    </>
  );
}

function CandidateRow({
  item,
  selected,
  onToggle,
  t,
}: {
  item: MailCandidate;
  selected: boolean;
  onToggle: () => void;
  t: (key: string, params?: Record<string, string | number>) => string;
}) {
  return (
    <tr className="body-sm border-b border-[var(--color-border-subtle)] text-[var(--color-text-base)]">
      <td className="py-3">
        <input
          type="checkbox"
          checked={selected}
          onChange={onToggle}
          aria-label={t("mailImport.queue.selectItem", { count: 1 })}
        />
      </td>
      <td>{item.transactionDate}</td>
      <td>
        <Link className="text-[var(--color-primary-800)]" href={`/tools/mail-import/candidates/${item.id}`}>
          {item.merchant}
        </Link>
      </td>
      <td className="text-right tabular-nums">{item.amount.toLocaleString()}</td>
      <td>{t(`mailImport.queue.statuses.${item.status}`)}</td>
    </tr>
  );
}
