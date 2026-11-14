import { defineConfig } from "@playwright/test";
import base from "../../playwright.config";
import { fileURLToPath } from "node:url";

export default defineConfig({
  ...base,
  testDir: "../e2e",
  testMatch: "table-contract.spec.ts",
  outputDir: "../../test-results/table-contract-isolated",
  use: { ...base.use, baseURL: "http://127.0.0.1:5898" },
  webServer: {
    command: "node tests/performance/server.mjs --contract",
    cwd: fileURLToPath(new URL("../..", import.meta.url)),
    url: "http://127.0.0.1:5898", reuseExistingServer: false, timeout: 60000,
  },
});
