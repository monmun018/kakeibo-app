"use client";

import Link from "next/link";
import { useCallback, useEffect, useMemo, useState } from "react";
import { FileStack, ShieldAlert, TriangleAlert } from "lucide-react";
import { ProtectedShell } from "../../../../components/protected-shell";
import { Breadcrumb } from "../../../../components/breadcrumb";
import { TransactionsSecondaryNav } from "../../../../components/transactions-secondary-nav";
import { importPdfBreadcrumb } from "../../../../lib/route-context";
import { Button } from "../../../../components/button";
import { PageHeader } from "../../../../components/ui/page-header";
import { EmptyState, ErrorState, LoadingState } from "../../../../components/ui/empty-state";
import { Surface } from "../../../../components/ui/surface";
import { Badge } from "../../../../components/ui/badge";
import { isUiDemoMode } from "../../../../lib/ui-demo-mode";
import { demoImportSessions } from "../../../../lib/ui-demo-data";

type ImportHistoryItem = {
  id: string;
  parserVersion: string;
  profile?: string;
  accountId?: string;
  title?: string;
  currency?: string;
  parsedRows: number;
  warningsCount: number;
  createdAt: string;
  expiresAt: string;
};

type ImportHistoryPageResponse = {
  items: ImportHistoryItem[];
  page: number;
  size: number;
  total: number;
};

type ApiError = { error?: { code?: string; message?: string }; code?: string; message?: string };

const DEFAULT_API_BASE_URL = process.env.NEXT_PUBLIC_API_BASE_URL ?? "/api";
const API_BASE_URL = DEFAULT_API_BASE_URL.trim().replace(/\/+$/, "");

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

function shortId(value: string) {
  if (!value) return "—";
  return value.length > 10 ? `${value.slice(0, 8)}…${value.slice(-2)}` : value;
}

function formatDateTime(value: string) {
  const d = new Date(value);
  if (Number.isNaN(d.getTime())) return value;
  return d.toLocaleString();
}

export default function ImportPdfHistoryPage() {
  const [items, setItems] = useState<ImportHistoryItem[]>([]);
  const [page, setPage] = useState(0);
  const [size] = useState(20);
  const [total, setTotal] = useState(0);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const token = useMemo(() => (typeof window !== "undefined" ? localStorage.getItem("accessToken") || "" : ""), []);

  const request = useCallback(
    async <T,>(path: string): Promise<T> => {
      const res = await fetch(`${API_BASE_URL}${path}`, {
        headers: {
          "Content-Type": "application/json",
          ...(token ? { Authorization: `Bearer ${token}` } : {}),
        },
      });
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

  const loadHistory = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const response = await request<ImportHistoryPageResponse>(`/transactions/import/pdf/history?page=${page}&size=${size}`);
      setItems(response.items || []);
      setTotal(response.total || 0);
    } catch (err: any) {
      setError(err?.message || "Failed to load import history.");
    } finally {
      setLoading(false);
    }
  }, [page, request, size]);

  useEffect(() => {
    loadHistory();
  }, [loadHistory]);

  const maxPage = Math.max(0, Math.ceil(total / size) - 1);

  if (isUiDemoMode()) {
    const demoItems: ImportHistoryItem[] = demoImportSessions.map((session) => ({
      id: session.id,
      parserVersion: session.parserVersion,
      profile: session.profile,
      title: session.title,
      currency: session.currency,
      parsedRows: session.parsedRows,
      warningsCount: session.warningsCount,
      createdAt: session.createdAt,
      expiresAt: new Date(Date.now() + 7 * 24 * 60 * 60 * 1000).toISOString(),
    }));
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
        <Breadcrumb items={importPdfBreadcrumb("history")} />
        <TransactionsSecondaryNav />

        <div className="grid gap-3">
          {demoItems.map((item) => {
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
                    <p className="title-sm text-[var(--color-text-strong)]">{item.title || "Untitled import"}</p>
                    <Badge tone="neutral" className="normal-case">
                      v{item.parserVersion}
                    </Badge>
                    <Badge tone={warningsTone} className="normal-case">
                      {item.warningsCount > 0 ? `${item.warningsCount} warnings` : "No warnings"}
                    </Badge>
                  </div>
                  <p className="body-sm mt-1 text-[var(--color-text-muted)]">
                    Session <span className="font-mono">{shortId(item.id)}</span> · {formatDateTime(item.createdAt)}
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
      </ProtectedShell>
    );
  }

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
      <Breadcrumb items={importPdfBreadcrumb("history")} />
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
                    <p className="title-sm text-[var(--color-text-strong)]">{item.title || "Untitled import"}</p>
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
                    Session <span className="font-mono">{shortId(item.id)}</span> · {formatDateTime(item.createdAt)}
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
