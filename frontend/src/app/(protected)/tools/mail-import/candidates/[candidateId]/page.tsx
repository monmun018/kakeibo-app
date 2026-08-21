"use client";
import { useParams } from "next/navigation";
import { ProtectedShell } from "../../../../../../components/protected-shell";
import { useI18n } from "../../../../../../components/i18n-provider";
import { MailCandidateDetail } from "../../../../../../features/mail-import/MailCandidateDetail";
export default function MailImportCandidatePage() {
  const params = useParams<{ candidateId: string }>();
  const { t } = useI18n();
  return (
    <ProtectedShell title={t("mailImport.title")} hideContentHeader>
      <MailCandidateDetail candidateId={params.candidateId} />
    </ProtectedShell>
  );
}
