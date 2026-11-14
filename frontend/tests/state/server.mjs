import { fileURLToPath } from "node:url";
import { resolve } from "node:path";
import { createServer } from "vite";

const frontendRoot = fileURLToPath(new URL("../../", import.meta.url));
const appRoot = resolve(frontendRoot, "apps/web-naive");
process.chdir(appRoot);
const server = await createServer({
  configFile: resolve(appRoot, "vite.config.ts"),
  mode: "development",
  cacheDir: resolve(frontendRoot, "node_modules/.vite-page-state"),
  server: { host: "127.0.0.1", port: 5899, strictPort: true },
});
await server.listen();
server.printUrls();
for (const signal of ["SIGINT", "SIGTERM"]) process.once(signal, async () => {
  await server.close();
  process.exit(0);
});
