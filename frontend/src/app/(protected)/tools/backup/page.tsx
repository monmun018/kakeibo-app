"use client";

import { DatabaseBackup, Settings } from "lucide-react";
import { Breadcrumb } from "../../../../components/breadcrumb";
import { useI18n } from "../../../../components/i18n-provider";
import { usePageHeader } from "../../../../hooks/use-page-header";
import { BackupScreen } from "../../../../features/backup";

export default function BackupPage() {
  const { t } = useI18n();

  usePageHeader(
    {
      title: t("backupPage.title"),
    },
    [t],
  );

  return (
    <div className="space-y-4">
      <Breadcrumb
        items={[
          { label: t("nav.settings"), href: "/settings?section=data", icon: Settings },
          { label: t("backupPage.title"), icon: DatabaseBackup },
        ]}
      />
      <BackupScreen />
    </div>
  );
}
