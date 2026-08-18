"use client";

import { Breadcrumb } from "../../../../components/breadcrumb";
import { ProtectedShell } from "../../../../components/protected-shell";
import { ExportScreen } from "../../../../features/export";

export default function ExportPage() {
  return (
    <ProtectedShell title="Export dữ liệu" showRouteBreadcrumb={false} hideContentHeader>
      <Breadcrumb
        items={[
          { label: "Công cụ", href: "/tools" },
          { label: "Export dữ liệu" },
        ]}
      />
      <div className="mt-4">
        <ExportScreen />
      </div>
    </ProtectedShell>
  );
}
