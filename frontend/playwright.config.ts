import { defineConfig } from "@playwright/test";
// Playwright's automatic accessibility snapshot includes password input values.
process.env.PLAYWRIGHT_NO_COPY_PROMPT = "1";
export default defineConfig({
  testDir: "./tests/e2e",
  workers: 1,
  fullyParallel: false,
  timeout: 45000,
  reporter: [["list"]],
  outputDir: "./test-results",
  use: {
    baseURL: "http://127.0.0.1:5888",
    browserName: "chromium",
    trace: "off",
    screenshot: "only-on-failure",
  },
  webServer: {
    command: "pnpm dev",
    url: "http://127.0.0.1:5888",
    reuseExistingServer: true,
    timeout: 60000,
  },
});
