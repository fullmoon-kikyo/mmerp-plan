import { defineConfig } from "vitest/config";
export default defineConfig({
  test: { include: ["apps/web-naive/src/**/*.spec.ts"], environment: "node" },
});
