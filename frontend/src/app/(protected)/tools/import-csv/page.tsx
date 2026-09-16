"use client";

import { FileSpreadsheet, Wrench } from "lucide-react";
import { Breadcrumb } from "../../../../components/breadcrumb";
import { usePageHeader } from "../../../../hooks/use-page-header";
import { CsvImportFlow } from "../../../../features/import-csv";

export default function ImportCsvPage() {
  usePageHeader({
    title: "Import CSV",
  });

  return (
    <div className="space-y-6">
      <Breadcrumb
        items={[
          { label: "Công cụ", href: "/tools", icon: Wrench },
          { label: "Import CSV", icon: FileSpreadsheet },
        ]}
      />
      <CsvImportFlow />
    </div>
  );
}
