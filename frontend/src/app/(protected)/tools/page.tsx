"use client";

import Link from "next/link";
import { FileStack, ScanSearch } from "lucide-react";
import { ProtectedShell } from "../../../components/protected-shell";
import { useI18n } from "../../../components/i18n-provider";
import { PageHeader } from "../../../components/ui/page-header";
import { Surface } from "../../../components/ui/surface";
import { Button } from "../../../components/button";

function ToolCard({
  title,
  description,
  href,
  icon,
  primaryLabel,
  secondaryHref,
  secondaryLabel,
}: {
  title: string;
  description: string;
  href: string;
  icon: React.ReactNode;
  primaryLabel: string;
  secondaryHref?: string;
  secondaryLabel?: string;
}) {
  return (
    <Surface variant="interactive" padding="lg" className="flex flex-col gap-5">
      <div className="flex items-start justify-between gap-4">
        <div className="min-w-0">
          <p className="eyebrow-label">Tool</p>
          <h2 className="headline-md mt-2 text-[var(--color-text-strong)]">{title}</h2>
          <p className="body-md mt-2 text-[var(--color-text-muted)]">{description}</p>
        </div>
        <div className="inline-flex h-12 w-12 items-center justify-center rounded-[16px] border border-[var(--color-border-default)] bg-[var(--color-surface-muted)] text-[var(--color-primary-800)]">
          {icon}
        </div>
      </div>

      <div className="flex flex-wrap items-center gap-2">
        <Link href={href} className="inline-flex">
          <Button variant="primary" size="md">
            {primaryLabel}
          </Button>
        </Link>
        {secondaryHref && secondaryLabel ? (
          <Link href={secondaryHref} className="inline-flex">
            <Button variant="secondary" size="md">
              {secondaryLabel}
            </Button>
          </Link>
        ) : null}
      </div>
    </Surface>
  );
}

export default function ToolsLandingPage() {
  const { t } = useI18n();

  return (
    <ProtectedShell title={t("navGroups.tools")} hideContentHeader>
      <PageHeader
        eyebrow={t("shell.workspace")}
        title={t("navGroups.tools")}
        description="Import statements, run OCR workflows, and manage special utilities without leaving your cockpit."
      />

      <div className="grid gap-4 lg:grid-cols-2">
        <ToolCard
          title={t("nav.importPdf")}
          description="Start a statement import flow, preview parsed rows, and review your import history."
          href="/tools/import-pdf"
          icon={<FileStack className="h-5 w-5" aria-hidden="true" />}
          primaryLabel="Open Import PDF"
          secondaryHref="/tools/import-pdf/history"
          secondaryLabel="View history"
        />
        <ToolCard
          title={t("nav.receiptOcr")}
          description="Upload receipts and walk through a review-first OCR workflow. Sessions update automatically in the inbox."
          href="/tools/receipt-ocr"
          icon={<ScanSearch className="h-5 w-5" aria-hidden="true" />}
          primaryLabel="Open Receipt OCR"
        />
      </div>
    </ProtectedShell>
  );
}

