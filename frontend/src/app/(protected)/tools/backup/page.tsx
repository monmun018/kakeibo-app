"use client";

import { DatabaseBackup, Wrench } from "lucide-react";
import { Breadcrumb } from "../../../../components/breadcrumb";
import { usePageHeader } from "../../../../hooks/use-page-header";
import { BackupScreen } from "../../../../features/backup";

export default function BackupPage() {
  usePageHeader({
    title: "Sao lưu & Phục hồi",
  });

  return (
    <div className="space-y-4">
      <Breadcrumb
        items={[
          { label: "Công cụ", href: "/tools", icon: Wrench },
          { label: "Sao lưu & Phục hồi", icon: DatabaseBackup },
        ]}
      />
      <BackupScreen />
    </div>
  );
}
