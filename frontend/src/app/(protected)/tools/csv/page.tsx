"use client";

import { FileSpreadsheet, Wrench } from "lucide-react";
import { Breadcrumb } from "../../../../components/breadcrumb";
import { usePageHeader } from "../../../../hooks/use-page-header";
import { CsvImportFlow } from "../../../../features/import-csv";

export default function CsvPage() {
  usePageHeader({
    title: "CSV",
  });

  return (
    <div className="space-y-6">
      <Breadcrumb
        items={[
          { label: "Công cụ", href: "/tools", icon: Wrench },
          { label: "CSV", icon: FileSpreadsheet },
        ]}
      />
      <CsvImportFlow />
    </div>
  );
}
