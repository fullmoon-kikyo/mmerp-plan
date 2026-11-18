// UI command semantics with explicit synthetic workflow responses; backend transactions are tested separately in PostgreSQL.
import { chromium } from 'playwright';
import { readFile, mkdir, writeFile } from 'node:fs/promises';
import { resolve } from 'node:path';
import assert from 'node:assert/strict';
const base = process.env.MMERP_SYSTEM_URL ?? 'http://127.0.0.1:5888/';
const out = resolve(process.env.MMERP_SYSTEM_OUTPUT ?? '.local/s1-03/action-ui');
await mkdir(out, { recursive: true });
const report = { passed: false, stage: 'login', synthetic_workflow_api: true, backend_transaction_test: false };
let browser;
try {
  assert(['localhost', '127.0.0.1'].includes(new URL(base).hostname));
  browser = await chromium.launch();
  const page = await browser.newPage({ viewport: { width: 1440, height: 900 } });
  let external = 0, errors = 0;
  page.on('pageerror', () => errors++);
  await page.route('**/*', (route) => {
    const url = new URL(route.request().url());
    if (['http:', 'https:'].includes(url.protocol) && url.origin !== new URL(base).origin) { external++; return route.abort(); }
    return route.continue();
  });
  await page.goto(new URL('#/auth/system-login', base).href);
  await page.getByPlaceholder('输入登录名').fill(process.env.MMERP_SYSTEM_ADMIN ?? 'local-admin');
  await page.getByPlaceholder('输入密码', { exact: true }).fill((await readFile(process.env.MMERP_SYSTEM_PASSWORD_FILE ?? '.local/s1-01/admin/password', 'utf8')).trim());
  const [login] = await Promise.all([page.waitForResponse((r) => new URL(r.url()).pathname === '/api/system/auth/login'), page.getByRole('button', { name: '登录', exact: true }).click()]);
  assert.equal(login.status(), 200); const token = (await login.json()).data.accessToken;
  await page.getByRole('heading', { name: '车间工作台', exact: true }).waitFor();
  const headers = { Authorization: `Bearer ${token}` };
  async function api(method, path, data) { const r = await page.request.fetch(new URL(path, base).href, { method, headers, data }); assert.equal(r.status(), 200); return (await r.json()).data; }
  const actor = await api('GET', 'api/system/auth/user');
  const workshop = await api('POST', 'api/system/workshops', { name: `界面动作夹具-${Date.now()}` });
  await api('POST', `api/system/users/${actor.userId}/workshops`, { workshopIds: [workshop.id] });
  const context = await api('GET', 'api/system/context');
  const scope = await api('POST', 'api/system/context/switch', { workshopId: workshop.id, expectedVersion: context.version });
  const current = { id: actor.userId, username: actor.username, name: actor.realName }, peer = { id: '999001', username: 'synthetic-peer', name: '界面夹具接收人' };
  let mode = 'APPROVE', calls = [], failOnce = true, status = 'PENDING';
  const task = () => ({ id: '700001', instanceId: '800001', nodeKey: 'N1', nodeName: '界面测试节点', assigneeId: current.id, assigneeName: current.name, status, version: status === 'PENDING' ? 0 : 1, summary: '明确标记的UI响应夹具', businessType: 'SYNTHETIC_UI', createdAt: '2026-11-15T00:00:00Z' });
  const detail = () => ({ instance: { id: '800001', businessType: 'SYNTHETIC_UI', businessId: '900001', summary: '明确标记的UI响应夹具', status: status === 'APPROVED' ? 'APPROVED' : status === 'REJECTED' ? 'REJECTED' : 'IN_PROGRESS', currentNode: 0, definitionRevision: 1, version: status === 'PENDING' ? 0 : 1 }, snapshot: { schemaVersion: 1, definitionId: '600001', revision: 1, name: 'UI夹具流程', nodes: [{ key: 'N1', name: '界面测试节点', roleId: '500001', roleName: 'UI夹具组', mode: 'ANY', members: [current, peer], selected: [current] }] }, tasks: [task()], records: [], canProcessTaskIds: status === 'PENDING' ? ['700001'] : [], canTransferTaskIds: status === 'PENDING' ? ['700001'] : [] });
  await page.route('**/api/workflow/**', async (route) => {
    const req = route.request(), url = new URL(req.url());
    assert.equal(req.headers()['x-workshop-context-version'], String(scope.version));
    let data;
    if (url.pathname === '/api/workflow/tasks') data = { items: status === 'PENDING' ? [task()] : [], total: status === 'PENDING' ? 1 : 0, page: 1, pageSize: 20 };
    else if (url.pathname === '/api/workflow/instances/800001') data = detail();
    else if (url.pathname === '/api/workflow/tasks/700001/actions') {
      const body = req.postDataJSON(); calls.push(body);
      if (mode === 'CONFLICT') return route.fulfill({ status: 409, json: { code: 409, message: '任务已变化，请刷新' } });
      if (mode === 'APPROVE' && failOnce) { failOnce = false; return route.fulfill({ status: 503, json: { code: 503, message: '受控界面失败，请重试' } }); }
      status = body.action === 'TRANSFER' ? 'TRANSFERRED' : body.action === 'REJECT' ? 'REJECTED' : 'APPROVED';
      data = { instanceId: '800001', taskId: '700001', status: status === 'TRANSFERRED' ? 'IN_PROGRESS' : status, version: 1 };
    } else throw new Error('Unexpected synthetic API route');
    return route.fulfill({ json: { code: 0, message: 'ok', data } });
  });
  for (const scenario of ['APPROVE', 'REJECT', 'TRANSFER', 'CONFLICT']) {
    report.stage = scenario; mode = scenario; status = 'PENDING'; calls = [];
    await page.goto(new URL('#/workflow/center', base).href);
    await page.reload();
    await page.locator('.vxe-body--row').filter({ hasText: '明确标记的UI响应夹具' }).getByRole('button', { name: '查看并处理', exact: true }).click();
    const drawer = page.locator('.n-drawer');
    const action = scenario === 'CONFLICT' ? '通过' : scenario === 'APPROVE' ? '通过' : scenario === 'REJECT' ? '驳回' : '转办';
    await drawer.getByRole('button', { name: action, exact: true }).click();
    const dialog = page.locator('.workflow-action-dialog');
    if (scenario === 'REJECT') {
      await dialog.getByRole('button', { name: '确认驳回', exact: true }).click();
      await dialog.getByText('请填写驳回原因', { exact: true }).waitFor(); assert.equal(calls.length, 0);
    }
    await dialog.getByPlaceholder('请输入处理意见').fill('UI夹具意见');
    if (scenario === 'TRANSFER') {
      await dialog.locator('.n-select').click();
      await page.locator('.n-base-select-option').filter({ hasText: peer.name }).click();
    }
    await dialog.getByRole('button', { name: `确认${action}`, exact: true }).click();
    if (scenario === 'APPROVE') {
      await dialog.getByText('受控界面失败，请重试', { exact: true }).waitFor();
      assert.equal(await dialog.locator('textarea').inputValue(), 'UI夹具意见');
      await dialog.getByRole('button', { name: '确认通过', exact: true }).click();
      await dialog.waitFor({ state: 'hidden' }); assert.equal(calls.length, 2); assert.equal(calls[0].requestKey, calls[1].requestKey);
      report.retry_preserves_opinion_and_idempotency_key = true;
    } else if (scenario === 'CONFLICT') {
      await dialog.getByRole('alert').filter({ hasText: '任务已变化，请刷新' }).waitFor();
      assert(await dialog.getByRole('button', { name: '确认通过', exact: true }).isDisabled()); assert.equal(calls.length, 1);
      await dialog.getByRole('button', { name: '关闭并刷新', exact: true }).click();
      await dialog.waitFor({ state: 'hidden' }); assert.equal(calls.length, 1); report.conflict_requires_refresh_without_replay = true;
    } else { await dialog.waitFor({ state: 'hidden' }); assert.equal(calls.length, 1); }
    if (scenario === 'TRANSFER') { assert.equal(calls[0].transferToUserId, peer.id); report.transfer_uses_frozen_member_id = true; }
    for (const body of calls) { assert.equal(body.expectedVersion, 0); assert(body.requestKey.match(/^[0-9a-f-]{36}$/)); }
  }
  assert.equal(external, 0); assert.equal(errors, 0);
  report.external_requests = external; report.page_errors = errors; report.reject_requires_comment_before_network = true; report.passed = true; report.stage = 'complete';
} catch (error) {
  report.failure_type = error.name;
  const match = error.message?.match(/strict mode violation|Timeout [0-9]+ms exceeded|net::ERR_[A-Z_]+/);
  if (match) report.failure_reason = match[0];
} finally {
  if (browser) await browser.close();
  await writeFile(resolve(out, 'verification.json'), JSON.stringify(report, null, 2) + '\n'); console.log(JSON.stringify(report));
}
if (!report.passed) process.exitCode = 1;
