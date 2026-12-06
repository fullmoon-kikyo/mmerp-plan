import { chromium } from 'playwright';
import { mkdir, readFile, writeFile } from 'node:fs/promises';
import { resolve } from 'node:path';
import assert from 'node:assert/strict';

const base = process.env.MMERP_SYSTEM_URL ?? 'http://127.0.0.1:5888/';
const adminName = process.env.MMERP_SYSTEM_ADMIN ?? 'local-admin';
const passwordFile = process.env.MMERP_SYSTEM_PASSWORD_FILE ?? '.local/s1-01/admin/password';
const out = resolve(process.env.MMERP_SYSTEM_OUTPUT ?? '.local/s1-03/browser');
const report = { passed: false, stage: 'initialization' };
let browser;
await mkdir(out, { recursive: true });
try {
  assert(['localhost', '127.0.0.1'].includes(new URL(base).hostname));
  browser = await chromium.launch();
  let external = 0, errors = 0;
  async function protect(page) {
    page.on('pageerror', () => errors++);
    await page.route('**/*', (route) => {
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
      page.waitForResponse((r) => new URL(r.url()).pathname === '/api/system/auth/login'),
      page.getByRole('button', { name: '登录', exact: true }).click(),
    ]);
    assert.equal(response.status(), 200);
    const token = (await response.json()).data.accessToken;
    await page.getByRole('heading', { name: '车间工作台', exact: true }).waitFor();
    return token;
  }
  const administrator = await browser.newPage({ viewport: { width: 1440, height: 900 } });
  await protect(administrator);
  report.stage = 'administrator-login';
  const token = await login(administrator, adminName, (await readFile(passwordFile, 'utf8')).trim());
  const headers = { Authorization: `Bearer ${token}` };
  async function adminApi(method, path, body, workflowVersion) {
    const response = await administrator.request.fetch(new URL(path, base).href, { method, headers: workflowVersion === undefined ? headers : { ...headers, 'X-Workshop-Context-Version': String(workflowVersion) }, data: body });
    assert.equal(response.status(), 200);
    return (await response.json()).data;
  }
  report.stage = 'reference-fixtures';
  const stamp = Date.now();
  const workshop = await adminApi('POST', 'api/system/workshops', { name: `审批验证车间-${stamp}` });
  const identity = await adminApi('GET', 'api/system/auth/user');
  await adminApi('POST', `api/system/users/${identity.userId}/workshops`, { workshopIds: [workshop.id] });
  const current = await adminApi('GET', 'api/system/context');
  const scope = await adminApi('POST', 'api/system/context/switch', { workshopId: workshop.id, expectedVersion: current.version });
  const roleName = `审批组-${stamp}`;
  const role = await adminApi('POST', 'api/system/roles', { roleKey: `approval-${stamp}`, name: roleName, enabled: true, expectedVersion: 0, permissions: ['wf:instance:read', 'wf:task:process', 'wf:task:transfer'] });
  const workerName = `approval-${stamp}`, workerPassword = `Local-browser-${stamp}-fixture`;
  const worker = await adminApi('POST', 'api/system/users', { username: workerName, displayName: '审批验收人员', password: workerPassword, workshopIds: [workshop.id] });
  await adminApi('POST', `api/system/users/${worker.id}/roles`, { roleIds: [role.id], expectedVersion: worker.version });
  await administrator.goto(new URL('#/workflow/center', base).href);
  await administrator.getByRole('heading', { name: '审批中心', exact: true }).waitFor();
  const tab = (label) => administrator.locator('.n-tabs-tab').filter({ hasText: new RegExp(`^${label}$`) });
  await tab('流程定义').click();
  report.stage = 'create-definition';
  await administrator.getByRole('button', { name: '新增流程定义', exact: true }).click();
  const dialog = administrator.locator('.workflow-definition-dialog');
  const definitionName = `审批流程-${stamp}`, businessType = `UI_${stamp}`;
  await dialog.getByPlaceholder('请输入流程名称').fill(definitionName);
  await dialog.getByPlaceholder('填写对应业务类型编码').fill(businessType);
  await dialog.getByPlaceholder('请输入节点名称').fill('首节点');
  const group = dialog.locator('.workflow-node-editor .n-select').first();
  await group.click(); await group.locator('input').fill(roleName);
  await administrator.locator('.n-base-select-option').filter({ hasText: roleName }).click();
  await dialog.locator('.n-card-header').click();
  const [created] = await Promise.all([
    administrator.waitForResponse((r) => new URL(r.url()).pathname === '/api/workflow/definitions' && r.request().method() === 'POST'),
    dialog.getByRole('button', { name: '保存流程定义', exact: true }).click(),
  ]);
  assert.equal(created.status(), 200); const original = (await created.json()).data;
  await dialog.waitFor({ state: 'hidden' });
  await administrator.getByPlaceholder('输入查询条件').fill(businessType);
  await administrator.getByRole('button', { name: '查询', exact: true }).click();
  const row = administrator.locator('.vxe-body--row').filter({ hasText: businessType });
  await row.waitFor();
  report.stage = 'new-revision';
  await row.getByRole('button', { name: '编辑新修订', exact: true }).click();
  await dialog.getByPlaceholder('请输入流程名称').fill(`${definitionName}-修订`);
  const [updated] = await Promise.all([
    administrator.waitForResponse((r) => new URL(r.url()).pathname.startsWith('/api/workflow/definitions/') && r.request().method() === 'PUT'),
    dialog.getByRole('button', { name: '保存新修订', exact: true }).click(),
  ]);
  assert.equal(updated.status(), 200); const revised = (await updated.json()).data;
  assert.notEqual(revised.id, original.id); assert.equal(revised.revision, original.revision + 1);
  await dialog.waitFor({ state: 'hidden' }); await row.filter({ hasText: `${definitionName}-修订` }).waitFor();
  const latest = await adminApi('GET', `api/workflow/definitions?query=${businessType}&page=1&pageSize=20`, undefined, scope.version);
  assert.equal(latest.total, 1); assert.equal(latest.items[0].id, revised.id);
  const references = await adminApi('GET', `api/workflow/groups?query=${encodeURIComponent(roleName)}`, undefined, scope.version);
  assert(references.some((item) => item.id === role.id && item.members.some((member) => member.id === worker.id)));
  report.real_role_reference_and_definition_revision = true;
  report.stage = 'empty-task-pages';
  for (const [label, message] of [['我的待办', '暂无待处理审批；业务单据提交后将在这里显示'], ['我发起的', '尚无我发起的审批；请从对应业务单据提交'], ['我的已办', '暂无已处理审批']]) {
    await tab(label).click(); await administrator.getByText(message, { exact: true }).waitFor();
    assert.equal(await administrator.getByRole('button', { name: '发起审批', exact: true }).count(), 0);
    assert.equal(await administrator.getByRole('button', { name: '撤回', exact: true }).count(), 0);
  }
  report.empty_workflow_pages_without_fake_business = true;
  report.stage = 'approver-visibility';
  const readerContext = await browser.newContext({ viewport: { width: 1366, height: 768 } });
  const reader = await readerContext.newPage(); await protect(reader);
  const readerToken = await login(reader, workerName, workerPassword);
  const readerHeaders = { Authorization: `Bearer ${readerToken}` };
  let response = await reader.request.get(new URL('api/system/context', base).href, { headers: readerHeaders }); assert.equal(response.status(), 200);
  const readerScope = (await response.json()).data;
  response = await reader.request.post(new URL('api/system/context/switch', base).href, { headers: readerHeaders, data: { workshopId: workshop.id, expectedVersion: readerScope.version } }); assert.equal(response.status(), 200);
  await reader.goto(new URL('#/workflow/center', base).href);
  await reader.getByText('暂无待处理审批；业务单据提交后将在这里显示', { exact: true }).waitFor();
  assert.equal(await reader.locator('.n-tabs-tab').filter({ hasText: /^流程定义$/ }).count(), 0);
  assert.equal(await reader.getByRole('button', { name: '新增流程定义', exact: true }).count(), 0);
  await reader.screenshot({ path: resolve(out, 'approver-empty.png'), fullPage: true, animations: 'disabled' });
  report.approver_task_access_without_definition_management = true;
  report.stage = 'desktop-layouts'; report.desktop_layouts = [];
  await tab('流程定义').click();
  await administrator.getByPlaceholder('输入查询条件').fill(businessType);
  await administrator.getByRole('button', { name: '查询', exact: true }).click(); await row.waitFor();
  for (const [width, height] of [[1920, 1080], [1440, 900], [1366, 768]]) {
    await administrator.setViewportSize({ width, height });
    await administrator.waitForFunction(() => {
      const footer = document.querySelector('.workflow-card .erp-pagination')?.getBoundingClientRect();
      const table = document.querySelector('.workflow-card .vxe-table--body-wrapper')?.getBoundingClientRect();
      return footer && table && document.documentElement.scrollWidth <= innerWidth && footer.bottom <= innerHeight + 1 && table.bottom <= footer.top + 1;
    });
    const measurement = await administrator.evaluate(() => {
      const footer = document.querySelector('.workflow-card .erp-pagination').getBoundingClientRect();
      const table = document.querySelector('.workflow-card .vxe-table--body-wrapper').getBoundingClientRect();
      return { width: innerWidth, height: innerHeight, document_width: document.documentElement.scrollWidth, footer_top: footer.top, footer_bottom: footer.bottom, table_bottom: table.bottom };
    });
    report.desktop_layouts.push(measurement);
    await administrator.screenshot({ path: resolve(out, `workflow-${width}x${height}.png`), fullPage: true, animations: 'disabled' });
  }
  assert.equal(external, 0); assert.equal(errors, 0);
  report.external_requests = external; report.page_errors = errors;
  report.no_business_instance_created = true;
  report.task_actions_not_exercised_in_browser = true;
  report.passed = true; report.stage = 'complete';
} catch (error) {
  report.failure_type = error.name;
  const reason = error.message?.match(/strict mode violation|Timeout [0-9]+ms exceeded|net::ERR_[A-Z_]+|Cannot read properties of null/);
  if (reason) report.failure_reason = reason[0];
} finally {
  if (browser) await browser.close();
  await writeFile(resolve(out, 'verification.json'), JSON.stringify(report, null, 2) + '\n');
  console.log(JSON.stringify(report));
}
if (!report.passed) process.exitCode = 1;
