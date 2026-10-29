"use client";

import { useQuery } from "@tanstack/react-query";
import { FileStack, ShieldAlert, TriangleAlert } from "lucide-react";
import Link from "next/link";
import { useCallback, useState } from "react";
import { Breadcrumb } from "../../components/breadcrumb";
import { Button } from "../../components/button";
import { useI18n } from "../../components/i18n-provider";
import { ProtectedShell } from "../../components/protected-shell";
import { TransactionsSecondaryNav } from "../../components/transactions-secondary-nav";
import { Badge } from "../../components/ui/badge";
import { EmptyState, ErrorState, LoadingState } from "../../components/ui/empty-state";
import { PageHeader } from "../../components/ui/page-header";
import { Surface } from "../../components/ui/surface";
import { extractErrorMessage } from "../../lib/api-error";
import { useSafeQueryClient } from "../../lib/query-client";
import { importPdfBreadcrumb } from "../../lib/route-context";
import { listImportHistory } from "./api";
import type { ImportHistoryItem } from "./model";

function shortId(value: string) {
  if (!value) return "—";
  return value.length > 10 ? `${value.slice(0, 8)}…${value.slice(-2)}` : value;
}

function formatDateTime(value: string) {
  const d = new Date(value);
  if (Number.isNaN(d.getTime())) return value;
  return d.toLocaleString();
}

export function ImportHistoryScreen() {
  const { t } = useI18n();
  const queryClient = useSafeQueryClient();
  const [items, setItems] = useState<ImportHistoryItem[]>([]);
  const [page, setPage] = useState(0);
  const [size] = useState(20);
  const [total, setTotal] = useState(0);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const loadHistory = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const response = await listImportHistory(page, size);
      setItems(response.items || []);
      setTotal(response.total || 0);
    } catch (err: unknown) {
      setError(extractErrorMessage(err, t) || "Failed to load import history.");
    } finally {
      setLoading(false);
    }
  }, [page, size, t]);

  useQuery(
    {
      queryKey: ["import-pdf", "history", page, size],
      queryFn: async () => {
        await loadHistory();
        return null;
      },
      staleTime: 0,
    },
    queryClient,
  );

  const maxPage = Math.max(0, Math.ceil(total / size) - 1);

  return (
    <ProtectedShell title="Import History" showRouteBreadcrumb={false} hideContentHeader>
      <PageHeader
        eyebrow="Tools"
        title="Import history"
        description="Review past PDF import sessions, inspect warnings, and jump back into detail when you need to reconcile a file."
        actions={
          <>
            <Link href="/tools/import-pdf/start" className="inline-flex">
              <Button variant="primary">Start import</Button>
            </Link>
            <Link href="/tools/import-pdf" className="inline-flex">
              <Button variant="secondary">Back to overview</Button>
            </Link>
          </>
        }
      />
      <Breadcrumb
        items={importPdfBreadcrumb("history", {
          tools: t("navGroups.tools"),
          tool: t("nav.importStatement"),
          overview: t("navGroups.overview"),
          start: t("toolsPage.startImport"),
          history: t("toolsPage.importHistory"),
          detail: t("shell.detail"),
        })}
      />
      <TransactionsSecondaryNav />

      {error ? (
        <ErrorState
          title="Could not load import history"
          description={error}
          action={
            <Button variant="secondary" type="button" onClick={() => void loadHistory()}>
              Try again
            </Button>
          }
        />
      ) : null}

      {loading && items.length === 0 ? <LoadingState label="Loading import history…" /> : null}

      {!loading && !error && items.length === 0 ? (
        <EmptyState
          icon={<FileStack className="h-5 w-5" aria-hidden="true" />}
          title="No import history yet"
          description="Run your first statement import and the sessions will appear here for later review."
          action={
            <Link href="/tools/import-pdf/start" className="inline-flex">
              <Button variant="primary">Start import</Button>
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
                      {item.title || "Untitled import"}
                    </p>
                    <Badge tone="neutral" className="normal-case">
                      v{item.parserVersion}
                    </Badge>
                    <Badge tone={warningsTone} className="normal-case">
                      {item.warningsCount > 0 ? (
                        <span className="inline-flex items-center gap-1.5">
                          <TriangleAlert className="h-3.5 w-3.5" aria-hidden="true" />
                          {item.warningsCount} warnings
                        </span>
                      ) : (
                        <span className="inline-flex items-center gap-1.5">
                          <ShieldAlert className="h-3.5 w-3.5" aria-hidden="true" />
                          No warnings
                        </span>
                      )}
                    </Badge>
                  </div>
                  <p className="body-sm mt-1 text-[var(--color-text-muted)]">
                    Session <span className="font-mono">{shortId(item.id)}</span> ·{" "}
                    {formatDateTime(item.createdAt)}
                  </p>
                  <div className="mt-3 flex flex-wrap items-center gap-2">
                    <span className="app-soft-chip">
                      Rows <span className="ml-1 text-[var(--color-text-strong)]">{item.parsedRows}</span>
                    </span>
                    {item.currency ? (
                      <span className="app-soft-chip">
                        Currency <span className="ml-1 text-[var(--color-text-strong)]">{item.currency}</span>
                      </span>
                    ) : null}
                    {item.profile ? (
                      <span className="app-soft-chip">
                        Profile <span className="ml-1 text-[var(--color-text-strong)]">{item.profile}</span>
                      </span>
                    ) : null}
                  </div>
                </div>

                <div className="flex shrink-0 flex-wrap items-center gap-2">
                  <Link href={`/tools/import-pdf/history/${item.id}`} className="inline-flex">
                    <Button variant="secondary">Open detail</Button>
                  </Link>
                </div>
              </Surface>
            );
          })}
        </div>
      ) : null}

      <Surface padding="sm" className="mt-3 flex flex-wrap items-center justify-between gap-3">
        <Button
          type="button"
          variant="secondary"
          onClick={() => setPage((p) => Math.max(0, p - 1))}
          disabled={page === 0 || loading}
        >
          Prev
        </Button>
        <span className="body-sm text-[var(--color-text-muted)]">
          Page {page + 1} / {maxPage + 1} · {total} sessions
        </span>
        <Button
          type="button"
          variant="secondary"
          onClick={() => setPage((p) => Math.min(maxPage, p + 1))}
          disabled={page >= maxPage || loading}
        >
          Next
        </Button>
      </Surface>
    </ProtectedShell>
  );
}
