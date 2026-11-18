import { chromium } from 'playwright';
import { readFile, mkdir, writeFile } from 'node:fs/promises';
import { resolve } from 'node:path';
import assert from 'node:assert/strict';

const base = process.env.MMERP_SYSTEM_URL ?? 'http://127.0.0.1:5888/';
const username = process.env.MMERP_SYSTEM_ADMIN ?? 'local-admin';
const passwordFile = process.env.MMERP_SYSTEM_PASSWORD_FILE ?? '.local/s1-01/admin/password';
const out = resolve(process.env.MMERP_SYSTEM_OUTPUT ?? '.local/role-only/system-browser');
const report = { passed: false, stage: 'initialization', actual_api: true };
let browser;
await mkdir(out, { recursive: true });
try {
  assert(['127.0.0.1', 'localhost'].includes(new URL(base).hostname));
  browser = await chromium.launch();
  let external = 0, errors = 0, removedCalls = 0;
  async function protect(page) {
    page.on('pageerror', () => errors++);
    page.on('request', (request) => {
      const path = new URL(request.url()).pathname;
      if (path.startsWith('/api/system/context') || path.startsWith('/api/system/workshops') || /^\/api\/system\/users\/[^/]+\/workshops/.test(path)) removedCalls++;
      if (path.startsWith('/api/system/') || path.startsWith('/api/workflow/')) assert.equal(request.headers()['x-workshop-context-version'], undefined);
    });
    await page.route('**/*', (route) => {
      const url = new URL(route.request().url());
      if (['http:', 'https:'].includes(url.protocol) && url.origin !== new URL(base).origin) { external++; return route.abort(); }
      return route.continue();
    });
  }
  async function login(page, name, password) {
    await page.goto(new URL('#/auth/system-login', base).href);
    await page.getByPlaceholder('输入登录名').fill(name);
    await page.getByPlaceholder('输入密码', { exact: true }).fill(password);
    const [response] = await Promise.all([
      page.waitForResponse((r) => new URL(r.url()).pathname === '/api/system/auth/login'),
      page.getByRole('button', { name: '登录', exact: true }).click(),
    ]);
    assert.equal(response.status(), 200);
    await page.getByRole('heading', { name: '工作台', exact: true }).waitFor();
    return (await response.json()).data.accessToken;
  }
  const page = await browser.newPage({ ignoreHTTPSErrors: new URL(base).protocol === 'https:', viewport: { width: 1440, height: 900 } });
  await protect(page);
  report.stage = 'administrator-login';
  const token = await login(page, username, (await readFile(passwordFile, 'utf8')).trim());
  const headers = { Authorization: `Bearer ${token}` };
  async function adminApi(method, path, data) {
    const response = await page.request.fetch(new URL(path, base).href, { method, headers, data });
    assert.equal(response.status(), 200); return (await response.json()).data;
  }
  for (const label of ['创建车间', '切换车间', '授权车间']) assert.equal(await page.getByRole('button', { name: label, exact: true }).count(), 0);
  assert.equal(await page.locator('.n-tabs-tab').filter({ hasText: /^车间管理$/ }).count(), 0);
  assert.equal(await page.getByLabel('选择车间', { exact: true }).count(), 0);
  report.removed_workshop_controls = true;
  report.stage = 'create-user';
  await page.getByRole('button', { name: '创建账号', exact: true }).click();
  const stamp = Date.now(), workerName = `worker-${stamp}`, workerPassword = `Local-browser-fixture-${stamp}`;
  const dialog = page.locator('.system-dialog');
  await dialog.locator('input').nth(0).fill(workerName);
  await dialog.locator('input').nth(1).fill('角色验收人员');
  await dialog.locator('input[type=password]').fill(workerPassword);
  assert.equal(await dialog.locator('.n-select').count(), 0);
  const [created] = await Promise.all([
    page.waitForResponse((r) => new URL(r.url()).pathname === '/api/system/users' && r.request().method() === 'POST'),
    dialog.getByRole('button', { name: '保存', exact: true }).click(),
  ]);
  assert.equal(created.status(), 200); const account = (await created.json()).data;
  assert.equal(Object.hasOwn(created.request().postDataJSON(), 'workshopIds'), false);
  assert.equal(Object.hasOwn(account, 'workshopIds'), false);
  await dialog.waitFor({ state: 'hidden' });
  await page.getByText(workerName, { exact: true }).waitFor();
  report.administrator_create_without_workshop = true;

  report.stage = 'unassigned-role-login';
  const worker = await browser.newContext({ ignoreHTTPSErrors: new URL(base).protocol === 'https:', viewport: { width: 1366, height: 768 } });
  const tab = await worker.newPage(); await protect(tab);
  const workerToken = await login(tab, workerName.toUpperCase(), workerPassword);
  await tab.getByRole('heading', { name: '登录成功', exact: true }).waitFor();
  assert.equal(await tab.locator('.n-tabs-tab').count(), 0);
  const workspace = await tab.request.get(new URL('api/system/workspace', base).href, { headers: { Authorization: `Bearer ${workerToken}` } });
  assert.equal(workspace.status(), 200); assert.equal((await workspace.json()).data.username, workerName);
  report.login_immediately_usable_without_workshop = true;
  await tab.evaluate(() => { location.hash = '/system/administration'; });
  await tab.waitForURL('**#/system/administration');
  await tab.waitForFunction(() => !document.querySelector('.system-identity'));
  assert.equal(await tab.getByRole('heading', { name: '系统管理', exact: true }).count(), 0);
  await tab.goto(new URL('#/system/workspace', base).href);
  await tab.getByRole('heading', { name: '登录成功', exact: true }).waitFor();
  report.plain_login_cannot_open_management_route = true;

  report.stage = 'role-controlled-read-only-accounts';
  const role = await adminApi('POST', 'api/system/roles', { roleKey: `accounts-reader-${stamp}`, name: `账号只读-${stamp}`, enabled: true, expectedVersion: 0, permissions: ['sys:user:read'] });
  await adminApi('POST', `api/system/users/${account.id}/roles`, { roleIds: [role.id], expectedVersion: account.version });
  await tab.reload();
  await tab.locator('.n-tabs-tab').filter({ hasText: /^账号管理$/ }).waitFor();
  await tab.getByPlaceholder('查询账号').fill(workerName);
  await tab.getByRole('button', { name: '查询', exact: true }).click();
  await tab.locator('.vxe-body--row').filter({ hasText: workerName }).waitFor();
  await tab.getByRole('menuitem', { name: '系统管理', exact: true }).waitFor();
  assert.equal(await tab.getByRole('button', { name: '创建账号', exact: true }).count(), 0);
  assert.equal(await tab.locator('.n-tabs-tab').filter({ hasText: /^操作记录$/ }).count(), 0);
  const denied = await tab.request.get(new URL('api/system/audit', base).href, { headers: { Authorization: `Bearer ${workerToken}` } });
  assert.equal(denied.status(), 403);
  await tab.screenshot({ path: resolve(out, 'read-only-account-role.png'), fullPage: true, animations: 'disabled' });
  report.read_role_displays_accounts_without_create_or_audit = true;

  report.stage = 'role-revocation';
  const current = await adminApi('GET', `api/system/users?query=${workerName}&page=1&pageSize=20`);
  const currentUser = current.items.find((item) => item.id === account.id); assert(currentUser);
  await adminApi('POST', `api/system/users/${account.id}/roles`, { roleIds: [], expectedVersion: currentUser.version });
  await tab.getByRole('button', { name: '刷新权限与数据', exact: true }).click();
  await tab.getByRole('heading', { name: '登录成功', exact: true }).waitFor();
  assert.equal(await tab.locator('.n-tabs-tab').count(), 0);
  assert.equal(await tab.getByRole('menuitem', { name: '系统管理', exact: true }).count(), 0);
  await tab.evaluate(() => { location.hash = '/system/administration'; });
  await tab.waitForURL('**#/system/administration');
  await tab.waitForFunction(() => !document.querySelector('.system-identity'));
  assert.equal(await tab.getByRole('heading', { name: '系统管理', exact: true }).count(), 0);
  assert.equal(await tab.getByRole('button', { name: '分配角色', exact: true }).count(), 0);
  report.role_revocation_hides_contents_and_menu_after_refresh = true;
  report.revoked_route_cannot_display_management = true;

  report.stage = 'audit';
  await page.locator('.n-tabs-tab').filter({ hasText: /^操作记录$/ }).click();
  await page.locator('.vxe-body--row').filter({ hasText: '分配账号角色' }).first().waitFor();
  assert.equal(await page.getByText('原车间', { exact: true }).count(), 0);
  assert.equal(await page.getByText('目标车间', { exact: true }).count(), 0);
  report.stage = 'desktop-layouts'; report.desktop_layouts = [];
  await page.locator('.n-tabs-tab').filter({ hasText: /^账号管理$/ }).click();
  for (const [width, height] of [[1920, 1080], [1440, 900], [1366, 768]]) {
    await page.setViewportSize({ width, height });
    await page.waitForFunction(() => {
      const footer = document.querySelector('.system-card .erp-pagination')?.getBoundingClientRect();
      const table = document.querySelector('.system-card .vxe-table--body-wrapper')?.getBoundingClientRect();
      return footer && table && document.documentElement.scrollWidth <= innerWidth && footer.bottom <= innerHeight + 1 && table.bottom <= footer.top + 1;
    });
    report.desktop_layouts.push(await page.evaluate(() => {
      const footer = document.querySelector('.system-card .erp-pagination').getBoundingClientRect();
      const table = document.querySelector('.system-card .vxe-table--body-wrapper').getBoundingClientRect();
      return { width: innerWidth, height: innerHeight, document_width: document.documentElement.scrollWidth, footer_top: footer.top, footer_bottom: footer.bottom, table_bottom: table.bottom };
    }));
    await page.screenshot({ path: resolve(out, `accounts-${width}x${height}.png`), fullPage: true, animations: 'disabled' });
  }
  assert.equal(external, 0); assert.equal(errors, 0); assert.equal(removedCalls, 0);
  report.external_requests = external; report.page_errors = errors; report.removed_endpoint_calls = removedCalls;
  report.passed = true; report.stage = 'complete';
} catch (error) {
  report.failure_type = error.name;
  const reason = error.message?.match(/strict mode violation|Timeout [0-9]+ms exceeded|net::ERR_[A-Z_]+/);
  if (reason) report.failure_reason = reason[0];
} finally {
  if (browser) await browser.close();
  await writeFile(resolve(out, 'verification.json'), JSON.stringify(report, null, 2) + '\n'); console.log(JSON.stringify(report));
}
if (!report.passed) process.exitCode = 1;
