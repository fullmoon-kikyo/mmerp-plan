import { defineConfig } from "@playwright/test";
import { fileURLToPath } from "node:url";
import base from "../../playwright.config";

export default defineConfig({
  ...base,
  testDir: "../e2e",
  testMatch: "page-state.spec.ts",
  outputDir: "../../test-results/page-state-isolated",
  use: { ...base.use, baseURL: "http://127.0.0.1:5899" },
  webServer: {
    command: "node tests/state/server.mjs",
    cwd: fileURLToPath(new URL("../../", import.meta.url)),
    url: "http://127.0.0.1:5899",
    reuseExistingServer: false,
    timeout: 60000,
  },
});
