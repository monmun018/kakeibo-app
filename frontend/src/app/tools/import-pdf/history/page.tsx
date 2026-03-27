"use client";

import Link from "next/link";
import { useCallback, useEffect, useMemo, useState } from "react";
import { ProtectedShell } from "../../../../components/protected-shell";
import { Breadcrumb } from "../../../../components/breadcrumb";
import { TransactionsSecondaryNav } from "../../../../components/transactions-secondary-nav";
import { importPdfBreadcrumb } from "../../../../lib/route-context";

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

  return (
    <ProtectedShell title="Import History" description="Review previously created import sessions." showRouteBreadcrumb={false}>
      <Breadcrumb items={importPdfBreadcrumb("history")} />
      <TransactionsSecondaryNav />

      {error && <div className="mb-4 rounded-lg border border-rose-200 bg-rose-50 px-4 py-3 text-sm text-rose-700">{error}</div>}

      <div className="overflow-hidden rounded-xl border border-slate-200 bg-white shadow-sm">
        <table className="min-w-full divide-y divide-slate-200 text-sm">
          <thead className="bg-slate-50">
            <tr>
              <th className="px-4 py-3 text-left font-semibold text-slate-600">Title</th>
              <th className="px-4 py-3 text-right font-semibold text-slate-600">Rows</th>
              <th className="px-4 py-3 text-right font-semibold text-slate-600">Warnings</th>
              <th className="px-4 py-3 text-right font-semibold text-slate-600">Created At</th>
              <th className="px-4 py-3"></th>
            </tr>
          </thead>
          <tbody className="divide-y divide-slate-200">
            {loading && (
              <tr>
                <td colSpan={5} className="px-4 py-6 text-center text-slate-500">
                  Loading history…
                </td>
              </tr>
            )}
            {!loading && items.length === 0 && (
              <tr>
                <td colSpan={5} className="px-4 py-6 text-center text-slate-500">
                  No import history yet.
                </td>
              </tr>
            )}
            {!loading &&
              items.map((item) => (
                <tr key={item.id}>
                  <td className="px-4 py-3 text-slate-900">{item.title || "Untitled Import"}</td>
                  <td className="px-4 py-3 text-right">{item.parsedRows}</td>
                  <td className="px-4 py-3 text-right">{item.warningsCount}</td>
                  <td className="px-4 py-3 text-right text-slate-600">{new Date(item.createdAt).toLocaleString()}</td>
                  <td className="px-4 py-3 text-right">
                    <Link
                      href={`/tools/import-pdf/history/${item.id}`}
                      className="rounded-lg border border-slate-200 px-3 py-1.5 text-sm font-semibold text-slate-700 hover:bg-slate-50"
                    >
                      Detail
                    </Link>
                  </td>
                </tr>
              ))}
          </tbody>
        </table>
      </div>

      <div className="mt-3 flex items-center justify-end gap-2 text-xs text-slate-600">
        <button
          onClick={() => setPage((p) => Math.max(0, p - 1))}
          disabled={page === 0 || loading}
          className="rounded-lg border border-slate-200 px-3 py-1.5 text-sm font-semibold text-slate-700 hover:bg-slate-50 disabled:cursor-not-allowed disabled:opacity-60"
        >
          Prev
        </button>
        <span>
          Page {page + 1} / {maxPage + 1}
        </span>
        <button
          onClick={() => setPage((p) => Math.min(maxPage, p + 1))}
          disabled={page >= maxPage || loading}
          className="rounded-lg border border-slate-200 px-3 py-1.5 text-sm font-semibold text-slate-700 hover:bg-slate-50 disabled:cursor-not-allowed disabled:opacity-60"
        >
          Next
        </button>
      </div>
    </ProtectedShell>
  );
}
