import { defineConfig } from "vitest/config";
import vue from "@vitejs/plugin-vue";
export default defineConfig({
  plugins: [vue()],
  test: { include: ["packages/@core/ui-kit/form-ui/__tests__/zod-*.test.ts"], environment: "node" },
});
