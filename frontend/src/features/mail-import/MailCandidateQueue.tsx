"use client";

import { useCallback, useMemo, useRef, useState, useSyncExternalStore } from "react";
import { Button } from "../../components/ui/button";
import { useDevice } from "../../components/device-provider";
import { useI18n } from "../../components/i18n-provider";
import { useNotification } from "../../components/notification-provider";
import { EmptyState, ErrorState, LoadingState } from "../../components/ui/empty-state";
import { SelectField } from "../../components/ui/field";
import { Surface } from "../../components/ui/surface";
import {
  bulkAction,
  candidateAction,
  getConnection,
  listAccounts,
  listCandidates,
  listExpenseCategories,
  mailImportErrorMessage,
  suggestCategories,
} from "./api";
import { MailQueueDesktopTable } from "./desktop/CandidateQueueTable";
import { MailCandidateConfirmDialog } from "./MailCandidateConfirmDialog";
import { MailCandidateDiscardDialog } from "./MailCandidateDiscardDialog";
import { MailCandidateReviewDialog } from "./MailCandidateReviewDialog";
import { MailQueueMobileCards } from "./mobile/CandidateQueueCards";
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
  const isMobile = useDevice() === "mobile";
  const notification = useNotification();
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
  const [aiSuggesting, setAiSuggesting] = useState(false);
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
          setAiSuggesting(false);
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
          defaultAccountIdRef.current !== undefined
            ? defaultAccountIdRef.current
            : (conn?.defaultAccountId ?? null);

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

  const subscribeInitialQueueLoad = useCallback(
    (onStoreChange: () => void) => {
      void onStoreChange;
      void load();
      return () => {};
    },
    [load, queueReloadVersion],
  );
  useSyncExternalStore(
    subscribeInitialQueueLoad,
    () => null,
    () => null,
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
        categorySuggestionSource: draft.hasCategoryEdit ? null : item.categorySuggestionSource,
        categorySuggestionConfidence: draft.hasCategoryEdit ? null : item.categorySuggestionConfidence,
      };
    });
  }, [page, drafts]);

  const isReviewableTab = status === "PENDING_REVIEW" || status === "DEFERRED";

  const selectedCandidates = useMemo(
    () => current.filter((item) => selected.has(item.id)),
    [current, selected],
  );

  const aiEligibleIds = useMemo(() => {
    if (!isReviewableTab) return [];
    const pool = selectedCandidates.length > 0 ? selectedCandidates : current;
    return pool.filter((item) => !item.categoryId).map((item) => item.id);
  }, [isReviewableTab, selectedCandidates, current]);

  const totalSelectedAmount = useMemo(
    () => selectedCandidates.reduce((sum, item) => sum + (Number.isFinite(item.amount) ? item.amount : 0), 0),
    [selectedCandidates],
  );

  const handleBulkConfirmClick = () => {
    if (!selectedCandidates.length) return;
    const missingAccountCount = selectedCandidates.filter(
      (item) => !item.accountId || !jpyAccounts.some((acc) => acc.id === item.accountId),
    ).length;
    const missingCategoryCount = selectedCandidates.filter(
      (item) => !item.categoryId || !categories.some((cat) => cat.id === item.categoryId),
    ).length;
    if (missingAccountCount > 0 && missingCategoryCount > 0) {
      const message = t("mailImport.errors.bulkMissingAccountAndCategory", {
        accountCount: missingAccountCount,
        categoryCount: missingCategoryCount,
      });
      setError(message);
      notification.error(message);
      return;
    }
    if (missingAccountCount > 0) {
      const message = t("mailImport.errors.bulkMissingAccount", { count: missingAccountCount });
      setError(message);
      notification.error(message);
      return;
    }
    if (missingCategoryCount > 0) {
      const message = t("mailImport.errors.bulkMissingCategory", { count: missingCategoryCount });
      setError(message);
      notification.error(message);
      return;
    }
    setError("");
    setConfirmPending(true);
  };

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
      if (!candidate.categoryId || !categories.some((item) => item.id === candidate.categoryId)) {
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

  const runBulk = async (action: "confirm" | "defer" | "discard", options?: BulkConfirmOptions) => {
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
            (item.status === "PENDING_REVIEW" || item.status === "DEFERRED") && !succeededIdSet.has(item.id),
        );
        const shouldResetToFirstPage =
          succeededCount === result.outcomes.length && failedCount === 0 && !remainingActionableOnPage;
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

  const runAiSuggest = async () => {
    if (!aiEligibleIds.length || aiSuggesting || busy) return;
    const originViewVersion = viewVersionRef.current;
    const targetIds = aiEligibleIds.slice(0, 50);
    setAiSuggesting(true);
    setError("");
    activeRequestsRef.current += 1;
    try {
      const response = await suggestCategories(targetIds);
      if (originViewVersion !== viewVersionRef.current) return;
      if (response.candidates.length > 0) {
        const updatedById = new Map(response.candidates.map((candidate) => [candidate.id, candidate]));
        for (const candidate of response.candidates) {
          savedSnapshotsRef.current[candidate.id] = candidate;
        }
        setPage((prev) => {
          if (!prev) return prev;
          return {
            ...prev,
            items: prev.items.map((item) => {
              const updated = updatedById.get(item.id);
              if (!updated) return item;
              return {
                ...item,
                version: updated.version,
                categoryId: updated.categoryId,
                categorySuggestionSource: updated.categorySuggestionSource,
                categorySuggestionConfidence: updated.categorySuggestionConfidence,
              };
            }),
          };
        });
        setDrafts((prev) => {
          let changed = false;
          const next = { ...prev };
          for (const [id, updated] of updatedById) {
            const existing = next[id];
            if (existing) {
              if (existing.hasCategoryEdit) {
                next[id] = {
                  ...existing,
                  baseVersion: updated.version,
                };
              } else if (existing.hasAccountEdit) {
                next[id] = {
                  ...existing,
                  baseVersion: updated.version,
                  categoryId: updated.categoryId,
                };
              } else {
                delete next[id];
              }
              changed = true;
            }
          }
          return changed ? next : prev;
        });
      }
      if (response.suggestedCount > 0) {
        notification.success(
          t("mailImport.queue.aiSuggestSuccess", {
            suggested: response.suggestedCount,
            total: targetIds.length,
          }),
        );
      } else {
        notification.info(t("mailImport.queue.aiSuggestNone"));
      }
    } catch (reason) {
      if (originViewVersion === viewVersionRef.current) {
        notification.error(mailImportErrorMessage(reason, t, "mailImport.queue.aiSuggestError"));
      }
    } finally {
      activeRequestsRef.current = Math.max(0, activeRequestsRef.current - 1);
      if (originViewVersion === viewVersionRef.current) {
        setAiSuggesting(false);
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

        <div className="flex items-center gap-2 body-sm text-[var(--color-text-muted)]">
          <span>{t("mailImport.queue.sort")}</span>
          <SelectField
            size="sm"
            aria-label={t("mailImport.queue.sort")}
            value={sort}
            onChange={(event) => {
              const next = event.target.value as typeof sort;
              setSort(next);
              sortRef.current = next;
              setBack([]);
              void load(status, undefined, next, { resetState: true });
            }}
            wrapperClassName="w-auto min-w-[144px]"
          >
            <option value="transactionDate,desc">{t("mailImport.queue.sortNewest")}</option>
            <option value="transactionDate,asc">{t("mailImport.queue.sortOldest")}</option>
          </SelectField>
        </div>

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
              <div>
                {isReviewableTab ? (
                  <Button
                    variant="secondary"
                    loading={aiSuggesting}
                    disabled={busy || aiSuggesting || aiEligibleIds.length === 0}
                    onClick={() => void runAiSuggest()}
                  >
                    <svg
                      aria-hidden="true"
                      viewBox="0 0 20 20"
                      fill="currentColor"
                      className="mr-1.5 h-4 w-4 text-[var(--color-primary-600)]"
                    >
                      <path d="M10.868 2.884c-.321-.772-1.415-.772-1.736 0l-1.83 4.401-4.753.381c-.833.067-1.171 1.107-.536 1.651l3.62 3.102-1.106 4.637c-.194.813.691 1.456 1.405 1.02L10 15.591l4.069 2.485c.713.436 1.598-.207 1.404-1.02l-1.106-4.637 3.62-3.102c.635-.544.297-1.584-.536-1.65l-4.752-.382-1.831-4.401Z" />
                    </svg>
                    {aiEligibleIds.length > 0
                      ? t("mailImport.queue.aiSupport", { count: aiEligibleIds.length })
                      : t("mailImport.queue.aiSupportEmpty")}
                  </Button>
                ) : null}
              </div>
              <div className="flex flex-wrap gap-2">
                <Button
                  loading={busy}
                  disabled={aiSuggesting || !selectedCandidates.length}
                  onClick={handleBulkConfirmClick}
                >
                  {t("mailImport.queue.confirm", { count: selectedCandidates.length })}
                </Button>
                <Button
                  variant="secondary"
                  loading={busy}
                  disabled={aiSuggesting || !selectedCandidates.length}
                  onClick={() => void runBulk("defer")}
                >
                  {t("mailImport.queue.defer", { count: selectedCandidates.length })}
                </Button>
                <Button
                  variant="secondary"
                  loading={busy}
                  disabled={aiSuggesting || !selectedCandidates.length}
                  onClick={() => setDiscardPending(true)}
                >
                  {t("mailImport.queue.discard", { count: selectedCandidates.length })}
                </Button>
              </div>
            </div>

            {isMobile ? (
              <MailQueueMobileCards
                items={current}
                selected={selected}
                busy={busy}
                categories={categories}
                jpyAccounts={jpyAccounts}
                onToggleItem={(id) =>
                  setSelected((old) => {
                    const next = new Set(old);
                    next.has(id) ? next.delete(id) : next.add(id);
                    return next;
                  })
                }
                onAccountChange={handleAccountChange}
                onCategoryChange={handleCategoryChange}
                onReview={(item) => setReviewCandidate(item)}
                onAction={(item, action) => void runSingleAction(item, action)}
                onDiscard={(item) => setSingleDiscardCandidate(item)}
              />
            ) : (
              <MailQueueDesktopTable
                items={current}
                selected={selected}
                busy={busy}
                accounts={accounts}
                categories={categories}
                jpyAccounts={jpyAccounts}
                onToggleAll={toggleAll}
                onToggleItem={(id) =>
                  setSelected((old) => {
                    const next = new Set(old);
                    next.has(id) ? next.delete(id) : next.add(id);
                    return next;
                  })
                }
                onAccountChange={handleAccountChange}
                onCategoryChange={handleCategoryChange}
                onReview={(item) => setReviewCandidate(item)}
                onAction={(item, action) => void runSingleAction(item, action)}
                onDiscard={(item) => setSingleDiscardCandidate(item)}
              />
            )}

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
          busy={busy}
          onCancel={() => setConfirmPending(false)}
          onConfirm={() => {
            setConfirmPending(false);
            void runBulk("confirm");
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
