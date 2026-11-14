"use client";

import { useCallback, useMemo, useRef, useState, useSyncExternalStore } from "react";
import { useRouter, useSearchParams } from "next/navigation";
import { shiftDateKey } from "../../../lib/date-utils";
import { navigationState } from "../../../lib/navigation-state";
import type { CategoryOption } from "../../categories";
import type { TransactionFilterChoice } from "../components/TransactionsFilter";
import type { TransactionListQuery, TransactionType } from "../model";
import {
  buildTransactionsUrl,
  currentDateInput,
  DEFAULT_PAGE_SIZE,
  getCompatibleCategoryId,
  MAX_PAGE_SIZE,
  parseUrlState,
} from "../transaction-list-helpers";
import { hasActiveTransactionFilters } from "../transaction-list-presentation";

export function useTransactionListFilters(categories: CategoryOption[]) {
  const router = useRouter();
  const searchParams = useSearchParams();
  const filterStatePath = "/transactions";
  const canonicalizedTransferUrlRef = useRef<string | null>(null);

  const initialValues = useMemo(() => {
    let urlDerived = null;
    if (searchParams) {
      urlDerived = parseUrlState(searchParams);
    }
    if (!urlDerived && typeof window !== "undefined") {
      urlDerived = parseUrlState(new URLSearchParams(window.location.search));
    }
    if (urlDerived) {
      return {
        page: urlDerived.page,
        pageSize: urlDerived.size,
        activeFilterChoice: urlDerived.choice,
        activeFrom: urlDerived.from,
        activeTo: urlDerived.to,
        activeType: urlDerived.type,
        activeAccountId: urlDerived.accountId,
        activeCategoryId: urlDerived.categoryId,
        historyQuery: urlDerived.query,
        highlight: urlDerived.highlight,
      };
    }
    const saved = navigationState.getFilters<{
      activeFilterChoice?: TransactionFilterChoice;
      activeFrom?: string;
      activeTo?: string;
      activeType?: "" | TransactionType;
      activeAccountId?: string;
      activeCategoryId?: string;
      historyQuery?: string;
      page?: number;
      pageSize?: number;
    }>(filterStatePath);
    return {
      page: typeof saved?.page === "number" && saved.page >= 0 ? saved.page : 0,
      pageSize:
        typeof saved?.pageSize === "number" && saved.pageSize > 0
          ? Math.min(saved.pageSize, MAX_PAGE_SIZE)
          : DEFAULT_PAGE_SIZE,
      activeFilterChoice: saved?.activeFilterChoice || "all",
      activeFrom: saved?.activeFrom || "",
      activeTo: saved?.activeTo || "",
      activeType: saved?.activeType ?? "",
      activeAccountId: saved?.activeAccountId || "",
      activeCategoryId: saved?.activeCategoryId || "",
      historyQuery: saved?.historyQuery || "",
      highlight: "",
    };
  }, []);

  const [highlightId, setHighlightId] = useState(initialValues.highlight || "");
  const [page, setPage] = useState(initialValues.page);
  const [pageSize, setPageSize] = useState(initialValues.pageSize);
  const [activeFilterChoice, setActiveFilterChoice] = useState<TransactionFilterChoice>(
    initialValues.activeFilterChoice,
  );
  const [activeFrom, setActiveFrom] = useState(initialValues.activeFrom);
  const [activeTo, setActiveTo] = useState(initialValues.activeTo);
  const [activeType, setActiveType] = useState<"" | TransactionType>(initialValues.activeType);
  const [activeAccountId, setActiveAccountId] = useState(initialValues.activeAccountId);
  const [activeCategoryId, setActiveCategoryId] = useState(initialValues.activeCategoryId);
  const [historyQuery, setHistoryQuery] = useState(initialValues.historyQuery);
  const [historyInput, setHistoryInput] = useState(initialValues.historyQuery);

  const dateRange = useMemo(() => {
    if (activeFilterChoice === "1m") {
      return { from: shiftDateKey(currentDateInput(), -30), to: currentDateInput() };
    }
    if (activeFilterChoice === "3m") {
      return { from: shiftDateKey(currentDateInput(), -90), to: currentDateInput() };
    }
    if (activeFilterChoice === "custom" && activeFrom && activeTo) {
      return { from: activeFrom, to: activeTo };
    }
    if (activeFrom && activeTo) {
      return { from: activeFrom, to: activeTo };
    }
    if (activeFrom || activeTo) {
      return { from: activeFrom || undefined, to: activeTo || undefined };
    }
    return null;
  }, [activeFilterChoice, activeFrom, activeTo]);

  const queryFilters: TransactionListQuery = useMemo(
    () => ({
      page,
      size: pageSize,
      from: dateRange?.from || activeFrom || undefined,
      to: dateRange?.to || activeTo || undefined,
      accountId: activeAccountId || undefined,
      categoryId: getCompatibleCategoryId(categories, activeCategoryId, activeType) || undefined,
      type: activeType || undefined,
      query: historyQuery || undefined,
    }),
    [
      page,
      pageSize,
      dateRange,
      activeFrom,
      activeTo,
      activeAccountId,
      categories,
      activeCategoryId,
      activeType,
      historyQuery,
    ],
  );

  const subscribeCategoryAndUrlSync = useCallback(
    (onStoreChange: () => void) => {
      void onStoreChange;
      if (categories.length > 0 && activeCategoryId) {
        const compatibleId = getCompatibleCategoryId(categories, activeCategoryId, activeType);
        if (compatibleId !== activeCategoryId) {
          setActiveCategoryId(compatibleId);
          const nextUrl = buildTransactionsUrl({
            page,
            size: pageSize,
            from: activeFrom,
            to: activeTo,
            accountId: activeAccountId,
            categoryId: compatibleId,
            type: activeType,
            query: historyQuery,
          });
          router.replace(nextUrl, { scroll: false });
          navigationState.setFilters(filterStatePath, {
            activeFilterChoice,
            activeFrom,
            activeTo,
            activeType,
            activeAccountId,
            activeCategoryId: compatibleId,
            historyQuery,
            page,
            pageSize,
          });
        }
      }
      return () => {};
    },
    [
      categories,
      activeCategoryId,
      activeType,
      page,
      pageSize,
      activeFrom,
      activeTo,
      activeAccountId,
      historyQuery,
      router,
      filterStatePath,
      activeFilterChoice,
    ],
  );
  useSyncExternalStore(
    subscribeCategoryAndUrlSync,
    () => null,
    () => null,
  );

  const searchParamsString = searchParams ? searchParams.toString() : "";

  const subscribeSearchParamsSync = useCallback(
    (onStoreChange: () => void) => {
      void onStoreChange;
      let parsed = null;
      if (searchParams) {
        parsed = parseUrlState(searchParams);
      }
      if (!parsed && typeof window !== "undefined") {
        parsed = parseUrlState(new URLSearchParams(window.location.search));
      }
      if (parsed) {
        if (parsed.type === "transfer" && parsed.categoryId === "" && typeof window !== "undefined") {
          const currentUrl = `${window.location.pathname}${window.location.search}`;
          const canonicalUrl = buildTransactionsUrl({
            page: parsed.page,
            size: parsed.size,
            from: parsed.from,
            to: parsed.to,
            accountId: parsed.accountId,
            categoryId: "",
            type: parsed.type,
            query: parsed.query,
          });
          const hasCategoryInUrl = new URLSearchParams(window.location.search).has("categoryId");
          if (hasCategoryInUrl && canonicalizedTransferUrlRef.current !== currentUrl) {
            canonicalizedTransferUrlRef.current = currentUrl;
            router.replace(canonicalUrl, { scroll: false });
          }
        }
        setPage(parsed.page);
        setPageSize(parsed.size);
        setActiveFilterChoice(parsed.choice);
        setActiveFrom(parsed.from);
        setActiveTo(parsed.to);
        setActiveType(parsed.type);
        setActiveAccountId(parsed.accountId);
        setActiveCategoryId(parsed.categoryId);
        setHistoryQuery(parsed.query);
        setHistoryInput(parsed.query);
        if (parsed.highlight) {
          setHighlightId(parsed.highlight);
        }
        navigationState.setFilters(filterStatePath, {
          activeFilterChoice: parsed.choice,
          activeFrom: parsed.from,
          activeTo: parsed.to,
          activeType: parsed.type,
          activeAccountId: parsed.accountId,
          activeCategoryId: parsed.categoryId,
          historyQuery: parsed.query,
          page: parsed.page,
          pageSize: parsed.size,
        });
      }
      return () => {};
    },
    [searchParamsString, filterStatePath],
  );
  useSyncExternalStore(
    subscribeSearchParamsSync,
    () => null,
    () => null,
  );

  const persistFilterState = (next: {
    page: number;
    size: number;
    choice: TransactionFilterChoice;
    from: string;
    to: string;
    type: "" | TransactionType;
    accountId: string;
    categoryId: string;
    query: string;
  }) => {
    const nextUrl = buildTransactionsUrl({
      page: next.page,
      size: next.size,
      from: next.from,
      to: next.to,
      accountId: next.accountId,
      categoryId: next.categoryId,
      type: next.type,
      query: next.query,
    });
    router.replace(nextUrl, { scroll: false });
    navigationState.setFilters(filterStatePath, {
      activeFilterChoice: next.choice,
      activeFrom: next.from,
      activeTo: next.to,
      activeType: next.type,
      activeAccountId: next.accountId,
      activeCategoryId: next.categoryId,
      historyQuery: next.query,
      page: next.page,
      pageSize: next.size,
    });
  };

  const handleSearchSubmit = () => {
    const nextQuery = historyInput.trim();
    const compatibleCategoryId = getCompatibleCategoryId(categories, activeCategoryId, activeType);
    setHistoryQuery(nextQuery);
    setPage(0);
    persistFilterState({
      page: 0,
      size: pageSize,
      choice: activeFilterChoice,
      from: activeFrom,
      to: activeTo,
      type: activeType,
      accountId: activeAccountId,
      categoryId: compatibleCategoryId,
      query: nextQuery,
    });
  };

  const resetAdvancedFilters = () => {
    setActiveFilterChoice("all");
    setActiveFrom("");
    setActiveTo("");
    setActiveType("");
    setActiveCategoryId("");
    setActiveAccountId("");
    setHistoryQuery("");
    setHistoryInput("");
    setPage(0);
    persistFilterState({
      page: 0,
      size: pageSize,
      choice: "all",
      from: "",
      to: "",
      type: "",
      accountId: "",
      categoryId: "",
      query: "",
    });
  };

  const updateTypeFilter = (nextType: "" | TransactionType) => {
    const nextCategoryId = getCompatibleCategoryId(categories, activeCategoryId, nextType);
    setActiveType(nextType);
    setActiveCategoryId(nextCategoryId);
    setPage(0);
    persistFilterState({
      page: 0,
      size: pageSize,
      choice: activeFilterChoice,
      from: activeFrom,
      to: activeTo,
      type: nextType,
      accountId: activeAccountId,
      categoryId: nextCategoryId,
      query: historyQuery,
    });
  };

  const removeFilter = (filter: "date" | "query" | "type" | "account" | "category") => {
    const nextChoice = filter === "date" ? "all" : activeFilterChoice;
    const nextFrom = filter === "date" ? "" : activeFrom;
    const nextTo = filter === "date" ? "" : activeTo;
    const nextType = filter === "type" ? "" : activeType;
    const nextAccountId = filter === "account" ? "" : activeAccountId;
    const nextCategoryId =
      filter === "category" ? "" : getCompatibleCategoryId(categories, activeCategoryId, nextType);
    const nextQuery = filter === "query" ? "" : historyQuery;

    setActiveFilterChoice(nextChoice);
    setActiveFrom(nextFrom);
    setActiveTo(nextTo);
    setActiveType(nextType);
    setActiveAccountId(nextAccountId);
    setActiveCategoryId(nextCategoryId);
    setHistoryQuery(nextQuery);
    setHistoryInput(nextQuery);
    setPage(0);

    persistFilterState({
      page: 0,
      size: pageSize,
      choice: nextChoice,
      from: nextFrom,
      to: nextTo,
      type: nextType,
      accountId: nextAccountId,
      categoryId: nextCategoryId,
      query: nextQuery,
    });
  };

  const handleClearSearch = () => {
    const compatibleCategoryId = getCompatibleCategoryId(categories, activeCategoryId, activeType);
    setHistoryInput("");
    setHistoryQuery("");
    setPage(0);
    persistFilterState({
      page: 0,
      size: pageSize,
      choice: activeFilterChoice,
      from: activeFrom,
      to: activeTo,
      type: activeType,
      accountId: activeAccountId,
      categoryId: compatibleCategoryId,
      query: "",
    });
  };

  const applyAdvancedFilters = ({
    choice,
    from,
    to,
    type,
    categoryId,
    accountId,
  }: {
    choice: TransactionFilterChoice;
    from: string;
    to: string;
    type: "" | TransactionType;
    categoryId: string;
    accountId: string;
  }) => {
    const nextType = type;
    const nextCategoryId = getCompatibleCategoryId(categories, categoryId, nextType);
    let nextFrom = from;
    let nextTo = to;
    if (choice === "1m") {
      nextFrom = shiftDateKey(currentDateInput(), -30);
      nextTo = currentDateInput();
    } else if (choice === "3m") {
      nextFrom = shiftDateKey(currentDateInput(), -90);
      nextTo = currentDateInput();
    } else if (choice === "all") {
      nextFrom = "";
      nextTo = "";
    }
    setActiveFilterChoice(choice);
    setActiveFrom(nextFrom);
    setActiveTo(nextTo);
    setActiveType(nextType);
    setActiveCategoryId(nextCategoryId);
    setActiveAccountId(accountId);
    setPage(0);

    persistFilterState({
      page: 0,
      size: pageSize,
      choice,
      from: nextFrom,
      to: nextTo,
      type: nextType,
      accountId,
      categoryId: nextCategoryId,
      query: historyQuery,
    });
  };

  const goToPage = (nextPage: number) => {
    const compatibleCategoryId = getCompatibleCategoryId(categories, activeCategoryId, activeType);
    setPage(nextPage);
    persistFilterState({
      page: nextPage,
      size: pageSize,
      choice: activeFilterChoice,
      from: activeFrom,
      to: activeTo,
      type: activeType,
      accountId: activeAccountId,
      categoryId: compatibleCategoryId,
      query: historyQuery,
    });
  };

  const hasActiveFilters = useMemo(
    () =>
      hasActiveTransactionFilters({
        choice: activeFilterChoice,
        from: activeFrom,
        to: activeTo,
        type: activeType,
        accountId: activeAccountId,
        categoryId: activeCategoryId,
        query: historyQuery,
      }),
    [activeFilterChoice, activeFrom, activeTo, activeType, activeAccountId, activeCategoryId, historyQuery],
  );

  const activeFilterCount = [
    activeFilterChoice !== "all" || Boolean(activeFrom) || Boolean(activeTo),
    Boolean(activeType),
    Boolean(activeAccountId),
    Boolean(activeCategoryId && activeType !== "transfer"),
    Boolean(historyQuery.trim()),
  ].filter(Boolean).length;

  return {
    highlightId,
    setHighlightId,
    page,
    pageSize,
    activeFilterChoice,
    activeFrom,
    activeTo,
    activeType,
    activeAccountId,
    activeCategoryId,
    historyQuery,
    historyInput,
    setHistoryInput,
    queryFilters,
    hasActiveFilters,
    activeFilterCount,
    handleSearchSubmit,
    resetAdvancedFilters,
    updateTypeFilter,
    removeFilter,
    handleClearSearch,
    clearAllFilters: resetAdvancedFilters,
    applyAdvancedFilters,
    goToPage,
  };
}
