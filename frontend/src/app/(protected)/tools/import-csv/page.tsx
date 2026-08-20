"use client";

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
          { label: "Công cụ", href: "/tools" },
          { label: "Import CSV" },
        ]}
      />
      <CsvImportFlow />
    </div>
  );
}
