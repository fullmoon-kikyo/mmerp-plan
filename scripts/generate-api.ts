import { spawnSync } from "node:child_process";
import { readFile, writeFile, mkdtemp, rm } from "node:fs/promises";
import { tmpdir } from "node:os";
import { join, resolve } from "node:path";
import { fileURLToPath } from "node:url";

const root = fileURLToPath(new URL("../", import.meta.url));
const check = process.argv.includes("--check");
const exportSchema = process.argv.includes("--export");
const schemaPath = join(root, "docs/api/openapi.json");
const outputPath = join(root, "frontend/apps/web-naive/src/api/generated/schema.ts");

if (exportSchema) {
  if (check) throw new Error("--check and --export cannot be combined");
  const response = await fetch("http://127.0.0.1:8080/v3/api-docs");
  if (!response.ok) throw new Error(`OpenAPI export failed: HTTP ${response.status}`);
  const document = (await response.json()) as Record<string, unknown>;
  // Environment-specific origin must not make the contract vary by developer machine.
  document.servers = [{ url: "/" }];
  await writeFile(schemaPath, `${JSON.stringify(document, null, 2)}\n`);
}

const temp = await mkdtemp(join(tmpdir(), "mmerp-api-"));
try {
  const target = check ? join(temp, "schema.ts") : outputPath;
  const result = spawnSync("pnpm", ["--filter", "@mmerp/openapi-client", "exec", "openapi-typescript", schemaPath, "-o", target], {
    cwd: resolve(root, "frontend"),
    stdio: "inherit",
    shell: false,
  });
  if (result.error) throw result.error;
  if (result.status !== 0) throw new Error(`OpenAPI generator failed: ${result.status}`);
  if (check && (await readFile(outputPath, "utf8")) !== (await readFile(target, "utf8"))) {
    throw new Error("Generated client types differ; run node scripts/generate-api.ts");
  }
  console.log(check ? "OpenAPI generated types are current." : "OpenAPI generated types written.");
} finally {
  await rm(temp, { recursive: true, force: true });
}
