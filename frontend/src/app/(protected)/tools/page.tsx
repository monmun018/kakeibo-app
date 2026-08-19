"use client";

import Link from "next/link";
import { Database, FileStack, Mail, ScanSearch } from "lucide-react";
import { ProtectedShell } from "../../../components/protected-shell";
import { useI18n } from "../../../components/i18n-provider";
import { CompactHeader } from "../../../components/ui/compact-header";
import { Surface } from "../../../components/ui/surface";

function EntryCard({
  title,
  description,
  href,
  label,
  icon,
  secondary,
}: {
  title: string;
  description: string;
  href: string;
  label: string;
  icon: React.ReactNode;
  secondary?: { href: string; label: string };
}) {
  return (
    <Surface variant="interactive" padding="lg" className="flex flex-col justify-between gap-5">
      <div className="flex items-start justify-between gap-4">
        <div>
          <h2 className="text-lg font-bold text-[var(--color-text-strong)]">{title}</h2>
          <p className="mt-1.5 text-sm text-[var(--color-text-muted)]">{description}</p>
        </div>
        <span className="inline-flex h-11 w-11 shrink-0 items-center justify-center rounded-[14px] border border-[var(--color-border-default)] bg-[var(--color-surface-muted)] text-[var(--color-primary-800)]">
          {icon}
        </span>
      </div>

      <div className="flex flex-wrap items-center gap-2">
        <Link
          href={href}
          className="inline-flex h-9 items-center rounded-[12px] bg-[linear-gradient(135deg,var(--color-primary-800)_0%,var(--color-primary-500)_100%)] px-3.5 text-sm font-semibold text-white shadow-[var(--shadow-button-primary)] transition hover:brightness-95"
        >
          {label}
        </Link>
        {secondary ? (
          <Link
            href={secondary.href}
            className="inline-flex h-9 items-center rounded-[12px] border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-3.5 text-sm font-semibold text-[var(--color-text-strong)] shadow-[var(--shadow-button-secondary)] transition hover:bg-[var(--color-surface-muted)]"
          >
            {secondary.label}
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
      <div className="mx-auto w-full max-w-7xl space-y-4">
        <CompactHeader title={t("toolsPage.title")} />

        <div className="grid gap-4 sm:grid-cols-2">
          <EntryCard
            title={t("nav.importStatement")}
            description={t("toolsPage.importDescription")}
            href="/tools/import-pdf/start"
            label={t("toolsPage.startImport")}
            secondary={{ href: "/tools/import-pdf/history", label: t("toolsPage.importHistory") }}
            icon={<FileStack className="h-5 w-5" aria-hidden="true" />}
          />
          <EntryCard
            title={t("nav.scanReceipt")}
            description={t("toolsPage.scanDescription")}
            href="/tools/receipt-ocr"
            label={t("toolsPage.openScanner")}
            icon={<ScanSearch className="h-5 w-5" aria-hidden="true" />}
          />
          <EntryCard
            title={t("mailImport.title")}
            description={t("mailImport.description")}
            href="/tools/mail-import"
            label={t("mailImport.onboarding.startRun")}
            secondary={{ href: "/tools/mail-import/history", label: t("shell.history") }}
            icon={<Mail className="h-5 w-5" aria-hidden="true" />}
          />
          <EntryCard
            title="Import CSV"
            description="Nhập dữ liệu giao dịch từ file sao kê CSV/TXT với cơ chế ghép cột và tách báo cáo lỗi tự động."
            href="/tools/import-csv"
            label="Import CSV"
            icon={<FileStack className="h-5 w-5" aria-hidden="true" />}
          />
          <EntryCard
            title="Export dữ liệu"
            description="Xuất dữ liệu giao dịch dưới định dạng CSV hoặc Excel (XLSX) theo bộ lọc."
            href="/tools/export"
            label="Xuất dữ liệu"
            icon={<FileStack className="h-5 w-5" aria-hidden="true" />}
          />
          <EntryCard
            title="Sao lưu & Phục hồi"
            description="Đóng gói toàn bộ tài khoản, danh mục, giao dịch và ngân sách thành file JSON ZIP, hoặc khôi phục dữ liệu."
            href="/tools/backup"
            label="Sao lưu & Phục hồi"
            icon={<Database className="h-5 w-5" aria-hidden="true" />}
          />
        </div>
      </div>
    </ProtectedShell>
  );
}
