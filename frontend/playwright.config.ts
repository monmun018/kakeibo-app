import { defineConfig, devices } from "@playwright/test";

const baseURL = process.env.RECEIPT_OCR_BASE_URL || "http://localhost:3000";

export default defineConfig({
  testDir: "./e2e",
  timeout: 60_000,
  expect: { timeout: 10_000 },
  fullyParallel: false,
  forbidOnly: Boolean(process.env.CI),
  retries: process.env.CI ? 1 : 0,
  workers: 1,
  reporter: [
    ["list"],
    ["html", { outputFolder: "artifacts/receipt-ocr/playwright-report", open: "never" }],
  ],
  use: {
    baseURL,
    storageState: process.env.RECEIPT_OCR_AUTH_STATE || undefined,
    trace: "retain-on-failure",
    screenshot: "only-on-failure",
    video: "retain-on-failure",
    testIdAttribute: "data-testid",
  },
  outputDir: "artifacts/receipt-ocr/test-results",
  projects: [{ name: "chromium", use: { ...devices["Desktop Chrome"] } }],
});
