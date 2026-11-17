import { describe, expect, it } from "vitest";
import { importPdfBreadcrumb } from "../lib/route-context";

describe("route context breadcrumbs", () => {
  it("uses the labels supplied by the active locale for PDF import", () => {
    const labels = {
      tools: "Tools",
      tool: "Import statement",
      overview: "Overview",
      start: "Start import",
      history: "Import history",
      detail: "File detail",
    };

    expect(importPdfBreadcrumb("history", labels)[1].href).toBeUndefined();
    expect(importPdfBreadcrumb("start", labels)[1].href).toBe("/tools/import-pdf/history");
    expect(importPdfBreadcrumb("detail", labels).map((crumb) => crumb.label)).toEqual([
      "Tools",
      "Import statement",
      "Import history",
      "File detail",
    ]);
  });
});
