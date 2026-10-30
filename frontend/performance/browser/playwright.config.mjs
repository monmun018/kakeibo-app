import { defineConfig, devices } from "@playwright/test";

export default defineConfig({
  testDir: ".",
  testMatch: "comparison.spec.mjs",
  timeout: 120_000,
  expect: { timeout: 10_000 },
  workers: 1,
  retries: 0,
  reporter: [
    ["list"],
    [
      "html",
      {
        outputFolder: `../../artifacts/browser-comparison/${process.env.BROWSER_VERSION || "local"}/html`,
        open: "never",
      },
    ],
  ],
  outputDir: `../../artifacts/browser-comparison/${process.env.BROWSER_VERSION || "local"}/results`,
  use: { baseURL: process.env.BROWSER_BASE_URL || "http://127.0.0.1:3101", actionTimeout: 10_000 },
  projects: [
    { name: "desktop", use: { ...devices["Desktop Chrome"], viewport: { width: 1440, height: 900 } } },
    { name: "mobile", use: { ...devices["Pixel 7"], viewport: { width: 390, height: 844 } } },
  ],
});
