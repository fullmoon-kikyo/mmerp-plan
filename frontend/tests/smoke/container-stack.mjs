import { chromium } from 'playwright';
import { readFile, writeFile } from 'node:fs/promises';
import { fileURLToPath } from 'node:url';
import { resolve } from 'node:path';

const root = fileURLToPath(new URL('../../../', import.meta.url));
const base = new URL(process.env.MMERP_SMOKE_BASE_URL ?? 'https://localhost:18443/');
const state = resolve(root, process.env.MMERP_SMOKE_STATE_DIR ?? '.local/stack');
const report = { scope: 'local self-signed TLS container build', passed: false, stage: 'configuration' };
let browser;
try {
  if (!['localhost', '127.0.0.1'].includes(base.hostname)) throw new Error('local_fixture_required');
  const password = (await readFile(resolve(state, 'secrets/MES_TECHNICAL_PASSWORD'), 'utf8')).trim();
  report.stage = 'browser-launch';
  browser = await chromium.launch();
  // This exception applies only to this local self-signed fixture. The Python
  // verifier separately checks the certificate and hostname with the exact CA.
  const context = await browser.newContext({ ignoreHTTPSErrors: true, viewport: { width: 1440, height: 900 } });
  const page = await context.newPage();
  const errors = [];
  const externalOrigins = new Set();
  await page.route('**/*', (route) => {
    const url = new URL(route.request().url());
    if (['http:', 'https:'].includes(url.protocol) && url.origin !== base.origin) {
      externalOrigins.add(url.origin);
      return route.abort();
    }
    return route.continue();
  });
  page.on('pageerror', (error) => errors.push(error.name));
  report.stage = 'entry';
  await page.goto(base.href);
  report.stage = 'login';
  await page.getByPlaceholder('输入技术验证账号').fill('validator');
  await page.getByPlaceholder('输入环境中配置的密码').fill(password);
  await page.getByRole('button', { name: '登录', exact: true }).click();
  await page.getByRole('heading', { name: '技术验证记录', exact: true }).waitFor();
  report.stage = 'create';
  const title = '容器浏览器验证-' + Date.now();
  await page.getByRole('button', { name: '新增记录', exact: true }).click();
  await page.locator('.record-dialog input').fill(title);
  await page.getByRole('button', { name: '保存', exact: true }).click();
  await page.locator('.record-dialog').waitFor({ state: 'hidden' });
  report.stage = 'search-and-audit';
  await page.getByPlaceholder('按标题查询').fill(title);
  await page.getByRole('button', { name: '搜索', exact: true }).click();
  await page.getByText(title, { exact: true }).waitFor();
  const row = page.locator('.vxe-body--row').filter({ hasText: title });
  await row.getByRole('button', { name: '详情', exact: true }).click();
  await page.getByText('CREATE · 1001', { exact: false }).waitFor();
  if (errors.length) throw new Error('browser_page_errors');
  report.external_origins = [...externalOrigins];
  if (externalOrigins.size) throw new Error('external_resource_dependency');
  report.passed = true;
  report.page_errors = errors.length;
  report.production_static_login_create_search_audit = true;
  report.stage = 'complete';
} catch (error) {
  // Do not print Playwright messages or traces: input actions can include values.
  report.failure_type = error.name;
  const reason = error.message?.match(/net::ERR_[A-Z_]+|Timeout [0-9]+ms exceeded|strict mode violation|browser_page_errors|external_resource_dependency|local_fixture_required/);
  if (reason) report.failure_reason = reason[0];
} finally {
  if (browser) await browser.close();
  await writeFile(resolve(state, 'browser-verification.json'), JSON.stringify(report, null, 2) + '\n');
  console.log(JSON.stringify(report));
}
if (!report.passed) process.exitCode = 1;
