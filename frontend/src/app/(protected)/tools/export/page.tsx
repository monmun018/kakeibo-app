"use client";

import { Download, List } from "lucide-react";
import { Breadcrumb } from "../../../../components/breadcrumb";
import { useI18n } from "../../../../components/i18n-provider";
import { usePageHeader } from "../../../../hooks/use-page-header";
import { ExportScreen } from "../../../../features/export";

export default function ExportPage() {
  const { t } = useI18n();

  usePageHeader(
    {
      title: t("exportPage.title"),
    },
    [t],
  );

  return (
    <div className="space-y-4">
      <Breadcrumb
        items={[
          { label: t("nav.transactions"), href: "/transactions", icon: List },
          { label: t("exportPage.title"), icon: Download },
        ]}
      />
      <div className="mt-4">
        <ExportScreen />
      </div>
    </div>
  );
}
