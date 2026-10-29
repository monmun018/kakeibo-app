"use client";

import { useQuery } from "@tanstack/react-query";
import { useCallback, useMemo, useRef, useState } from "react";
import { Button } from "../../components/button";
import { useI18n } from "../../components/i18n-provider";
import { useNotification } from "../../components/notification-provider";
import { Badge } from "../../components/ui/badge";
import { EmptyState, ErrorState, LoadingState } from "../../components/ui/empty-state";
import { Surface } from "../../components/ui/surface";
import { useSafeQueryClient } from "../../lib/query-client";
import {
  bulkAction,
  candidateAction,
  getConnection,
  listAccounts,
  listCandidates,
  listExpenseCategories,
  mailImportErrorMessage,
} from "./api";
import { MailCandidateConfirmDialog } from "./MailCandidateConfirmDialog";
import { MailCandidateDiscardDialog } from "./MailCandidateDiscardDialog";
import { MailCandidateReviewDialog } from "./MailCandidateReviewDialog";
import type {
  BulkCandidateOutcome,
  BulkConfirmOptions,
  CandidateStatus,
  MailCandidate,
  MailCandidatePage,
  MailImportAccount,
  MailImportCategory,
} from "./mail-import-types";

const tabs: Array<{ status: CandidateStatus; key: string }> = [
  { status: "PENDING_REVIEW", key: "pending" },
  { status: "DEFERRED", key: "deferred" },
  { status: "CONFIRMED", key: "confirmed" },
  { status: "DISCARDED", key: "discarded" },
];

interface CandidateDraft {
  baseVersion: number;
  hasAccountEdit: boolean;
  accountId: string | null;
  hasCategoryEdit: boolean;
  categoryId: string | null;
}

export function MailCandidateQueue({ queueReloadVersion }: { queueReloadVersion?: number | string } = {}) {
  const { t } = useI18n();
  const notification = useNotification();
  const queryClient = useSafeQueryClient();
  const [status, setStatus] = useState<CandidateStatus>("PENDING_REVIEW");
  const [sort, setSort] = useState<"transactionDate,desc" | "transactionDate,asc">("transactionDate,desc");
  const [page, setPage] = useState<MailCandidatePage | null>(null);
  const [drafts, setDrafts] = useState<Record<string, CandidateDraft>>({});
  const [cursor, setCursor] = useState<string | undefined>();
  const [back, setBack] = useState<string[]>([]);
  const [selected, setSelected] = useState<Set<string>>(new Set());
  const [outcomes, setOutcomes] = useState<BulkCandidateOutcome[]>([]);
  const [loading, setLoading] = useState(true);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [discardPending, setDiscardPending] = useState(false);
  const [confirmPending, setConfirmPending] = useState(false);
  const [singleDiscardCandidate, setSingleDiscardCandidate] = useState<MailCandidate | null>(null);
  const [reviewCandidate, setReviewCandidate] = useState<MailCandidate | null>(null);
  const [accounts, setAccounts] = useState<MailImportAccount[]>([]);
  const [categories, setCategories] = useState<MailImportCategory[]>([]);
  const [defaultAccountId, setDefaultAccountId] = useState<string | null | undefined>(undefined);

  const accountsRef = useRef<MailImportAccount[]>([]);
  const categoriesRef = useRef<MailImportCategory[]>([]);
  const defaultAccountIdRef = useRef<string | null | undefined>(undefined);
  const statusRef = useRef(status);
  statusRef.current = status;
  const sortRef = useRef(sort);
  sortRef.current = sort;
  const cursorRef = useRef(cursor);
  cursorRef.current = cursor;
  const reviewCandidateRef = useRef(reviewCandidate);
  reviewCandidateRef.current = reviewCandidate;
  const loadRequestIdRef = useRef(0);
  const viewVersionRef = useRef(0);
  const activeRequestsRef = useRef(0);
  const savedSnapshotsRef = useRef<Record<string, MailCandidate>>({});

  const jpyAccounts = useMemo(() => accounts.filter((account) => account.currency === "JPY"), [accounts]);

  const clearCandidatesDraftAndSelection = useCallback((candidateIds: string[]) => {
    if (!candidateIds.length) return;
    const idSet = new Set(candidateIds);
    for (const id of idSet) {
      delete savedSnapshotsRef.current[id];
    }
    setDrafts((prev) => {
      let changed = false;
      const next = { ...prev };
      for (const id of idSet) {
        if (id in next) {
          delete next[id];
          changed = true;
        }
      }
      return changed ? next : prev;
    });
    setSelected((prev) => {
      let changed = false;
      const next = new Set(prev);
      for (const id of idSet) {
        if (next.delete(id)) {
          changed = true;
        }
      }
      return changed ? next : prev;
    });
  }, []);

  const load = useCallback(
    async (
      nextStatus?: CandidateStatus,
      nextCursor?: string,
      nextSort?: "transactionDate,desc" | "transactionDate,asc",
      options?: { resetState?: boolean },
    ) => {
      const targetStatus = nextStatus ?? statusRef.current;
      const targetSort = nextSort ?? sortRef.current;
      const shouldReset = Boolean(options?.resetState);
      if (shouldReset) {
        viewVersionRef.current += 1;
        savedSnapshotsRef.current = {};
        cursorRef.current = nextCursor;
        setPage(null);
        setDrafts({});
        setSelected(new Set());
        setOutcomes([]);
        if (activeRequestsRef.current > 0) {
          setBusy(false);
        }
      }
      const targetViewVersion = viewVersionRef.current;
      const requestId = ++loadRequestIdRef.current;

      setLoading(true);
      setError("");
      try {
        const fetchAccounts =
          !accountsRef.current.length && typeof listAccounts === "function"
            ? listAccounts().catch(() => [])
            : Promise.resolve(accountsRef.current);
        const fetchCategories =
          !categoriesRef.current.length && typeof listExpenseCategories === "function"
            ? listExpenseCategories().catch(() => [])
            : Promise.resolve(categoriesRef.current);
        const fetchConnection =
          defaultAccountIdRef.current === undefined && typeof getConnection === "function"
            ? getConnection().catch(() => null)
            : Promise.resolve(null);

        const [next, accs, cats, conn] = await Promise.all([
          listCandidates({
            status: targetStatus,
            sort: targetSort,
            cursor: nextCursor,
            limit: 50,
          }),
          fetchAccounts,
          fetchCategories,
          fetchConnection,
        ]);

        if (
          requestId !== loadRequestIdRef.current ||
          targetViewVersion !== viewVersionRef.current ||
          targetStatus !== statusRef.current ||
          targetSort !== sortRef.current
        ) {
          return;
        }

        const resolvedAccounts = accountsRef.current.length ? accountsRef.current : accs;
        const resolvedCategories = categoriesRef.current.length ? categoriesRef.current : cats;
        const resolvedDefaultAccountId =
          defaultAccountIdRef.current !== undefined ? defaultAccountIdRef.current : (conn?.defaultAccountId ?? null);

        if (!accountsRef.current.length) {
          accountsRef.current = resolvedAccounts;
          setAccounts(resolvedAccounts);
        }
        if (!categoriesRef.current.length) {
          categoriesRef.current = resolvedCategories;
          setCategories(resolvedCategories);
        }
        if (defaultAccountIdRef.current === undefined) {
          defaultAccountIdRef.current = resolvedDefaultAccountId;
          setDefaultAccountId(resolvedDefaultAccountId);
        }

        const resolvedJpyAccounts = resolvedAccounts.filter((account) => account.currency === "JPY");

        const mappedItems = next.items.map((item) => {
          const savedSnapshot = savedSnapshotsRef.current[item.id];
          const reconciledItem =
            savedSnapshot && savedSnapshot.version >= item.version ? savedSnapshot : item;
          if (savedSnapshot && item.version >= savedSnapshot.version) {
            delete savedSnapshotsRef.current[item.id];
          }
          const hasValidJpyAccount = resolvedJpyAccounts.some(
            (account) => account.id === reconciledItem.accountId,
          );
          if (
            !hasValidJpyAccount &&
            resolvedDefaultAccountId &&
            resolvedJpyAccounts.some((account) => account.id === resolvedDefaultAccountId)
          ) {
            return { ...reconciledItem, accountId: resolvedDefaultAccountId };
          }
          return reconciledItem;
        });

        const actionableVisibleIds = new Set(
          mappedItems
            .filter((item) => item.status === "PENDING_REVIEW" || item.status === "DEFERRED")
            .map((item) => item.id),
        );

        setPage({ ...next, items: mappedItems });
        setCursor(nextCursor);
        cursorRef.current = nextCursor;
        if (!shouldReset) {
          setSelected((prev) => {
            if (!prev.size) return prev;
            const filtered = new Set<string>();
            for (const id of prev) {
              if (actionableVisibleIds.has(id)) {
                filtered.add(id);
              }
            }
            return filtered.size === prev.size ? prev : filtered;
          });
        }
      } catch (reason) {
        if (requestId === loadRequestIdRef.current && targetViewVersion === viewVersionRef.current) {
          setError(mailImportErrorMessage(reason, t, "mailImport.errors.candidates"));
        }
      } finally {
        if (requestId === loadRequestIdRef.current && targetViewVersion === viewVersionRef.current) {
          setLoading(false);
        }
      }
    },
    [t],
  );

  useQuery(
    {
      queryKey: ["mail-import", "candidates-init", queueReloadVersion],
      queryFn: async () => {
        await load();
        return null;
      },
      staleTime: 0,
    },
    queryClient,
  );

  const current = useMemo(() => {
    const rawItems = page?.items || [];
    return rawItems.map((item) => {
      const draft = drafts[item.id];
      if (!draft || (!draft.hasAccountEdit && !draft.hasCategoryEdit)) {
        return item;
      }
      return {
        ...item,
        version: draft.baseVersion,
        accountId: draft.hasAccountEdit ? draft.accountId : item.accountId,
        categoryId: draft.hasCategoryEdit ? draft.categoryId : item.categoryId,
      };
    });
  }, [page, drafts]);

  const selectedCandidates = useMemo(
    () => current.filter((item) => selected.has(item.id)),
    [current, selected],
  );

  const hasMissingAccount = useMemo(
    () => selectedCandidates.some((item) => !item.accountId),
    [selectedCandidates],
  );

  const totalSelectedAmount = useMemo(
    () => selectedCandidates.reduce((sum, item) => sum + (Number.isFinite(item.amount) ? item.amount : 0), 0),
    [selectedCandidates],
  );

  const changeTab = (next: CandidateStatus) => {
    setStatus(next);
    statusRef.current = next;
    setBack([]);
    setOutcomes([]);
    void load(next, undefined, sortRef.current, { resetState: true });
  };

  const toggleAll = () =>
    setSelected(selected.size === current.length ? new Set() : new Set(current.map((item) => item.id)));

  const handleAccountChange = (id: string, accountId: string) => {
    const baseItem = page?.items.find((item) => item.id === id);
    if (!baseItem) return;
    setDrafts((prev) => {
      const existing = prev[id];
      return {
        ...prev,
        [id]: {
          baseVersion: existing ? existing.baseVersion : baseItem.version,
          hasAccountEdit: true,
          accountId,
          hasCategoryEdit: existing ? existing.hasCategoryEdit : false,
          categoryId: existing ? existing.categoryId : baseItem.categoryId,
        },
      };
    });
  };

  const handleCategoryChange = (id: string, categoryId: string | null) => {
    const baseItem = page?.items.find((item) => item.id === id);
    if (!baseItem) return;
    setDrafts((prev) => {
      const existing = prev[id];
      return {
        ...prev,
        [id]: {
          baseVersion: existing ? existing.baseVersion : baseItem.version,
          hasAccountEdit: existing ? existing.hasAccountEdit : false,
          accountId: existing ? existing.accountId : baseItem.accountId,
          hasCategoryEdit: true,
          categoryId,
        },
      };
    });
  };

  const consumeCandidatesLocally = useCallback(
    (candidateIds: string[]) => {
      if (!candidateIds.length) return;
      const idSet = new Set(candidateIds);
      clearCandidatesDraftAndSelection(candidateIds);
      setPage((prev) => {
        if (!prev) return prev;
        const remainingItems = prev.items.filter((item) => !idSet.has(item.id));
        const removedCount = prev.items.length - remainingItems.length;
        return {
          ...prev,
          items: remainingItems,
          total: Math.max(0, prev.total - removedCount),
        };
      });
    },
    [clearCandidatesDraftAndSelection],
  );

  const runSingleAction = async (
    candidate: MailCandidate,
    action: "confirm" | "defer" | "discard" | "reopen",
  ) => {
    if (action === "confirm") {
      if (!Number.isFinite(candidate.amount) || candidate.amount <= 0) {
        setError(t("mailImport.errors.amountInvalid"));
        return;
      }
      const account = jpyAccounts.find((item) => item.id === candidate.accountId);
      if (!account || account.currency !== "JPY") {
        setError(t("mailImport.errors.accountJpyRequired"));
        return;
      }
      if (candidate.categoryId && !categories.some((item) => item.id === candidate.categoryId)) {
        setError(t("mailImport.errors.expenseCategoryRequired"));
        return;
      }
    }

    const originViewVersion = viewVersionRef.current;
    activeRequestsRef.current += 1;
    setBusy(true);
    setError("");
    try {
      if (action === "confirm") {
        await candidateAction(candidate.id, "confirm", {
          expectedVersion: candidate.version,
          amount: candidate.amount,
          transactionDate: candidate.transactionDate,
          merchant: candidate.merchant,
          accountId: candidate.accountId!,
          categoryId: candidate.categoryId,
          note: candidate.note,
        });
      } else {
        await candidateAction(candidate.id, action, candidate.version);
      }
      notification.success(t("mailImport.detail.actionSaved"));
      if (originViewVersion === viewVersionRef.current) {
        consumeCandidatesLocally([candidate.id]);
        await load(statusRef.current, cursorRef.current, sortRef.current);
      }
    } catch (reason) {
      if (originViewVersion === viewVersionRef.current) {
        setError(mailImportErrorMessage(reason, t, "mailImport.errors.candidate"));
      }
    } finally {
      activeRequestsRef.current = Math.max(0, activeRequestsRef.current - 1);
      if (originViewVersion === viewVersionRef.current) {
        setBusy(false);
      }
    }
  };

  const runBulk = async (
    action: "confirm" | "defer" | "discard",
    options?: BulkConfirmOptions,
  ) => {
    if (!selectedCandidates.length || selectedCandidates.length > 50) return;
    const labels = new Map(selectedCandidates.map((item) => [item.id, item.merchant]));
    const originViewVersion = viewVersionRef.current;
    activeRequestsRef.current += 1;
    setBusy(true);
    setError("");
    try {
      const result = await bulkAction(
        action,
        selectedCandidates.map((item) => ({
          candidateId: item.id,
          expectedVersion: item.version,
          accountId: item.accountId || undefined,
          categoryId: item.categoryId || undefined,
        })),
        options,
      );
      const succeededIds = result.outcomes
        .filter((item) => item.status === "SUCCEEDED")
        .map((item) => item.candidateId);
      const succeededCount = succeededIds.length;
      const failedCount = result.outcomes.filter(
        (item) => item.status === "FAILED" || item.status === "VERSION_CONFLICT",
      ).length;

      if (succeededCount === result.outcomes.length) {
        notification.success(t("mailImport.queue.bulkSuccess", { count: succeededCount }));
      } else if (succeededCount > 0) {
        notification.warning(
          t("mailImport.queue.bulkPartialSuccess", {
            succeeded: succeededCount,
            failed: failedCount,
          }),
        );
      } else {
        notification.error(t("mailImport.queue.bulkFailed", { count: failedCount }));
      }

      if (originViewVersion === viewVersionRef.current) {
        const succeededIdSet = new Set(succeededIds);
        const remainingActionableOnPage = (page?.items || []).some(
          (item) =>
            (item.status === "PENDING_REVIEW" || item.status === "DEFERRED") &&
            !succeededIdSet.has(item.id),
        );
        const shouldResetToFirstPage =
          succeededCount === result.outcomes.length &&
          failedCount === 0 &&
          !remainingActionableOnPage;
        consumeCandidatesLocally(succeededIds);
        const targetCursor = shouldResetToFirstPage ? undefined : cursorRef.current;
        if (shouldResetToFirstPage) {
          setBack([]);
        }
        await load(statusRef.current, targetCursor, sortRef.current);
        if (originViewVersion === viewVersionRef.current) {
          setOutcomes(
            result.outcomes.map(
              (outcome) =>
                ({
                  ...outcome,
                  label: labels.get(outcome.candidateId) || t("mailImport.queue.unknownCandidate"),
                }) as BulkCandidateOutcome & { label: string },
            ),
          );
        }
      }
    } catch (reason) {
      if (originViewVersion === viewVersionRef.current) {
        setError(mailImportErrorMessage(reason, t, "mailImport.errors.candidates"));
      }
    } finally {
      activeRequestsRef.current = Math.max(0, activeRequestsRef.current - 1);
      if (originViewVersion === viewVersionRef.current) {
        setBusy(false);
      }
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
              className={`label-md rounded-[12px] px-3 py-2 ${
                status === tab.status
                  ? "bg-[var(--color-primary-700)] text-white"
                  : "border border-[var(--color-border-default)] text-[var(--color-text-muted)]"
              }`}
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
              sortRef.current = next;
              setBack([]);
              void load(status, undefined, next, { resetState: true });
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
            <div className="flex flex-wrap items-center justify-end gap-3">
              <div className="flex flex-wrap gap-2">
                <Button
                  loading={busy}
                  disabled={!selectedCandidates.length}
                  onClick={() => setConfirmPending(true)}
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

            {/* Desktop Table */}
            <div className="mt-4 hidden overflow-x-auto md:block">
              <table className="w-full text-left">
                <thead className="body-sm border-b border-[var(--color-border-default)] text-[var(--color-text-muted)]">
                  <tr>
                    <th className="py-2.5 w-16">
                      <label className="inline-flex items-center gap-1.5">
                        <input
                          type="checkbox"
                          checked={selected.size === current.length && current.length > 0}
                          onChange={toggleAll}
                          aria-label={t("mailImport.queue.select")}
                        />
                        <span>{t("mailImport.queue.select")}</span>
                      </label>
                    </th>
                    <th className="py-2.5 w-28">{t("mailImport.detail.date")}</th>
                    <th className="py-2.5 min-w-[140px]">{t("mailImport.detail.merchant")}</th>
                    <th className="py-2.5 w-44">{t("mailImport.detail.account")}</th>
                    <th className="py-2.5 w-40">{t("mailImport.detail.category")}</th>
                    <th className="py-2.5 text-right w-28">{t("mailImport.detail.amount")}</th>
                    <th className="py-2.5 text-right min-w-[280px]">{t("mailImport.queue.actions")}</th>
                  </tr>
                </thead>
                <tbody>
                  {current.map((item) => (
                    <CandidateRow
                      key={item.id}
                      item={item}
                      selected={selected.has(item.id)}
                      busy={busy}
                      accounts={accounts}
                      categories={categories}
                      jpyAccounts={jpyAccounts}
                      onToggle={() =>
                        setSelected((old) => {
                          const next = new Set(old);
                          next.has(item.id) ? next.delete(item.id) : next.add(item.id);
                          return next;
                        })
                      }
                      onAccountChange={(accId) => handleAccountChange(item.id, accId)}
                      onCategoryChange={(catId) => handleCategoryChange(item.id, catId)}
                      onReview={() => setReviewCandidate(item)}
                      onAction={(action) => void runSingleAction(item, action)}
                      onDiscard={() => setSingleDiscardCandidate(item)}
                      t={t}
                    />
                  ))}
                </tbody>
              </table>
            </div>

            {/* Mobile Cards */}
            <div className="mt-4 grid gap-3 md:hidden">
              {current.map((item) => (
                <Surface
                  key={item.id}
                  padding="md"
                  className="border border-[var(--color-border-subtle)] space-y-3"
                >
                  <div className="flex items-start justify-between gap-3">
                    <label className="flex items-start gap-3 min-w-0">
                      <input
                        aria-label={t("mailImport.queue.selectCandidate", { merchant: item.merchant })}
                        type="checkbox"
                        checked={selected.has(item.id)}
                        onChange={() =>
                          setSelected((old) => {
                            const next = new Set(old);
                            next.has(item.id) ? next.delete(item.id) : next.add(item.id);
                            return next;
                          })
                        }
                        className="mt-1"
                      />
                      <div className="min-w-0">
                        <button
                          type="button"
                          onClick={() => setReviewCandidate(item)}
                          className="title-sm text-[var(--color-text-strong)] hover:underline truncate block text-left"
                        >
                          {item.merchant}
                        </button>
                        <span className="body-sm text-[var(--color-text-muted)] block mt-0.5">
                          {item.transactionDate}
                        </span>
                      </div>
                    </label>
                    <span className="font-mono font-semibold text-[15px] tabular-nums text-[var(--color-text-strong)] shrink-0">
                      ¥{item.amount.toLocaleString()}
                    </span>
                  </div>

                  {item.status === "PENDING_REVIEW" || item.status === "DEFERRED" ? (
                    <div className="grid grid-cols-1 sm:grid-cols-2 gap-2 pt-2 border-t border-[var(--color-border-subtle)]">
                      <div>
                        <label className="text-[11px] font-medium text-[var(--color-text-muted)] block mb-1">
                          {t("mailImport.detail.account")}
                        </label>
                        <select
                          aria-label={`${t("mailImport.detail.account")} (${item.merchant})`}
                          value={item.accountId || ""}
                          onChange={(e) => handleAccountChange(item.id, e.target.value)}
                          className="h-9 w-full rounded-[8px] border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-2 text-[13px] text-[var(--color-text-strong)]"
                        >
                          <option value="">{t("mailImport.detail.chooseAccount")}</option>
                          {jpyAccounts.map((account) => (
                            <option key={account.id} value={account.id}>
                              {account.name}
                            </option>
                          ))}
                        </select>
                      </div>
                      <div>
                        <label className="text-[11px] font-medium text-[var(--color-text-muted)] block mb-1">
                          {t("mailImport.detail.category")}
                        </label>
                        <select
                          aria-label={`${t("mailImport.detail.category")} (${item.merchant})`}
                          value={item.categoryId || ""}
                          onChange={(e) => handleCategoryChange(item.id, e.target.value || null)}
                          className="h-9 w-full rounded-[8px] border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-2 text-[13px] text-[var(--color-text-strong)]"
                        >
                          <option value="">{t("common.none")}</option>
                          {categories.map((category) => (
                            <option key={category.id} value={category.id}>
                              {category.name}
                            </option>
                          ))}
                        </select>
                      </div>
                    </div>
                  ) : null}

                  <div className="flex flex-wrap items-center gap-2 pt-2 border-t border-[var(--color-border-subtle)]">
                    {item.status === "PENDING_REVIEW" ? (
                      <>
                        <Button
                          size="sm"
                          loading={busy}
                          onClick={() => void runSingleAction(item, "confirm")}
                          className="h-8 px-3 text-[13px]"
                        >
                          {t("mailImport.detail.confirm")}
                        </Button>
                        <Button
                          size="sm"
                          variant="secondary"
                          loading={busy}
                          onClick={() => void runSingleAction(item, "defer")}
                          className="h-8 px-3 text-[13px]"
                        >
                          {t("mailImport.detail.defer")}
                        </Button>
                        <Button
                          size="sm"
                          variant="secondary"
                          loading={busy}
                          onClick={() => setSingleDiscardCandidate(item)}
                          className="h-8 px-3 text-[13px]"
                        >
                          {t("mailImport.detail.discard")}
                        </Button>
                        <Button
                          size="sm"
                          variant="secondary"
                          loading={busy}
                          onClick={() => setReviewCandidate(item)}
                          className="h-8 px-3 text-[13px]"
                          aria-label={`${t("common.edit")} ${item.merchant}`}
                        >
                          {t("common.edit")}
                        </Button>
                      </>
                    ) : item.status === "DEFERRED" ? (
                      <>
                        <Button
                          size="sm"
                          loading={busy}
                          onClick={() => void runSingleAction(item, "confirm")}
                          className="h-8 px-3 text-[13px]"
                        >
                          {t("mailImport.detail.confirm")}
                        </Button>
                        <Button
                          size="sm"
                          variant="secondary"
                          loading={busy}
                          onClick={() => setSingleDiscardCandidate(item)}
                          className="h-8 px-3 text-[13px]"
                        >
                          {t("mailImport.detail.discard")}
                        </Button>
                        <Button
                          size="sm"
                          variant="secondary"
                          loading={busy}
                          onClick={() => setReviewCandidate(item)}
                          className="h-8 px-3 text-[13px]"
                          aria-label={`${t("common.edit")} ${item.merchant}`}
                        >
                          {t("common.edit")}
                        </Button>
                      </>
                    ) : item.status === "DISCARDED" ? (
                      <>
                        <Button
                          size="sm"
                          variant="secondary"
                          loading={busy}
                          onClick={() => void runSingleAction(item, "reopen")}
                          className="h-8 px-3 text-[13px]"
                        >
                          {t("mailImport.detail.reopen")}
                        </Button>
                        <Button
                          size="sm"
                          variant="secondary"
                          loading={busy}
                          onClick={() => setReviewCandidate(item)}
                          className="h-8 px-3 text-[13px]"
                          aria-label={`${t("common.edit")} ${item.merchant}`}
                        >
                          {t("common.edit")}
                        </Button>
                      </>
                    ) : (
                      <>
                        <Badge tone="success">{t(`mailImport.queue.statuses.${item.status}`)}</Badge>
                        <Button
                          size="sm"
                          variant="secondary"
                          loading={busy}
                          onClick={() => setReviewCandidate(item)}
                          className="h-8 px-3 text-[13px]"
                          aria-label={`${t("common.edit")} ${item.merchant}`}
                        >
                          {t("common.edit")}
                        </Button>
                      </>
                    )}
                  </div>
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
                    void load(status, prior, sortRef.current, { resetState: true });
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
                    void load(status, page.nextCursor || undefined, sortRef.current, { resetState: true });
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

      {/* Candidate Review Dialog */}
      {reviewCandidate
        ? (() => {
            const modalViewVersion = viewVersionRef.current;
            const modalCandidateId = reviewCandidate.id;
            return (
              <MailCandidateReviewDialog
                open={Boolean(reviewCandidate)}
                onClose={() => {
                  reviewCandidateRef.current = null;
                  setReviewCandidate(null);
                }}
                candidate={reviewCandidate}
                accounts={accounts}
                categories={categories}
                onSaved={(saved) => {
                  if (modalViewVersion !== viewVersionRef.current) {
                    return;
                  }
                  savedSnapshotsRef.current[saved.id] = saved;
                  setDrafts((prev) => {
                    if (!(saved.id in prev)) return prev;
                    const next = { ...prev };
                    delete next[saved.id];
                    return next;
                  });
                  setPage((prev) => {
                    if (!prev) return prev;
                    return {
                      ...prev,
                      items: prev.items.map((item) => (item.id === saved.id ? saved : item)),
                    };
                  });
                  if (reviewCandidateRef.current?.id === saved.id) {
                    reviewCandidateRef.current = saved;
                    setReviewCandidate(saved);
                  }
                }}
                onActionSuccess={async (_action, result) => {
                  const targetId = result?.candidateId ?? modalCandidateId;
                  if (reviewCandidateRef.current?.id === targetId) {
                    reviewCandidateRef.current = null;
                    setReviewCandidate(null);
                  }
                  if (modalViewVersion !== viewVersionRef.current) {
                    return;
                  }
                  consumeCandidatesLocally([targetId]);
                  await load(statusRef.current, cursorRef.current, sortRef.current);
                }}
              />
            );
          })()
        : null}

      {/* Bulk Confirm Dialog */}
      {confirmPending ? (
        <MailCandidateConfirmDialog
          selectedCount={selectedCandidates.length}
          totalAmount={totalSelectedAmount}
          hasMissingAccount={hasMissingAccount}
          accounts={accounts}
          categories={categories}
          busy={busy}
          onCancel={() => setConfirmPending(false)}
          onConfirm={(options) => {
            setConfirmPending(false);
            void runBulk("confirm", options);
          }}
        />
      ) : null}

      {/* Bulk Discard Dialog */}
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

      {/* Single Candidate Discard Dialog */}
      {singleDiscardCandidate ? (
        <MailCandidateDiscardDialog
          title={t("mailImportDiscard.detailTitle")}
          description={t("mailImportDiscard.detailDescription", {
            merchant: singleDiscardCandidate.merchant,
          })}
          cancelLabel={t("common.cancel")}
          confirmLabel={t("mailImportDiscard.confirm")}
          busy={busy}
          onCancel={() => setSingleDiscardCandidate(null)}
          onConfirm={() => {
            const candidateToDiscard = singleDiscardCandidate;
            setSingleDiscardCandidate(null);
            void runSingleAction(candidateToDiscard, "discard");
          }}
        />
      ) : null}
    </>
  );
}

function CandidateRow({
  item,
  selected,
  busy,
  accounts,
  categories,
  jpyAccounts,
  onToggle,
  onAccountChange,
  onCategoryChange,
  onReview,
  onAction,
  onDiscard,
  t,
}: {
  item: MailCandidate;
  selected: boolean;
  busy: boolean;
  accounts: MailImportAccount[];
  categories: MailImportCategory[];
  jpyAccounts: MailImportAccount[];
  onToggle: () => void;
  onAccountChange: (accountId: string) => void;
  onCategoryChange: (categoryId: string | null) => void;
  onReview: () => void;
  onAction: (action: "confirm" | "defer" | "reopen") => void;
  onDiscard: () => void;
  t: (key: string, params?: Record<string, string | number>) => string;
}) {
  const isReviewable = item.status === "PENDING_REVIEW" || item.status === "DEFERRED";

  return (
    <tr className="body-sm border-b border-[var(--color-border-subtle)] text-[var(--color-text-base)] hover:bg-[var(--color-surface-muted)]/50 transition-colors">
      <td className="py-3">
        <input
          type="checkbox"
          checked={selected}
          onChange={onToggle}
          aria-label={t("mailImport.queue.selectCandidate", { merchant: item.merchant })}
        />
      </td>
      <td className="py-3 text-[var(--color-text-muted)] text-[13px]">{item.transactionDate}</td>
      <td className="py-3">
        <button
          type="button"
          onClick={onReview}
          className="font-medium text-[var(--color-text-strong)] hover:text-[var(--color-primary-700)] hover:underline text-left transition-colors truncate max-w-[200px] block"
          aria-label={`${t("common.edit")}: ${item.merchant}`}
        >
          {item.merchant}
        </button>
      </td>
      <td className="py-3">
        {isReviewable ? (
          <select
            aria-label={`${t("mailImport.detail.account")} (${item.merchant})`}
            value={item.accountId || ""}
            onChange={(e) => onAccountChange(e.target.value)}
            className="h-8 w-full rounded-[8px] border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-2 text-[12px] text-[var(--color-text-strong)] focus:outline-none focus:ring-1 focus:ring-[var(--color-primary-500)]"
          >
            <option value="">{t("mailImport.detail.chooseAccount")}</option>
            {jpyAccounts.map((account) => (
              <option key={account.id} value={account.id}>
                {account.name}
              </option>
            ))}
          </select>
        ) : (
          <span className="text-[12px] text-[var(--color-text-muted)] truncate block">
            {accounts.find((a) => a.id === item.accountId)?.name || item.accountId || "-"}
          </span>
        )}
      </td>
      <td className="py-3">
        {isReviewable ? (
          <select
            aria-label={`${t("mailImport.detail.category")} (${item.merchant})`}
            value={item.categoryId || ""}
            onChange={(e) => onCategoryChange(e.target.value || null)}
            className="h-8 w-full rounded-[8px] border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-2 text-[12px] text-[var(--color-text-strong)] focus:outline-none focus:ring-1 focus:ring-[var(--color-primary-500)]"
          >
            <option value="">{t("common.none")}</option>
            {categories.map((category) => (
              <option key={category.id} value={category.id}>
                {category.name}
              </option>
            ))}
          </select>
        ) : (
          <span className="text-[12px] text-[var(--color-text-muted)] truncate block">
            {categories.find((c) => c.id === item.categoryId)?.name || "-"}
          </span>
        )}
      </td>
      <td className="py-3 text-right tabular-nums font-mono font-medium text-[var(--color-text-strong)]">
        ¥{item.amount.toLocaleString()}
      </td>
      <td className="py-3 text-right">
        <div className="flex items-center justify-end gap-1.5">
          {item.status === "PENDING_REVIEW" ? (
            <>
              <Button
                size="sm"
                loading={busy}
                onClick={() => onAction("confirm")}
                className="h-8 px-2.5 text-[12px]"
              >
                {t("mailImport.detail.confirm")}
              </Button>
              <Button
                size="sm"
                variant="secondary"
                loading={busy}
                onClick={() => onAction("defer")}
                className="h-8 px-2.5 text-[12px]"
              >
                {t("mailImport.detail.defer")}
              </Button>
              <Button
                size="sm"
                variant="secondary"
                loading={busy}
                onClick={onDiscard}
                className="h-8 px-2.5 text-[12px]"
              >
                {t("mailImport.detail.discard")}
              </Button>
              <Button
                size="sm"
                variant="secondary"
                loading={busy}
                onClick={onReview}
                className="h-8 px-2 text-[12px]"
                aria-label={`${t("common.edit")} ${item.merchant}`}
              >
                {t("common.edit")}
              </Button>
            </>
          ) : item.status === "DEFERRED" ? (
            <>
              <Button
                size="sm"
                loading={busy}
                onClick={() => onAction("confirm")}
                className="h-8 px-2.5 text-[12px]"
              >
                {t("mailImport.detail.confirm")}
              </Button>
              <Button
                size="sm"
                variant="secondary"
                loading={busy}
                onClick={onDiscard}
                className="h-8 px-2.5 text-[12px]"
              >
                {t("mailImport.detail.discard")}
              </Button>
              <Button
                size="sm"
                variant="secondary"
                loading={busy}
                onClick={onReview}
                className="h-8 px-2 text-[12px]"
                aria-label={`${t("common.edit")} ${item.merchant}`}
              >
                {t("common.edit")}
              </Button>
            </>
          ) : item.status === "DISCARDED" ? (
            <>
              <Button
                size="sm"
                variant="secondary"
                loading={busy}
                onClick={() => onAction("reopen")}
                className="h-8 px-2.5 text-[12px]"
              >
                {t("mailImport.detail.reopen")}
              </Button>
              <Button
                size="sm"
                variant="secondary"
                loading={busy}
                onClick={onReview}
                className="h-8 px-2 text-[12px]"
                aria-label={`${t("common.edit")} ${item.merchant}`}
              >
                {t("common.edit")}
              </Button>
            </>
          ) : (
            <>
              <Badge tone="success" className="text-[10px] py-0.5 px-2">
                {t(`mailImport.queue.statuses.${item.status}`)}
              </Badge>
              <Button
                size="sm"
                variant="secondary"
                loading={busy}
                onClick={onReview}
                className="h-8 px-2 text-[12px]"
                aria-label={`${t("common.edit")} ${item.merchant}`}
              >
                {t("common.edit")}
              </Button>
            </>
          )}
        </div>
      </td>
    </tr>
  );
}
