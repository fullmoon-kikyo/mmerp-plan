import { chromium } from 'playwright';
import { readFile, mkdir, writeFile } from 'node:fs/promises';
import { resolve } from 'node:path';
import assert from 'node:assert/strict';

const base = process.env.MMERP_SYSTEM_URL ?? 'http://127.0.0.1:5888/';
const username = process.env.MMERP_SYSTEM_ADMIN ?? 'local-admin';
const passwordFile = process.env.MMERP_SYSTEM_PASSWORD_FILE ?? '.local/s1-01/admin/password';
const out = resolve(process.env.MMERP_SYSTEM_OUTPUT ?? '.local/s1-01/browser');
const report = { passed: false, stage: 'initialization' };
let browser;
await mkdir(out, { recursive: true });
try {
  assert(['127.0.0.1', 'localhost'].includes(new URL(base).hostname));
  const password = (await readFile(passwordFile, 'utf8')).trim();
  browser = await chromium.launch();
  const context = await browser.newContext({ viewport: { width: 1440, height: 900 } });
  const page = await context.newPage();
  let external = 0, errors = 0;
  page.on('pageerror', () => errors++);
  await page.route('**/*', (route) => {
    const url = new URL(route.request().url());
    if (['http:', 'https:'].includes(url.protocol) && url.origin !== new URL(base).origin) { external++; return route.abort(); }
    return route.continue();
  });
  report.stage = 'administrator-login';
  await page.goto(new URL('#/auth/system-login', base).href);
  await page.getByPlaceholder('输入登录名').fill(username);
  await page.getByPlaceholder('输入密码', { exact: true }).fill(password);
  await page.getByRole('button', { name: '登录', exact: true }).click();
  await page.getByRole('heading', { name: '车间工作台', exact: true }).waitFor();
  report.stage = 'workshops';
  const stamp = Date.now();
  const workshops = [`机加-浏览器-${stamp}`, `模具-浏览器-${stamp}`];
  await page.locator('.n-tabs-tab').filter({ hasText: /^车间管理$/ }).click();
  report.stage = 'workshop-dialog';
  for (const name of workshops) {
    await page.getByRole('button', { name: '创建车间', exact: true }).click();
    await page.locator('.system-dialog input').fill(name);
    await page.getByRole('button', { name: '保存', exact: true }).click();
    await page.locator('.system-dialog').waitFor({ state: 'hidden' });
    await page.getByText(name, { exact: true }).waitFor();
  }
  report.stage = 'create-user';
  await page.locator('.n-tabs-tab').filter({ hasText: /^账号管理$/ }).click();
  await page.getByRole('button', { name: '创建账号', exact: true }).click();
  const workerName = `worker-${stamp}`;
  const workerPassword = 'Local-browser-fixture-' + stamp;
  const dialog = page.locator('.system-dialog');
  report.stage = 'user-fields';
  await dialog.locator('input').nth(0).fill(workerName);
  await dialog.locator('input').nth(1).fill('机加人员');
  await dialog.locator('input[type=password]').fill(workerPassword);
  report.stage = 'user-options';
  await dialog.locator('.n-select').click();
  for (const name of workshops.slice(0, 1)) {
    await dialog.locator('.n-select input').fill(name);
    await page.locator('.n-base-select-option').filter({ hasText: name }).click();
  }
  report.stage = 'user-close-options';
  await dialog.locator('h3, .n-card-header').first().click();
  report.stage = 'user-save';
  await dialog.getByRole('button', { name: '保存', exact: true }).click();
  await dialog.waitFor({ state: 'hidden' });
  report.stage = 'user-created';
  await page.getByText(workerName, { exact: true }).waitFor();
  report.stage = 'append-workshop-grant';
  await page.locator('.vxe-body--row').filter({ hasText: workerName }).getByRole('button', { name: '授权车间', exact: true }).click();
  await dialog.locator('.n-select').click();
  await dialog.locator('.n-select input').fill(workshops[1]);
  await page.locator('.n-base-select-option').filter({ hasText: workshops[1] }).click();
  await dialog.locator('h3, .n-card-header').first().click();
  await dialog.getByRole('button', { name: '保存', exact: true }).click();
  await dialog.waitFor({ state: 'hidden' });
  await page.locator('.vxe-body--row').filter({ hasText: workerName }).filter({ hasText: workshops[1] }).waitFor();
  report.administrator_create_and_authorize = true;
  // A separate browser context exercises the real account created in the UI.
  const worker = await browser.newContext({ viewport: { width: 1366, height: 768 } });
  const tab = await worker.newPage();
  tab.on('pageerror', () => errors++);
  await tab.route('**/*', (route) => {
    const url = new URL(route.request().url());
    if (['http:', 'https:'].includes(url.protocol) && url.origin !== new URL(base).origin) { external++; return route.abort(); }
    return route.continue();
  });
  report.stage = 'worker-login';
  await tab.goto(new URL('#/auth/system-login', base).href);
  await tab.getByPlaceholder('输入登录名').fill(workerName.toUpperCase());
  await tab.getByPlaceholder('输入密码', { exact: true }).fill(workerPassword);
  await tab.getByRole('button', { name: '登录', exact: true }).click();
  await tab.getByRole('heading', { name: '车间工作台', exact: true }).waitFor();
  assert.equal(await tab.locator('.n-tabs-tab').filter({ hasText: /^账号管理$/ }).count(), 0);
  for (const name of workshops) {
    report.stage = 'switch-workshop';
    await tab.locator('.scope-controls .n-select').click();
    await tab.locator('.scope-controls .n-select input').fill(name);
    await tab.locator('.n-base-select-option').filter({ hasText: name }).click();
    await tab.getByRole('button', { name: '切换车间', exact: true }).click();
    await tab.locator('.scope-copy strong').filter({ hasText: name }).waitFor();
  }
  await tab.reload();
  await tab.locator('.scope-copy strong').filter({ hasText: workshops[1] }).waitFor();
  await tab.screenshot({ path: resolve(out, 'worker.png'), fullPage: true });
  report.case_insensitive_login_two_workshops_and_reload = true;
  await page.locator('.n-tabs-tab').filter({ hasText: /^操作记录$/ }).click();
  await page.getByRole('button', { name: '刷新记录', exact: true }).click();
  await page.locator('.vxe-body--row').filter({ hasText: '切换车间' }).first().waitFor();
  await page.screenshot({ path: resolve(out, 'administrator.png'), fullPage: true });
  report.stage = 'desktop-layouts';
  report.desktop_layouts = [];
  for (const [width, height] of [[1920, 1080], [1440, 900], [1366, 768]]) {
    await page.setViewportSize({ width, height });
    await page.locator('.n-tabs-tab').filter({ hasText: /^账号管理$/ }).click();
    await page.getByRole('button', { name: '创建账号', exact: true }).waitFor();
    await page.evaluate(() => new Promise((done) => requestAnimationFrame(() => requestAnimationFrame(done))));
    const measure = await page.evaluate(() => {
      const pagination = document.querySelector('.erp-pagination')?.getBoundingClientRect();
      const card = document.querySelector('.system-card')?.getBoundingClientRect();
      const bodies = [...document.querySelectorAll('.erp-table .vxe-table--body-wrapper')].map((node) => node.getBoundingClientRect().bottom);
      return { viewport: [innerWidth, innerHeight], document_width: document.documentElement.scrollWidth,
        pagination_top: pagination?.top, pagination_bottom: pagination?.bottom, card_bottom: card?.bottom,
        table_body_bottom: bodies.length ? Math.max(...bodies) : null };
    });
    assert(measure.document_width <= width);
    assert(measure.card_bottom <= height + 1);
    assert(measure.table_body_bottom !== null && measure.table_body_bottom <= measure.pagination_top + 1);
    // ErpPaginationBar is the last child of the active account panel.
    const footer = await page.locator('.n-tab-pane').filter({ has: page.getByPlaceholder('查询账号') }).locator('.erp-pagination').boundingBox();
    assert(footer && footer.y + footer.height <= height + 1);
    report.desktop_layouts.push(measure);
    await page.screenshot({ path: resolve(out, `accounts-${width}x${height}.png`), fullPage: true });
  }
  assert.equal(external, 0); assert.equal(errors, 0);
  report.external_requests = external; report.page_errors = errors;
  report.passed = true; report.stage = 'complete';
} catch (error) {
  report.failure_type = error.name;
  const reason = error.message?.match(/strict mode violation|Timeout [0-9]+ms exceeded|net::ERR_[A-Z_]+/);
  if (reason) report.failure_reason = reason[0];
} finally {
  if (browser) await browser.close();
  await writeFile(resolve(out, 'verification.json'), JSON.stringify(report, null, 2) + '\n');
  console.log(JSON.stringify(report));
}
if (!report.passed) process.exitCode = 1;
