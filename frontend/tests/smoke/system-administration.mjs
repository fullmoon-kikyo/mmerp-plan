import { chromium } from 'playwright';
import { mkdir, readFile, writeFile } from 'node:fs/promises';
import { resolve } from 'node:path';
import assert from 'node:assert/strict';

const base = process.env.MMERP_SYSTEM_URL ?? 'http://127.0.0.1:5888/';
const adminName = process.env.MMERP_SYSTEM_ADMIN ?? 'local-admin';
const passwordFile = process.env.MMERP_SYSTEM_PASSWORD_FILE ?? '.local/s1-01/admin/password';
const out = resolve(process.env.MMERP_SYSTEM_OUTPUT ?? '.local/s1-02/browser');
const report = { passed: false, stage: 'initialization' };
let browser, administrator, adminToken, appearanceBefore;
let external = 0, errors = 0;
await mkdir(out, { recursive: true });
function protect(page) {
  page.on('pageerror', () => errors++);
  return page.route('**/*', (route) => {
    const url = new URL(route.request().url());
    if (['http:', 'https:'].includes(url.protocol) && url.origin !== new URL(base).origin) { external++; return route.abort(); }
    return route.continue();
  });
}
async function login(page, username, password) {
  await page.goto(new URL('#/auth/system-login', base).href);
  await page.getByPlaceholder('输入登录名').fill(username);
  await page.getByPlaceholder('输入密码', { exact: true }).fill(password);
  const [response] = await Promise.all([
    page.waitForResponse((response) => new URL(response.url()).pathname === '/api/system/auth/login'),
    page.getByRole('button', { name: '登录', exact: true }).click(),
  ]);
  assert.equal(response.status(), 200);
  const token = (await response.json()).data.accessToken;
  await page.getByRole('heading', { name: '工作台', exact: true }).waitFor();
  return token;
}
const adminTab = (name) => administrator.locator('.n-tabs-tab').filter({ hasText: new RegExp(`^${name}$`) }).click();
const form = () => administrator.locator('.administration-dialog');
async function save() { await form().getByRole('button', { name: '保存', exact: true }).click(); await form().waitFor({ state: 'hidden' }); }
try {
  assert(['localhost', '127.0.0.1'].includes(new URL(base).hostname));
  browser = await chromium.launch();
  const context = await browser.newContext({ ignoreHTTPSErrors: new URL(base).protocol === 'https:', viewport: { width: 1440, height: 900 } });
  administrator = await context.newPage(); await protect(administrator);
  report.stage = 'administrator-login';
  adminToken = await login(administrator, adminName, (await readFile(passwordFile, 'utf8')).trim());
  const headers = { Authorization: `Bearer ${adminToken}` };
  const existing = await administrator.request.get(new URL('api/system/settings', base).href, { headers });
  assert.equal(existing.status(), 200);
  appearanceBefore = (await existing.json()).data.find((item) => item.settingKey === 'app.name');
  assert(appearanceBefore);
  const stamp = Date.now();
  const workerName = `admin-smoke-${stamp}`, workerPassword = `Local-browser-${stamp}-fixture`;
  // Create a real ordinary account using the existing administrator workflow.
  await administrator.getByRole('button', { name: '创建账号', exact: true }).click();
  const accountDialog = administrator.locator('.system-dialog');
  await accountDialog.locator('input').nth(0).fill(workerName);
  await accountDialog.locator('input').nth(1).fill('系统管理验收人员');
  await accountDialog.locator('input[type=password]').fill(workerPassword);
  await accountDialog.getByRole('button', { name: '保存', exact: true }).click();
  await accountDialog.waitFor({ state: 'hidden' });
  await administrator.goto(new URL('#/system/administration', base).href);
  await administrator.getByRole('heading', { name: '系统管理', exact: true }).waitFor();
  report.stage = 'departments';
  const parentName = `组织-${stamp}`, childName = `部门-${stamp}`;
  for (const [name, parent] of [[parentName, null], [childName, parentName]]) {
    await administrator.getByRole('button', { name: '新增部门', exact: true }).click();
    await form().getByPlaceholder('请输入名称').fill(name);
    if (parent) {
      await form().locator('.n-tree-select').click();
      await administrator.locator('.n-tree-node-content').filter({ hasText: parent }).click();
    }
    await save(); await administrator.locator(".vxe-body--row").filter({ hasText: name }).first().waitFor();
  }
  report.department_parent_and_child = true;
  report.stage = 'role-permissions';
  await adminTab('角色权限');
  await administrator.getByRole('button', { name: '新增角色', exact: true }).click();
  const roleName = `参数只读-${stamp}`;
  await form().getByPlaceholder('请输入名称').fill(roleName);
  await form().getByPlaceholder('请输入角色编码').fill(`setting-reader-${stamp}`);
  await form().locator('.n-checkbox').filter({ hasText: 'sys:setting:read' }).click();
  await save(); await administrator.getByText(roleName, { exact: true }).waitFor();
  report.stage = 'account-role-and-department';
  await adminTab('账号归属');
  await administrator.getByPlaceholder('查询账号').fill(workerName);
  await administrator.getByRole('button', { name: '查询', exact: true }).click();
  const accountRow = administrator.locator('.vxe-body--row').filter({ hasText: workerName });
  await accountRow.getByRole('button', { name: '分配角色', exact: true }).click();
  await form().locator('.n-select').click();
  await form().locator('.n-select input').fill(roleName);
  await administrator.locator('.n-base-select-option').filter({ hasText: roleName }).click();
  await form().locator('.n-card-header').click(); await save();
  await accountRow.filter({ hasText: roleName }).waitFor();
  await accountRow.getByRole('button', { name: '归属部门', exact: true }).click();
  await form().locator('.n-tree-select').click();
  await form().locator('.n-tree-select input').fill(childName);
  await administrator.locator('.n-tree-node-content').filter({ hasText: childName }).click();
  await save(); await accountRow.filter({ hasText: childName }).waitFor();
  report.role_and_department_assigned = true;
  report.stage = 'setting-consumer';
  await adminTab('系统设置');
  await administrator.locator('.vxe-body--row').filter({ hasText: 'app.name' }).getByRole('button', { name: '编辑', exact: true }).click();
  const updatedName = `模具车间验收-${stamp}`;
  await form().locator('textarea').fill(updatedName); await save();
  await administrator.reload();
  await administrator.getByText(updatedName, { exact: true }).first().waitFor();
  report.system_name_consumed_after_reload = true;
  report.stage = 'delegated-reader';
  const readerContext = await browser.newContext({ ignoreHTTPSErrors: new URL(base).protocol === 'https:', viewport: { width: 1366, height: 768 } });
  const reader = await readerContext.newPage(); await protect(reader);
  const readerToken = await login(reader, workerName, workerPassword);
  await reader.goto(new URL('#/system/administration', base).href);
  await reader.getByRole('heading', { name: '系统管理', exact: true }).waitFor();
  await reader.locator('.n-tabs-tab').filter({ hasText: /^系统设置$/ }).waitFor();
  await reader.locator('.vxe-body--row').filter({ hasText: 'app.name' }).waitFor();
  await reader.evaluate(() => new Promise((done) => requestAnimationFrame(() => requestAnimationFrame(done))));
  assert.equal(await reader.getByRole('button', { name: '新增参数', exact: true }).count(), 0);
  assert.equal(await reader.getByRole('button', { name: '编辑', exact: true }).count(), 0);
  assert.equal(await reader.getByRole('button', { name: '删除', exact: true }).count(), 0);
  assert.equal(await reader.locator('.n-tabs-tab').filter({ hasText: /^角色权限$/ }).count(), 0);
  const forbiddenWrite = await reader.request.post(new URL('api/system/settings', base).href, { headers: { Authorization: `Bearer ${readerToken}` }, data: { settingKey: `forbidden-${stamp}`, name: '拒绝夹具', value: 'x', expectedVersion: 0 } });
  assert.equal(forbiddenWrite.status(), 403);
  const forbiddenDelete = await reader.request.delete(new URL(`api/system/settings/${appearanceBefore.id}?expectedVersion=0`, base).href, { headers: { Authorization: `Bearer ${readerToken}` } });
  assert.equal(forbiddenDelete.status(), 403);
  const readerWorkspace = await reader.request.get(new URL('api/system/workspace', base).href, { headers: { Authorization: `Bearer ${readerToken}` } });
  assert.equal(readerWorkspace.status(), 200);
  assert.equal(Object.hasOwn((await readerWorkspace.json()).data, 'workshopId'), false);
  report.delegated_role_read_without_write = true;
  await reader.screenshot({ path: resolve(out, 'setting-reader.png'), fullPage: true, animations: 'disabled' });
  report.stage = 'desktop-layouts'; report.desktop_layouts = [];
  await adminTab('账号归属');
  await administrator.locator('.vxe-body--row').filter({ hasText: workerName }).waitFor();
  await administrator.locator('.admin-card .erp-pagination').waitFor();
  for (const [width, height] of [[1920, 1080], [1440, 900], [1366, 768]]) {
    await administrator.setViewportSize({ width, height });
    await administrator.evaluate(() => new Promise((done) => requestAnimationFrame(() => requestAnimationFrame(done))));
    await administrator.waitForFunction(() => {
      const footer = document.querySelector('.admin-card .erp-pagination')?.getBoundingClientRect();
      const table = document.querySelector('.admin-card .vxe-table--body-wrapper')?.getBoundingClientRect();
      return footer && table && document.documentElement.scrollWidth <= innerWidth && footer.bottom <= innerHeight + 1 && table.bottom <= footer.top + 1;
    });
    const measurement = await administrator.evaluate(() => {
      const footer = document.querySelector('.admin-card .erp-pagination').getBoundingClientRect();
      const table = document.querySelector('.admin-card .vxe-table--body-wrapper').getBoundingClientRect();
      return { width: innerWidth, height: innerHeight, document_width: document.documentElement.scrollWidth, footer_bottom: footer.bottom, footer_top: footer.top, table_bottom: table.bottom };
    });
    assert(measurement.document_width <= width); assert(measurement.footer_bottom <= height + 1); assert(measurement.table_bottom <= measurement.footer_top + 1);
    report.desktop_layouts.push(measurement);
    await administrator.screenshot({ path: resolve(out, `administration-${width}x${height}.png`), fullPage: true });
  }
  assert.equal(external, 0); assert.equal(errors, 0);
  report.external_requests = external; report.page_errors = errors;
  report.passed = true; report.stage = 'complete';
} catch (error) {
  report.failure_type = error.name;
  const reason = error.message?.match(/strict mode violation|Timeout [0-9]+ms exceeded|net::ERR_[A-Z_]+|Cannot read properties of null/);
  if (reason) report.failure_reason = reason[0];
} finally {
  if (administrator && adminToken && appearanceBefore) {
    try {
      const headers = { Authorization: `Bearer ${adminToken}` };
      const latest = await administrator.request.get(new URL('api/system/settings', base).href, { headers });
      assert.equal(latest.status(), 200);
      const setting = (await latest.json()).data.find((item) => item.id === appearanceBefore.id);
      assert(setting);
      const restored = await administrator.request.put(new URL(`api/system/settings/${setting.id}`, base).href, { headers, data: { settingKey: setting.settingKey, name: setting.name, value: appearanceBefore.value, expectedVersion: setting.version } });
      assert.equal(restored.status(), 200); report.system_name_restored = true;
    } catch {
      report.system_name_restored = false; report.passed = false;
    }
  }
  if (browser) await browser.close();
  await writeFile(resolve(out, 'verification.json'), JSON.stringify(report, null, 2) + '\n');
  console.log(JSON.stringify(report));
}
if (!report.passed) process.exitCode = 1;
