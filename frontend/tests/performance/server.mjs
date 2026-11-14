import { readFile } from "node:fs/promises";
import { fileURLToPath } from "node:url";
import { resolve } from "node:path";
import { createServer } from "vite";

const fixtureDirectory = fileURLToPath(new URL("./", import.meta.url));
const frontendRoot = resolve(fixtureDirectory, "../..");
const appRoot = resolve(frontendRoot, "apps/web-naive");
const contractMode = process.argv.includes("--contract");
process.chdir(appRoot);
const server = await createServer({
  configFile: resolve(appRoot, "vite.config.ts"),
  mode: "development",
  cacheDir: resolve(frontendRoot, "node_modules", contractMode ? ".vite-table-contract" : ".vite-table-performance"),
  server: { host: "127.0.0.1", port: contractMode ? 5898 : 5897, strictPort: true },
  plugins: [{
    name: "erp-table-performance-fixture-only",
    configureServer(vite) {
      vite.middlewares.use(async (request, response, next) => {
        if (request.url === "/__table_performance__/") {
          const html = (await readFile(resolve(fixtureDirectory, "index.html"), "utf8"))
            .replace("/__table_performance__/main.ts", "/@fs/" + resolve(fixtureDirectory, "main.ts"));
          response.setHeader("Content-Type", "text/html; charset=utf-8");
          response.end(await vite.transformIndexHtml(request.url, html));
          return;
        }
        if (request.url?.startsWith("/__table_performance__/")) {
          request.url = "/@fs/" + resolve(fixtureDirectory, request.url.slice("/__table_performance__/".length));
        }
        next();
      });
    },
  }],
});
await server.listen();
server.printUrls();
for (const signal of ["SIGINT", "SIGTERM"]) process.once(signal, async () => { await server.close(); process.exit(0); });
