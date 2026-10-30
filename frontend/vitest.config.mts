import { defineConfig } from "vitest/config";

export default defineConfig({
  test: {
    globals: true,
    environment: "jsdom",
    setupFiles: "./vitest.setup.ts",
    css: true,
    exclude: ["e2e/**", "performance/**", "node_modules/**", "dist/**"],
    environmentOptions: {
      jsdom: {
        url: "http://localhost",
      },
    },
  },
});
