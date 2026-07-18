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
    expect(secondaryDesktopNavItems.map(({ id }) => id)).toEqual(["categories", "tools"]);
    expect(utilityDesktopNavItems.map(({ id }) => id)).toEqual(["settings", "profile"]);
  });

  it("exposes the mobile tabs, add actions, and more destinations", () => {
    expect(primaryMobileNavItems.map(({ id }) => id)).toEqual([
      "dashboard",
      "transactions",
      "calendar",
    ]);
    expect(mobileAddItems.map(({ href }) => href)).toEqual([
      "/transactions/new",
      "/tools/receipt-ocr",
      "/transactions?import=1",
    ]);
    expect(moreMobileNavItems.map(({ id }) => id)).toEqual([
      "accounts",
      "budgets",
      "categories",
      "tools",
      "settings",
      "profile",
    ]);
  });
});
