import { defineConfig } from "orval";

const openApiTarget = process.env.OPENAPI_URL ?? "http://localhost:8080/v3/api-docs";

export default defineConfig({
  kakeibo: {
    input: {
      target: openApiTarget,
    },
    output: {
      mode: "tags-split",
      target: "src/generated/api/endpoints.ts",
      schemas: "src/generated/api/model",
      client: "react-query",
      httpClient: "fetch",
      clean: true,
      formatter: "prettier",
      override: {
        fetch: {
          // The BFF mutator returns the parsed body, not Orval's raw response envelope.
          includeHttpResponseReturnType: false,
        },
        mutator: {
          path: "./src/lib/orval-fetch.ts",
          name: "orvalFetch",
        },
      },
    },
  },
});
