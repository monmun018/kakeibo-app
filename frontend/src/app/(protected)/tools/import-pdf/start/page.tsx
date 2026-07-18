"use client";

import { ProtectedShell } from "../../../../../components/protected-shell";
import { Breadcrumb } from "../../../../../components/breadcrumb";
import { TransactionsSecondaryNav } from "../../../../../components/transactions-secondary-nav";
import { importPdfBreadcrumb } from "../../../../../lib/route-context";
import { PdfImportFlow } from "../../../../../features/import-pdf/PdfImportFlow";

export default function ImportPdfStartPage() {
  return (
    <ProtectedShell
      title="Import statement"
      description="Upload, review, resolve issues, and confirm before adding transactions."
      showRouteBreadcrumb={false}
    >
      <Breadcrumb items={importPdfBreadcrumb("start")} />
      <TransactionsSecondaryNav />

      <PdfImportFlow />
    </ProtectedShell>
  );
}
