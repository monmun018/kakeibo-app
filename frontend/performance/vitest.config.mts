import { defineConfig } from "vitest/config";
import path from "node:path";

export default defineConfig({
  resolve: {
    alias: {
      "@profile": path.resolve(process.env.PROFILE_SOURCE_ROOT || ".", "src"),
    },
  },
  test: {
    environment: "jsdom",
    globals: true,
    setupFiles: ["./vitest.setup.ts"],
    include: ["performance/render-profiler.test.tsx"],
    testTimeout: 60_000,
    fileParallelism: false,
    environmentOptions: { jsdom: { url: "http://localhost" } },
  },
});
