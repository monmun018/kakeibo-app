import { expect, test, type Page } from "@playwright/test";

// The protected shell needs a synthetic session. Never reuse another suite's credentials.
test.skip(!process.env.UNSLOP_BASE_URL, "Set UNSLOP_BASE_URL to the test preview");
test.use({
  baseURL: process.env.UNSLOP_BASE_URL,
  storageState: process.env.UNSLOP_AUTH_STATE || { cookies: [], origins: [] },
  locale: "en-US",
});

test.beforeEach(async ({ page }) => {
  await page.addInitScript(() => localStorage.setItem("lang", "en"));
  await page.route("**/api/bff/**", (route) => {
    const path = new URL(route.request().url()).pathname;
    if (route.request().method() !== "GET") return route.abort();
    if (path.endsWith("/accounts") || path.endsWith("/categories")) return route.fulfill({ json: [] });
    if (path.endsWith("/users/me")) {
      return route.fulfill({ json: { name: "Demo User", baseCurrency: "JPY", hasPassword: true } });
    }
    return route.fulfill({ json: { count: 0, sessions: [] } });
  });
});

async function expectNoOverflow(page: Page) {
  for (const locator of [page.locator("html"), page.getByTestId("app-shell")]) {
    await expect(locator).toBeVisible();
    const overflow = await locator.evaluate((el) => el.scrollWidth - el.clientWidth);
    expect(overflow, String(locator)).toBeLessThanOrEqual(1);
  }
}

for (const viewport of [
  { width: 390, height: 844 },
  { width: 1440, height: 900 },
]) {
  test(`Settings search and compact selects fit at ${viewport.width}px`, async ({ page }) => {
    await page.setViewportSize(viewport);
    await page.goto("/settings");
    const main = page.getByTestId("app-shell");
    await expect(main.getByRole("button", { name: /Demo User/ })).toBeVisible();
    const search = main.getByRole("searchbox");
    await search.fill("X".repeat(80));
    await expect(main.getByText("No matching settings found.")).toBeVisible();
    await expectNoOverflow(page);
    await main.getByRole("button", { name: "Clear search" }).click();
    if (viewport.width === 390) await main.getByRole("button", { name: /Preferences/ }).click();
    const fields = main.getByRole("combobox");
    await expect(fields).toHaveCount(2);
    for (const field of await fields.all()) {
      await expect(field).toBeVisible();
      await expect(field).toHaveClass(/kakeibo-select/);
      const box = await field.boundingBox();
      const icon = await field.locator("+ svg").boundingBox();
      if (!box || !icon) throw new Error("Missing control or chevron");
      expect(box.height).toBe(36);
      expect(icon.x).toBeGreaterThanOrEqual(box.x);
      expect(icon.y).toBeGreaterThanOrEqual(box.y);
      expect(icon.x + icon.width).toBeLessThanOrEqual(box.x + box.width);
      expect(icon.y + icon.height).toBeLessThanOrEqual(box.y + box.height);
    }
    await expectNoOverflow(page);
  });
}

test("Profile opens from Settings and reloads without hydration errors", async ({ page }) => {
  await page.setViewportSize({ width: 1440, height: 900 });
  const errors: string[] = [];
  page.on("pageerror", (error) => errors.push(error.message));
  await page.goto("/settings");
  await expect(page.getByRole("button", { name: /Demo User/ })).toBeVisible();
  const trigger = page.getByTestId("app-shell-sidebar").getByRole("button", { name: "Account", exact: true });
  await trigger.press("Enter");
  await page.getByRole("menuitem", { name: "Profile" }).click();
  await expect(page).toHaveURL(/settings\?section=account$/);
  await expect(page.getByRole("link", { name: "Manage profile" })).toBeVisible();
  await page.reload();
  await expect(page.getByRole("textbox", { name: "Display name" })).toHaveValue("Demo User");
  expect(errors).toEqual([]);
});

test.describe("Rapid transaction entry", () => {
  test.use({ locale: "vi-VN", viewport: { width: 1440, height: 900 } });

  test("hydrates in the app language and describes an empty account select", async ({ page }) => {
    const errors: string[] = [];
    page.on("pageerror", (error) => errors.push(error.message));
    await page.goto("/transactions/new");
    const account = page.getByRole("combobox", { name: "Account", exact: true });
    await expect(account).toBeDisabled();
    await expect(account).toHaveAccessibleDescription(/create account/i);
    await expect(account).toHaveCSS("height", "44px");
    expect(errors).toEqual([]);
  });
});
