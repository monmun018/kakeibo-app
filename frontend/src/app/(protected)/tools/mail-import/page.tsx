"use client";

import { Mail, Wrench } from "lucide-react";
import { useCallback, useState } from "react";
import { Breadcrumb } from "../../../../components/breadcrumb";
import { useI18n } from "../../../../components/i18n-provider";
import { SegmentedTabs } from "../../../../components/ui/segmented-tabs";
import { usePageHeader } from "../../../../hooks/use-page-header";
import { MailCandidateQueue } from "../../../../features/mail-import/MailCandidateQueue";
import { MailImportHistoryScreen } from "../../../../features/mail-import/MailImportHistoryScreen";
import { MailImportOnboarding } from "../../../../features/mail-import/MailImportOnboarding";

export default function MailImportPage() {
  const { t } = useI18n();
  const [activeTab, setActiveTab] = useState<"review" | "history">("review");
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

        <div className="space-y-4">
          <SegmentedTabs
            value={activeTab}
            onChange={(val) => setActiveTab(val as "review" | "history")}
            options={[
              { value: "review", label: t("mailImport.review") },
              { value: "history", label: t("mailImport.history.title") },
            ]}
          />

          {activeTab === "review" ? (
            <MailCandidateQueue queueReloadVersion={queueReloadVersion} />
          ) : (
            <MailImportHistoryScreen embedded />
          )}
        </div>
      </div>
    </div>
  );
}
