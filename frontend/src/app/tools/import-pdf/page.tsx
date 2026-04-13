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
      description="Run statement import flows and review the latest file history with the redesigned tool workspace."
      showRouteBreadcrumb={false}
      actions={
        <div className="flex flex-wrap items-center gap-2">
          <Link
            href="/tools/import-pdf/start"
            className="inline-flex items-center justify-center rounded-full bg-[linear-gradient(135deg,var(--color-primary-800)_0%,var(--color-primary-500)_100%)] px-4 py-2.5 text-sm font-semibold text-white shadow-[var(--shadow-button-primary)] transition hover:opacity-95"
          >
            Start Import
          </Link>
          <Link
            href="/tools/import-pdf/history"
            className="inline-flex items-center justify-center rounded-full border border-[var(--color-border-default)] bg-white px-4 py-2.5 text-sm font-semibold text-[var(--color-text-base)] shadow-[var(--shadow-soft)] transition hover:bg-[var(--color-surface-muted)]"
          >
            View History
          </Link>
        </div>
      }
    >
      <Breadcrumb items={importPdfBreadcrumb("overview")} />
      <TransactionsSecondaryNav />

      <div className="app-section-card p-6">
        <h2 className="text-lg font-semibold text-slate-900">Import workflow</h2>
      </div>
    </ProtectedShell>
  );
}
