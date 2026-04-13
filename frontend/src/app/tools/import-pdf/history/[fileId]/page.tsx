"use client";

import Link from "next/link";
import { useParams } from "next/navigation";
import { useCallback, useEffect, useMemo, useState } from "react";
import { FileStack } from "lucide-react";
import { ProtectedShell } from "../../../../../components/protected-shell";
import { Breadcrumb } from "../../../../../components/breadcrumb";
import { TransactionsSecondaryNav } from "../../../../../components/transactions-secondary-nav";
import { importPdfBreadcrumb } from "../../../../../lib/route-context";
import { Button } from "../../../../../components/button";
import { PageHeader } from "../../../../../components/ui/page-header";
import { ErrorState, LoadingState } from "../../../../../components/ui/empty-state";
import { Surface } from "../../../../../components/ui/surface";
import { isUiDemoMode } from "../../../../../lib/ui-demo-mode";
import { demoImportSessions } from "../../../../../lib/ui-demo-data";

type ImportHistoryDetailResponse = {
  id: string;
  parserVersion: string;
  profile?: string;
  accountId?: string;
  createdAt: string;
  expiresAt: string;
  preview: unknown;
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

export default function ImportPdfHistoryDetailPage() {
  const params = useParams<{ fileId: string }>();
  const fileId = typeof params?.fileId === "string" ? params.fileId : "";
  const [detail, setDetail] = useState<ImportHistoryDetailResponse | null>(null);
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

  useEffect(() => {
    if (!fileId) return;
    if (isUiDemoMode()) return;
    const load = async () => {
      setLoading(true);
      setError(null);
      try {
        const response = await request<ImportHistoryDetailResponse>(`/transactions/import/pdf/history/${fileId}`);
        setDetail(response);
      } catch (err: any) {
        setError(err?.message || "Failed to load history detail.");
      } finally {
        setLoading(false);
      }
    };
    load();
  }, [fileId, request]);

  if (isUiDemoMode()) {
    const matched = demoImportSessions.find((s) => s.id === fileId) ?? demoImportSessions[0];
    const preview = {
      previewId: matched.id,
      parserVersion: matched.parserVersion,
      stats: { parsedRows: matched.parsedRows, warningsCount: matched.warningsCount },
      metadata: { title: matched.title, profile: matched.profile, currency: matched.currency },
      items: [{ txnDate: "2026-04-13", description: "Sample row", amountSigned: -65000, currency: matched.currency ?? "VND" }],
      warnings: matched.warningsCount ? [{ code: "DEMO_WARN", message: "This is a demo warning", rowIndex: 0 }] : [],
    };
    return (
      <ProtectedShell title="Import Detail" showRouteBreadcrumb={false} hideContentHeader>
        <PageHeader
          eyebrow="Tools"
          title="Import detail"
          description="Inspect a specific import session: metadata, parser version, expiry window, and the stored preview payload."
          actions={
            <Link href="/tools/import-pdf/start" className="inline-flex">
              <Button variant="primary">Start new import</Button>
            </Link>
          }
        />
        <Breadcrumb items={importPdfBreadcrumb("detail")} />
        <TransactionsSecondaryNav />

        <Surface padding="lg">
          <div className="flex flex-wrap items-start justify-between gap-4">
            <div>
              <p className="eyebrow-label">Import session</p>
              <h2 className="headline-md mt-2 text-[var(--color-text-strong)]">Session metadata</h2>
              <p className="body-md mt-2 text-[var(--color-text-muted)]">Demo mode: this detail is mocked.</p>
            </div>
          </div>
          <dl className="mt-5 grid gap-4 text-sm md:grid-cols-2">
            <div>
              <dt className="eyebrow-label">Session ID</dt>
              <dd className="mt-1 font-mono text-xs text-[var(--color-text-strong)]">{matched.id}</dd>
            </div>
            <div>
              <dt className="eyebrow-label">Parser Version</dt>
              <dd className="mt-1 title-sm text-[var(--color-text-strong)]">{matched.parserVersion}</dd>
            </div>
            <div>
              <dt className="eyebrow-label">Profile</dt>
              <dd className="mt-1 body-md text-[var(--color-text-base)]">{matched.profile ?? "—"}</dd>
            </div>
            <div>
              <dt className="eyebrow-label">Created At</dt>
              <dd className="mt-1 body-md text-[var(--color-text-base)]">{new Date(matched.createdAt).toLocaleString()}</dd>
            </div>
          </dl>
        </Surface>

        <Surface padding="lg" className="mt-4">
          <div className="flex flex-col gap-2 md:flex-row md:items-end md:justify-between">
            <div>
              <p className="eyebrow-label">Payload</p>
              <h2 className="headline-md mt-2 text-[var(--color-text-strong)]">Preview payload</h2>
              <p className="body-md mt-2 text-[var(--color-text-muted)]">Raw JSON snapshot for UI review.</p>
            </div>
            <Button type="button" variant="secondary" onClick={() => void navigator.clipboard?.writeText(JSON.stringify(preview, null, 2))}>
              Copy JSON
            </Button>
          </div>
          <pre className="mt-4 overflow-x-auto rounded-[16px] border border-[var(--color-border-default)] bg-[var(--color-neutral-950)] p-4 text-xs text-slate-100">
            {JSON.stringify(preview, null, 2)}
          </pre>
        </Surface>
      </ProtectedShell>
    );
  }

  return (
    <ProtectedShell
      title="Import Detail"
      showRouteBreadcrumb={false}
      hideContentHeader
      actions={
        <Link href="/tools/import-pdf/history" className="inline-flex">
          <Button variant="secondary">Back to history</Button>
        </Link>
      }
    >
      <PageHeader
        eyebrow="Tools"
        title="Import detail"
        description="Inspect a specific import session: metadata, parser version, expiry window, and the stored preview payload."
        actions={
          <Link href="/tools/import-pdf/start" className="inline-flex">
            <Button variant="primary">Start new import</Button>
          </Link>
        }
      />
      <Breadcrumb items={importPdfBreadcrumb("detail")} />
      <TransactionsSecondaryNav />

      {loading ? <LoadingState label="Loading import detail…" /> : null}
      {error ? (
        <ErrorState
          title="Could not load import detail"
          description={error}
          action={
            <Link href="/tools/import-pdf/history" className="inline-flex">
              <Button variant="secondary">Back to history</Button>
            </Link>
          }
        />
      ) : null}

      {detail && !loading && !error && (
        <div className="space-y-4">
          <Surface padding="lg">
            <div className="flex flex-wrap items-start justify-between gap-4">
              <div>
                <p className="eyebrow-label">Import session</p>
                <h2 className="headline-md mt-2 text-[var(--color-text-strong)]">Session metadata</h2>
                <p className="body-md mt-2 text-[var(--color-text-muted)]">
                  Session IDs and account IDs are shown as-is so you can reconcile with server logs when needed.
                </p>
              </div>
              <div className="inline-flex h-12 w-12 items-center justify-center rounded-[16px] border border-[var(--color-border-default)] bg-[var(--color-surface-muted)] text-[var(--color-primary-800)]">
                <FileStack className="h-5 w-5" aria-hidden="true" />
              </div>
            </div>

            <dl className="mt-5 grid gap-4 text-sm md:grid-cols-2">
              <div>
                <dt className="eyebrow-label">Session ID</dt>
                <dd className="mt-1 font-mono text-xs text-[var(--color-text-strong)]">{detail.id}</dd>
              </div>
              <div>
                <dt className="eyebrow-label">Parser Version</dt>
                <dd className="mt-1 title-sm text-[var(--color-text-strong)]">{detail.parserVersion}</dd>
              </div>
              <div>
                <dt className="eyebrow-label">Profile</dt>
                <dd className="mt-1 body-md text-[var(--color-text-base)]">{detail.profile || "—"}</dd>
              </div>
              <div>
                <dt className="eyebrow-label">Account ID</dt>
                <dd className="mt-1 font-mono text-xs text-[var(--color-text-strong)]">{detail.accountId || "—"}</dd>
              </div>
              <div>
                <dt className="eyebrow-label">Created At</dt>
                <dd className="mt-1 body-md text-[var(--color-text-base)]">{new Date(detail.createdAt).toLocaleString()}</dd>
              </div>
              <div>
                <dt className="eyebrow-label">Expires At</dt>
                <dd className="mt-1 body-md text-[var(--color-text-base)]">{new Date(detail.expiresAt).toLocaleString()}</dd>
              </div>
            </dl>
          </Surface>

          <Surface padding="lg">
            <div className="flex flex-col gap-2 md:flex-row md:items-end md:justify-between">
              <div>
                <p className="eyebrow-label">Payload</p>
                <h2 className="headline-md mt-2 text-[var(--color-text-strong)]">Preview payload</h2>
                <p className="body-md mt-2 text-[var(--color-text-muted)]">
                  This is the raw preview snapshot returned by the server for this session.
                </p>
              </div>
              <Button
                type="button"
                variant="secondary"
                onClick={() => {
                  if (typeof navigator !== "undefined" && navigator.clipboard) {
                    void navigator.clipboard.writeText(JSON.stringify(detail.preview ?? null, null, 2));
                  }
                }}
              >
                Copy JSON
              </Button>
            </div>
            <pre className="mt-4 overflow-x-auto rounded-[16px] border border-[var(--color-border-default)] bg-[var(--color-neutral-950)] p-4 text-xs text-slate-100">
              {JSON.stringify(detail.preview, null, 2)}
            </pre>
          </Surface>
        </div>
      )}
    </ProtectedShell>
  );
}
