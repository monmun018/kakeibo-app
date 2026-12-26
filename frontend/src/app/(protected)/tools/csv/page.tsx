"use client";

import { FileSpreadsheet, List } from "lucide-react";
import { Breadcrumb } from "../../../../components/breadcrumb";
import { useOptionalI18n } from "../../../../components/i18n-provider";
import { usePageHeader } from "../../../../hooks/use-page-header";
import { CsvImportFlow } from "../../../../features/import-csv";

export default function CsvPage() {
  const { t } = useOptionalI18n();

  usePageHeader({
    title: t("csvImport.title"),
  });

  return (
    <div className="space-y-6">
      <Breadcrumb
        items={[
          { label: t("nav.transactions"), href: "/transactions", icon: List },
          { label: t("csvImport.title"), icon: FileSpreadsheet },
        ]}
      />
      <CsvImportFlow />
    </div>
  );
}
