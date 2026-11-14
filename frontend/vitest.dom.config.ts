import vue from "@vitejs/plugin-vue";
import { defineConfig } from "vitest/config";

export default defineConfig({
  plugins: [vue()],
  test: {
    environment: "happy-dom",
    environmentOptions: {
      happyDOM: {
        settings: {
          // Resource tests exercise DOM events without loading external scripts.
          disableJavaScriptEvaluation: true,
          disableJavaScriptFileLoading: true,
        },
      },
    },
    include: [
      "packages/@core/base/shared/src/utils/__tests__/resources.test.ts",
      "tests/dom/**/*.spec.ts",
    ],
  },
});
