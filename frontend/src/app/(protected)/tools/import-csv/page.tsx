import { Breadcrumb } from "../../../../components/breadcrumb";
import { CsvImportFlow } from "../../../../features/import-csv";

export const metadata = {
  title: "Import CSV | Kakeibo",
};

export default function ImportCsvPage() {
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
