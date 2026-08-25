"use client";

import { Mail, Wrench } from "lucide-react";
import { Breadcrumb } from "../../../../components/breadcrumb";
import { useCallback, useState } from "react";
import { useI18n } from "../../../../components/i18n-provider";
import { usePageHeader } from "../../../../hooks/use-page-header";
import { MailCandidateQueue } from "../../../../features/mail-import/MailCandidateQueue";
import { MailImportOnboarding } from "../../../../features/mail-import/MailImportOnboarding";

export default function MailImportPage() {
  const { t } = useI18n();
  const [queueReloadVersion, setQueueReloadVersion] = useState(0);

  usePageHeader(
    {
      title: t("mailImport.title"),
    },
    [t],
  );

  const handleRunComplete = useCallback(() => {
    setQueueReloadVersion((current) => current + 1);
  }, []);

  return (
    <div className="space-y-4">
      <Breadcrumb
        items={[
          { label: t("navGroups.tools"), href: "/tools", icon: Wrench },
          { label: t("mailImport.title"), icon: Mail },
        ]}
      />
      <div className="space-y-6">
        <MailImportOnboarding onRunComplete={handleRunComplete} />
        <MailCandidateQueue queueReloadVersion={queueReloadVersion} />
      </div>
    </div>
  );
}
