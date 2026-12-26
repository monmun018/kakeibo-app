"use client";

import { useCallback, useState } from "react";
import { IntakeSourceTabs } from "../../../../components/intake-source-tabs";
import { useI18n } from "../../../../components/i18n-provider";
import { SegmentedTabs } from "../../../../components/ui/segmented-tabs";
import { usePageHeader } from "../../../../hooks/use-page-header";
import {
  MailCandidateQueue,
  MailImportHistoryScreen,
  MailImportOnboarding,
} from "../../../../features/mail-import";

export default function MailImportPage() {
  const { t } = useI18n();
  const [activeTab, setActiveTab] = useState<"review" | "history">("review");
  const [queueReloadVersion, setQueueReloadVersion] = useState(0);

  usePageHeader(
    {
      title: t("nav.intake"),
    },
    [t],
  );

  const handleRunComplete = useCallback(() => {
    setQueueReloadVersion((current) => current + 1);
  }, []);

  return (
    <div className="mx-auto w-full max-w-7xl min-w-0 space-y-4">
      <IntakeSourceTabs active="email" />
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
