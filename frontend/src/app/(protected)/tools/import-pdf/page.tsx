"use client";

import Link from "next/link";
import { FileCheck2, History } from "lucide-react";
import { Breadcrumb } from "../../../../components/breadcrumb";
import { useI18n } from "../../../../components/i18n-provider";
import { ProtectedShell } from "../../../../components/protected-shell";
import { TransactionsSecondaryNav } from "../../../../components/transactions-secondary-nav";
import { PageHeader } from "../../../../components/ui/page-header";
import { Surface } from "../../../../components/ui/surface";
import { importPdfBreadcrumb } from "../../../../lib/route-context";

export default function ImportPdfPage() {
  const { t } = useI18n();
  return <ProtectedShell title={t("nav.importStatement")} showRouteBreadcrumb={false} hideContentHeader><Breadcrumb items={importPdfBreadcrumb("overview")} /><TransactionsSecondaryNav /><PageHeader eyebrow={t("navGroups.tools")} title={t("nav.importStatement")} description={t("toolsPage.importOverviewDescription")} /><div className="grid gap-4 sm:grid-cols-2"><Surface padding="lg"><FileCheck2 className="h-6 w-6 text-[var(--color-primary-800)]" aria-hidden="true" /><h2 className="headline-sm mt-4 text-[var(--color-text-strong)]">{t("toolsPage.startImport")}</h2><p className="body-md mt-2 text-[var(--color-text-muted)]">{t("toolsPage.importDescription")}</p><Link href="/tools/import-pdf/start" className="label-lg mt-5 inline-flex h-10 items-center rounded-[14px] bg-[var(--color-primary-700)] px-4 text-white">{t("toolsPage.startImport")}</Link></Surface><Surface padding="lg"><History className="h-6 w-6 text-[var(--color-primary-800)]" aria-hidden="true" /><h2 className="headline-sm mt-4 text-[var(--color-text-strong)]">{t("toolsPage.importHistory")}</h2><p className="body-md mt-2 text-[var(--color-text-muted)]">{t("toolsPage.historyDescription")}</p><Link href="/tools/import-pdf/history" className="label-lg mt-5 inline-flex h-10 items-center rounded-[14px] border border-[var(--color-border-default)] px-4 text-[var(--color-text-strong)]">{t("toolsPage.importHistory")}</Link></Surface></div></ProtectedShell>;
}
