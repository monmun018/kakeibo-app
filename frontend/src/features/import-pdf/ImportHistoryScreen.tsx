"use client";

import { useQuery } from "@tanstack/react-query";
import { FileStack, ShieldAlert, TriangleAlert } from "lucide-react";
import Link from "next/link";
import { useState } from "react";
import { IntakeSourceTabs } from "../../components/intake-source-tabs";
import { Button } from "../../components/ui/button";
import { useI18n } from "../../components/i18n-provider";
import { ProtectedShell } from "../../components/protected-shell";
import { Badge } from "../../components/ui/badge";
import { buttonClassName } from "../../components/ui/button";
import { EmptyState, ErrorState, LoadingState } from "../../components/ui/empty-state";
import { Surface } from "../../components/ui/surface";
import { usePageHeader } from "../../hooks/use-page-header";
import { extractErrorMessage } from "../../lib/api-error";
import { useSafeQueryClient } from "../../lib/query-client";
import { listImportHistory } from "./api";
import type { ImportHistoryItem } from "./model";

function shortId(value: string) {
  if (!value) return "—";
  return value.length > 10 ? `${value.slice(0, 8)}…${value.slice(-2)}` : value;
}

function formatDateTime(value: string, locale: string) {
  const d = new Date(value);
  if (Number.isNaN(d.getTime())) return value;
  return d.toLocaleString(locale);
}

const EMPTY_HISTORY_ITEMS: ImportHistoryItem[] = [];

export function ImportHistoryScreen() {
  const { t, lang } = useI18n();
  const queryClient = useSafeQueryClient();
  const [page, setPage] = useState(0);
  const [size] = useState(20);

  const {
    data: historyResponse,
    isLoading: loading,
    error: queryError,
    refetch: loadHistory,
  } = useQuery(
    {
      queryKey: ["import-pdf", "history", page, size],
      queryFn: () => listImportHistory(page, size),
      staleTime: 0,
    },
    queryClient,
  );

  const items = historyResponse?.items ?? EMPTY_HISTORY_ITEMS;
  const total = historyResponse?.total ?? 0;
  const error = queryError ? extractErrorMessage(queryError, t) || t("pdfImport.historyError") : null;

  const maxPage = Math.max(0, Math.ceil(total / size) - 1);

  usePageHeader(
    {
      title: t("nav.intake"),
      actions:
        loading || error || total > 0 ? (
          <Link
            href="/tools/import-pdf/start"
            className={buttonClassName({ variant: "primary", size: "sm" })}
          >
            {t("nav.importIcPdf")}
          </Link>
        ) : undefined,
    },
    [error, loading, t, total],
  );

  return (
    <ProtectedShell title={t("nav.intake")} hideContentHeader showRouteBreadcrumb={false}>
      <div className="mx-auto w-full max-w-7xl min-w-0 space-y-4">
        <IntakeSourceTabs active="ic-pdf" />

        {error ? (
          <ErrorState
            title={t("pdfImport.historyError")}
            description={error}
            action={
              <Button variant="secondary" type="button" onClick={() => void loadHistory()}>
                {t("pdfImport.retry")}
              </Button>
            }
          />
        ) : null}

        {loading && items.length === 0 ? <LoadingState label={t("pdfImport.historyLoading")} /> : null}

        {!loading && !error && items.length === 0 ? (
          <EmptyState
            icon={<FileStack className="h-5 w-5" aria-hidden="true" />}
            title={t("pdfImport.historyEmpty")}
            description={t("pdfImport.historyEmptyDescription")}
            action={
              <Link
                href="/tools/import-pdf/start"
                className={buttonClassName({ variant: "primary", size: "md" })}
              >
                {t("nav.importIcPdf")}
              </Link>
            }
          />
        ) : null}

        {!error && items.length > 0 ? (
          <div className="grid gap-3">
            {items.map((item) => {
              const warningsTone = item.warningsCount > 0 ? "warning" : "success";
              return (
                <Surface
                  key={item.id}
                  variant="interactive"
                  padding="md"
                  className="flex flex-col gap-4 md:flex-row md:items-start md:justify-between"
                >
                  <div className="min-w-0">
                    <div className="flex flex-wrap items-center gap-2">
                      <p className="title-sm text-[var(--color-text-strong)]">
                        {item.title || t("pdfImport.untitled")}
                      </p>
                      <Badge tone="neutral" className="normal-case">
                        v{item.parserVersion}
                      </Badge>
                      <Badge tone={warningsTone} className="normal-case">
                        {item.warningsCount > 0 ? (
                          <span className="inline-flex items-center gap-1.5">
                            <TriangleAlert className="h-3.5 w-3.5" aria-hidden="true" />
                            {t("pdfImport.warningsCount", { count: item.warningsCount })}
                          </span>
                        ) : (
                          <span className="inline-flex items-center gap-1.5">
                            <ShieldAlert className="h-3.5 w-3.5" aria-hidden="true" />
                            {t("pdfImport.noWarnings")}
                          </span>
                        )}
                      </Badge>
                    </div>
                    <p className="body-sm mt-1 text-[var(--color-text-muted)]">
                      {t("pdfImport.session")} <span className="font-mono">{shortId(item.id)}</span> ·{" "}
                      {formatDateTime(item.createdAt, lang)}
                    </p>
                    <div className="mt-3 flex flex-wrap items-center gap-2">
                      <span className="app-soft-chip">
                        {t("pdfImport.rows")}{" "}
                        <span className="ml-1 text-[var(--color-text-strong)]">{item.parsedRows}</span>
                      </span>
                      {item.currency ? (
                        <span className="app-soft-chip">
                          {t("pdfImport.currency")}{" "}
                          <span className="ml-1 text-[var(--color-text-strong)]">{item.currency}</span>
                        </span>
                      ) : null}
                      {item.profile ? (
                        <span className="app-soft-chip">
                          {t("pdfImport.profile")}{" "}
                          <span className="ml-1 text-[var(--color-text-strong)]">{item.profile}</span>
                        </span>
                      ) : null}
                    </div>
                  </div>

                  <div className="flex shrink-0 flex-wrap items-center gap-2">
                    <Link
                      href={`/tools/import-pdf/history/${item.id}`}
                      className={buttonClassName({ variant: "secondary", size: "sm" })}
                    >
                      {t("pdfImport.openDetail")}
                    </Link>
                  </div>
                </Surface>
              );
            })}
          </div>
        ) : null}

        {maxPage > 0 || page > 0 ? (
          <Surface padding="sm" className="mt-3 flex flex-wrap items-center justify-between gap-3">
            <Button
              type="button"
              variant="secondary"
              onClick={() => setPage((p) => Math.max(0, p - 1))}
              disabled={page === 0 || loading}
            >
              {t("pdfImport.previous")}
            </Button>
            <span className="body-sm text-[var(--color-text-muted)]">
              {t("pdfImport.pagination", { page: page + 1, pages: maxPage + 1, total })}
            </span>
            <Button
              type="button"
              variant="secondary"
              onClick={() => setPage((p) => Math.min(maxPage, p + 1))}
              disabled={page >= maxPage || loading}
            >
              {t("pdfImport.next")}
            </Button>
          </Surface>
        ) : null}
      </div>
    </ProtectedShell>
  );
}
