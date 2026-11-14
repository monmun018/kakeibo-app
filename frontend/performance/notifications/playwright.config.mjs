import { defineConfig, devices } from "@playwright/test";

const baseURL = process.env.BENCH_BASE_URL || "http://192.168.0.245:13000";
const variant = process.env.BENCH_VARIANT || "baseline-poll-60s";

export default defineConfig({
  testDir: ".",
  testMatch: /notifications-bench\.spec\.mjs/,
  timeout: 240_000,
  expect: { timeout: 90_000 },
  fullyParallel: false,
  workers: 1,
  retries: 0,
  reporter: [
    ["list"],
    [
      "json",
      {
        outputFile: `../../artifacts/notifications-benchmark/${variant}/playwright-report.json`,
      },
    ],
  ],
  use: {
    baseURL,
    trace: "retain-on-failure",
    screenshot: "only-on-failure",
    video: "off",
    testIdAttribute: "data-testid",
  },
  outputDir: `../../artifacts/notifications-benchmark/${variant}/test-results`,
  projects: [{ name: "chromium", use: { ...devices["Desktop Chrome"] } }],
});
