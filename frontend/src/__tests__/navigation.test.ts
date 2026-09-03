import { describe, expect, it } from "vitest";
import {
  mobileAddItems,
  moreMobileNavItems,
  primaryDesktopNavItems,
  primaryMobileNavItems,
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
    expect(secondaryDesktopNavItems.map(({ id }) => id)).toEqual(["tools", "bank-integration"]);
    expect(utilityDesktopNavItems.map(({ id }) => id)).toEqual(["settings"]);
  });

  it("exposes the mobile tabs, add actions, and more destinations", () => {
    expect(primaryMobileNavItems.map(({ id }) => id)).toEqual(["dashboard", "transactions", "calendar"]);
    expect(mobileAddItems.map(({ href }) => href)).toEqual([
      "/transactions/new",
      "/tools/receipt-ocr",
      "/transactions?import=1",
    ]);
    expect(moreMobileNavItems.map(({ id }) => id)).toEqual([
      "accounts",
      "budgets",
      "tools",
      "bank-integration",
      "settings",
    ]);
  });

  it("defines bank integration navigation with MUFG child item", () => {
    const bankNav = secondaryDesktopNavItems.find(({ id }) => id === "bank-integration");
    expect(bankNav).toBeDefined();
    expect(bankNav?.href).toBe("/banks/mufg");
    expect(bankNav?.children?.map(({ id }) => id)).toEqual(["mufg"]);
    expect(bankNav?.children?.[0].href).toBe("/banks/mufg");
  });
});
