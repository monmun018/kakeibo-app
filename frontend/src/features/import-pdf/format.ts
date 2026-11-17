import type { ImportItem } from "./model";

export function formatPdfImportItemLabel(item: ImportItem, fallback = "Untitled transaction"): string {
  return item.description || item.rawLine || fallback;
}
