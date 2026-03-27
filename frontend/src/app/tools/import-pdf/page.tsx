"use client";

import Link from "next/link";
import { ProtectedShell } from "../../../components/protected-shell";
import { Breadcrumb } from "../../../components/breadcrumb";
import { TransactionsSecondaryNav } from "../../../components/transactions-secondary-nav";
import { importPdfBreadcrumb } from "../../../lib/route-context";

export default function ImportPdfPage() {
  return (
    <ProtectedShell
      title="Import PDF"
      description="Import transaction rows from PDF with preview and commit."
      showRouteBreadcrumb={false}
      actions={
        <div className="flex flex-wrap items-center gap-2">
          <Link
            href="/tools/import-pdf/start"
            className="inline-flex items-center justify-center rounded-xl bg-blue-600 px-4 py-2 text-sm font-semibold text-white shadow-sm transition hover:bg-blue-700"
          >
            Start Import
          </Link>
          <Link
            href="/tools/import-pdf/history"
            className="inline-flex items-center justify-center rounded-xl border border-slate-200 px-4 py-2 text-sm font-semibold text-slate-700 shadow-sm transition hover:bg-slate-50"
          >
            View History
          </Link>
        </div>
      }
    >
      <Breadcrumb items={importPdfBreadcrumb("overview")} />
      <TransactionsSecondaryNav />

      <div className="rounded-xl border border-slate-200 bg-white p-6 shadow-sm">
        <h2 className="text-lg font-semibold text-slate-900">Import workflow</h2>
        <ol className="mt-3 list-decimal space-y-2 pl-5 text-sm text-slate-700">
          <li>Upload PDF and preview parsed rows.</li>
          <li>Review warnings and row selection.</li>
          <li>Commit selected rows to ledger transactions.</li>
        </ol>
      </div>
    </ProtectedShell>
  );
}
