"use client";

import Link from "next/link";
import { useParams } from "next/navigation";
import { useCallback, useEffect, useMemo, useState } from "react";
import { ProtectedShell } from "../../../../../components/protected-shell";
import { Breadcrumb } from "../../../../../components/breadcrumb";
import { TransactionsSecondaryNav } from "../../../../../components/transactions-secondary-nav";
import { importPdfBreadcrumb } from "../../../../../lib/route-context";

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

  return (
    <ProtectedShell
      title="Import Detail"
      description="Detail for a PDF import session."
      showRouteBreadcrumb={false}
      actions={
        <Link
          href="/tools/import-pdf/history"
          className="inline-flex items-center justify-center rounded-xl border border-slate-200 px-4 py-2 text-sm font-semibold text-slate-700 shadow-sm transition hover:bg-slate-50"
        >
          Back to History
        </Link>
      }
    >
      <Breadcrumb items={importPdfBreadcrumb("detail")} />
      <TransactionsSecondaryNav />

      {loading && <div className="rounded-xl border border-slate-200 bg-white p-4 text-sm text-slate-700">Loading detail…</div>}
      {error && <div className="rounded-xl border border-rose-200 bg-rose-50 p-4 text-sm text-rose-700">{error}</div>}

      {detail && !loading && !error && (
        <div className="space-y-4">
          <div className="rounded-xl border border-slate-200 bg-white p-6 shadow-sm">
            <h2 className="text-lg font-semibold text-slate-900">Session metadata</h2>
            <dl className="mt-3 grid gap-2 text-sm text-slate-700 md:grid-cols-2">
              <div>
                <dt className="text-slate-500">Session ID</dt>
                <dd className="font-mono text-xs">{detail.id}</dd>
              </div>
              <div>
                <dt className="text-slate-500">Parser Version</dt>
                <dd>{detail.parserVersion}</dd>
              </div>
              <div>
                <dt className="text-slate-500">Profile</dt>
                <dd>{detail.profile || "—"}</dd>
              </div>
              <div>
                <dt className="text-slate-500">Account ID</dt>
                <dd className="font-mono text-xs">{detail.accountId || "—"}</dd>
              </div>
              <div>
                <dt className="text-slate-500">Created At</dt>
                <dd>{new Date(detail.createdAt).toLocaleString()}</dd>
              </div>
              <div>
                <dt className="text-slate-500">Expires At</dt>
                <dd>{new Date(detail.expiresAt).toLocaleString()}</dd>
              </div>
            </dl>
          </div>

          <div className="rounded-xl border border-slate-200 bg-white p-6 shadow-sm">
            <h2 className="text-lg font-semibold text-slate-900">Preview payload</h2>
            <pre className="mt-3 overflow-x-auto rounded-lg bg-slate-900 p-4 text-xs text-slate-100">
              {JSON.stringify(detail.preview, null, 2)}
            </pre>
          </div>
        </div>
      )}
    </ProtectedShell>
  );
}
