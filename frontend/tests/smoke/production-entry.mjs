import assert from 'node:assert/strict';
import { chromium } from 'playwright';

// Start the built app on this local port before running this smoke check.
const browser = await chromium.launch({ headless: true });
try {
  const page = await browser.newPage();
  const errors = [];
  let analyticsRequests = 0;
  page.on('pageerror', (error) => errors.push(error.message));
  await page.route('https://hm.baidu.com/**', async (route) => {
    analyticsRequests++;
    await route.abort();
  });
  await page.goto('http://127.0.0.1:5892/', { waitUntil: 'networkidle' });
  await page.getByPlaceholder('输入技术验证账号').waitFor();
  await page.getByRole('button', { name: '登录', exact: true }).click();
  await page.getByText('请输入账号', { exact: true }).waitFor();
  await page.getByText('请输入密码', { exact: true }).waitFor();
  assert.deepEqual(errors, [], 'The built login page must render and validate without runtime errors');
  assert.equal(analyticsRequests, 0, 'The built entry must not load removed template analytics');
  console.log(JSON.stringify({ production_entry: 'passed', required_fields: 'passed', page_errors: 0, analytics_requests: 0 }));
} finally {
  await browser.close();
}
