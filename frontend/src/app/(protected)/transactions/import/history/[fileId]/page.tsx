import { redirect } from "next/navigation";

export default async function LegacyTransactionImportHistoryDetailPage({
  params,
}: {
  params: Promise<{ fileId: string }>;
}) {
  const { fileId } = await params;
  redirect(`/tools/import-pdf/history/${fileId}`);
}
