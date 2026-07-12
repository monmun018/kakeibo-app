import { redirect } from "next/navigation";

export default function LegacyTransactionImportStartPage() {
  redirect("/tools/import-pdf/start");
}
