"use client";
import { useParams } from "next/navigation";
import { ProtectedShell } from "../../../../../../components/protected-shell";
import { MailCandidateDetail } from "../../../../../../features/mail-import/MailCandidateDetail";
export default function MailImportCandidatePage() { const params = useParams<{ candidateId: string }>(); return <ProtectedShell title="Mail import" hideContentHeader><MailCandidateDetail candidateId={params.candidateId} /></ProtectedShell>; }
