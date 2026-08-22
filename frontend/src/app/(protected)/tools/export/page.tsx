"use client";

import { Download, Wrench } from "lucide-react";
import { Breadcrumb } from "../../../../components/breadcrumb";
import { usePageHeader } from "../../../../hooks/use-page-header";
import { ExportScreen } from "../../../../features/export";

export default function ExportPage() {
  usePageHeader({
    title: "Export dữ liệu",
  });

  return (
    <div className="space-y-4">
      <Breadcrumb
        items={[
          { label: "Công cụ", href: "/tools", icon: Wrench },
          { label: "Export dữ liệu", icon: Download },
        ]}
      />
      <div className="mt-4">
        <ExportScreen />
      </div>
    </div>
  );
}
