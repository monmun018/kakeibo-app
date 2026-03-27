"use client";

import Link from "next/link";
import { ProtectedShell } from "../../../../components/protected-shell";
import { Breadcrumb } from "../../../../components/breadcrumb";
import { TransactionsSecondaryNav } from "../../../../components/transactions-secondary-nav";
import { importPdfBreadcrumb } from "../../../../lib/route-context";

export default function ImportPdfStartPage() {
  return (
    <ProtectedShell
      title="Start Import"
      description="Begin PDF import and review parsed transaction rows."
      showRouteBreadcrumb={false}
      actions={
        <Link
          href="/transactions?import=1"
          className="inline-flex items-center justify-center rounded-xl bg-blue-600 px-4 py-2 text-sm font-semibold text-white shadow-sm transition hover:bg-blue-700"
        >
          Open Import Flow
        </Link>
      }
    >
      <Breadcrumb items={importPdfBreadcrumb("start")} />
      <TransactionsSecondaryNav />

      <div className="rounded-xl border border-slate-200 bg-white p-6 shadow-sm">
        <h2 className="text-lg font-semibold text-slate-900">Ready to import</h2>
        <p className="mt-2 text-sm text-slate-700">
          Continue to the importer to upload your PDF, review parsed rows, and commit selected transactions to the ledger.
        </p>
      </div>
    </ProtectedShell>
  );
}
