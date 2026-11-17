"use client";

import { MailImportHistoryScreen } from "../../../../../features/mail-import";
import { useI18n } from "../../../../../components/i18n-provider";
import { usePageHeader } from "../../../../../hooks/use-page-header";

export default function MailImportHistoryPage() {
  const { t } = useI18n();
  usePageHeader({ title: t("mailImport.history.title") }, [t]);
  return <MailImportHistoryScreen />;
}
