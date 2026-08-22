"use client";

import { Mail, Wrench } from "lucide-react";
import { Breadcrumb } from "../../../../components/breadcrumb";
import { ProtectedShell } from "../../../../components/protected-shell";
import { PageHeader } from "../../../../components/ui/page-header";
import { useI18n } from "../../../../components/i18n-provider";
import { MailImportOnboarding } from "../../../../features/mail-import/MailImportOnboarding";
import { MailCandidateQueue } from "../../../../features/mail-import/MailCandidateQueue";
export default function MailImportPage() {
  const { t } = useI18n();
  return (
    <ProtectedShell title={t("mailImport.title")} hideContentHeader>
      <PageHeader
        eyebrow={t("navGroups.tools")}
        title={t("mailImport.title")}
        description={t("mailImport.description")}
      />
      <Breadcrumb
        items={[
          { label: t("navGroups.tools"), href: "/tools", icon: Wrench },
          { label: t("mailImport.title"), icon: Mail },
        ]}
      />
      <div className="space-y-6">
        <MailImportOnboarding />
        <MailCandidateQueue />
      </div>
    </ProtectedShell>
  );
}
