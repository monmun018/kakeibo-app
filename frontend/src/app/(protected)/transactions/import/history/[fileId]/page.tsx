import { redirect } from "next/navigation";

export default function LegacyTransactionImportHistoryDetailPage({
  params,
}: {
  params: { fileId: string };
}) {
  const { fileId } = params;
  redirect(`/tools/import-pdf/history/${fileId}`);
}
