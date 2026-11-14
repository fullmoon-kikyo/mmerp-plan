import { defineConfig } from "@playwright/test";
import { fileURLToPath } from "node:url";
process.env.PLAYWRIGHT_NO_COPY_PROMPT = "1";
export default defineConfig({
  testDir: ".", testMatch: "virtual-table.spec.ts", workers: 1,
  timeout: 45000, reporter: [["list"]], outputDir: "../../test-results/table-performance",
  use: { baseURL: "http://127.0.0.1:5897", browserName: "chromium", trace: "off" },
  webServer: { command: "node tests/performance/server.mjs", cwd: fileURLToPath(new URL("../..", import.meta.url)), url: "http://127.0.0.1:5897/__table_performance__/", reuseExistingServer: false, timeout: 60000 },
});
