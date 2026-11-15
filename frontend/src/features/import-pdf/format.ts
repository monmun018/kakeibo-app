import type { ImportItem } from "./model";

export function formatPdfImportItemLabel(item: ImportItem): string {
  return item.description || item.rawLine || "Untitled transaction";
}
