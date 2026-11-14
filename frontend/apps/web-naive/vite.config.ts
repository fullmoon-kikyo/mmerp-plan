import { defineConfig } from "@vben/vite-config";
export default defineConfig(async () => ({
  application: { nitroMock: false, pwa: false, archiver: false },
  vite: {
    server: {
      host: "127.0.0.1",
      proxy: { "/api": { changeOrigin: true, target: "http://127.0.0.1:8080" } },
    },
  },
}));
