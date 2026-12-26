import { describe, expect, it } from "vitest";
import {
  mobileAddItems,
  moreMobileNavItems,
  primaryDesktopNavItems,
  primaryMobileNavItems,
  resolveRouteHeaderTitleKey,
  secondaryDesktopNavItems,
  utilityDesktopNavItems,
} from "../lib/navigation";

describe("navigation information architecture", () => {
  it("groups desktop routes by user task", () => {
    expect(primaryDesktopNavItems.map(({ id }) => id)).toEqual([
      "dashboard",
      "transactions",
      "calendar",
      "budgets",
      "accounts",
    ]);
    expect(secondaryDesktopNavItems.map(({ id }) => id)).toEqual(["intake", "bank-integration"]);
    expect(utilityDesktopNavItems.map(({ id }) => id)).toEqual([]);
  });

  it("exposes the mobile tabs, add actions, and more destinations", () => {
    expect(primaryMobileNavItems.map(({ id }) => id)).toEqual(["dashboard", "transactions", "calendar"]);
    expect(mobileAddItems.map(({ href }) => href)).toEqual([
      "/transactions/new",
      "/tools/receipt-ocr",
      "/tools/import-pdf/start",
    ]);
    expect(moreMobileNavItems.map(({ id }) => id)).toEqual([
      "accounts",
      "budgets",
      "intake",
      "bank-integration",
      "settings",
    ]);
  });

  it("defines bank integration navigation linking to /banks", () => {
    const bankNav = secondaryDesktopNavItems.find(({ id }) => id === "bank-integration");
    expect(bankNav).toBeDefined();
    expect(bankNav?.href).toBe("/banks");
    expect(bankNav?.children).toBeUndefined();
  });

  it("resolves accurate fallback header titles for intake and contextual utility routes", () => {
    expect(resolveRouteHeaderTitleKey("/tools/receipt-ocr")).toBe("nav.intake");
    expect(resolveRouteHeaderTitleKey("/tools/mail-import")).toBe("nav.intake");
    expect(resolveRouteHeaderTitleKey("/tools/import-pdf/history")).toBe("nav.intake");
    expect(resolveRouteHeaderTitleKey("/tools/import-pdf/start")).toBe("nav.importIcPdf");
    expect(resolveRouteHeaderTitleKey("/tools/csv")).toBe("csvImport.title");
    expect(resolveRouteHeaderTitleKey("/tools/export")).toBe("exportPage.title");
    expect(resolveRouteHeaderTitleKey("/tools/backup")).toBe("backupPage.title");
  });
});
