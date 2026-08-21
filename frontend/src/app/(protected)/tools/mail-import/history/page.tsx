"use client";
import { ProtectedShell } from "../../../../../components/protected-shell";
import { PageHeader } from "../../../../../components/ui/page-header";
import { useI18n } from "../../../../../components/i18n-provider";
import { MailImportRunPanel } from "../../../../../features/mail-import/MailImportRunPanel";
export default function MailImportHistoryPage() {
  const { t } = useI18n();
  return (
    <ProtectedShell title={t("shell.history")} hideContentHeader>
      <PageHeader
        eyebrow={t("mailImport.title")}
        title={t("shell.history")}
        description={t("mailImport.history.empty")}
      />
      <MailImportRunPanel history />
    </ProtectedShell>
  );
}
