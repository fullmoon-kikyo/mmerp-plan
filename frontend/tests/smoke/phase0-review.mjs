import assert from 'node:assert/strict';
import { mkdir, readFile, writeFile } from 'node:fs/promises';
import { resolve } from 'node:path';
import { fileURLToPath } from 'node:url';
import { chromium } from 'playwright';

const root = fileURLToPath(new URL('../../../', import.meta.url));
const base = new URL(process.env.MMERP_SMOKE_BASE_URL ?? 'https://localhost:18443/');
const state = resolve(root, process.env.MMERP_SMOKE_STATE_DIR ?? '.local/stack');
const output = resolve(root, process.env.MMERP_REVIEW_OUTPUT_DIR ?? '.local/phase0-review');
const report = { passed: false, scope: 'stage0 local built frontend review', viewports: [] };
let browser;
await mkdir(output, { recursive: true });
try {
  assert(['localhost', '127.0.0.1'].includes(base.hostname));
  const password = (await readFile(resolve(state, 'secrets/MES_TECHNICAL_PASSWORD'), 'utf8')).trim();
  browser = await chromium.launch();
  for (const [width, height] of [[1920, 1080], [1440, 900], [1366, 768]]) {
    const context = await browser.newContext({ ignoreHTTPSErrors: true, viewport: { width, height } });
    const page = await context.newPage();
    let external = 0, errors = 0;
    page.on('pageerror', () => errors++);
    await page.route('**/*', (route) => {
      const url = new URL(route.request().url());
      if (['http:', 'https:'].includes(url.protocol) && url.origin !== base.origin) {
        external++; return route.abort();
      }
      return route.continue();
    });
    await page.goto(base.href);
    await page.getByPlaceholder('输入技术验证账号').fill('validator');
    await page.getByPlaceholder('输入环境中配置的密码').fill(password);
    await page.getByRole('button', { name: '登录', exact: true }).click();
    await page.getByRole('heading', { name: '技术验证记录', exact: true }).waitFor();
    await page.locator('.vxe-table--main-wrapper .vxe-body--row').first().waitFor();
    await page.evaluate(() => document.fonts.ready);
    // Wait for the existing layout transition, without recording login inputs.
    await page.waitForTimeout(300);
    const measured = await page.evaluate(() => {
      const style = getComputedStyle(document.documentElement);
      const rect = (selector) => {
        const r = document.querySelector(selector).getBoundingClientRect();
        return { x: r.x, y: r.y, width: r.width, height: r.height, bottom: r.bottom, right: r.right };
      };
      return {
        horizontal_overflow: document.documentElement.scrollWidth > innerWidth,
        pagination: rect('.erp-pagination'),
        row: rect('.vxe-table--main-wrapper .vxe-body--row'),
        header: rect('.vxe-table--main-wrapper .vxe-header--row'),
        title_font: getComputedStyle(document.querySelector('.erp-page-shell h1')).fontSize,
        tokens: Object.fromEntries(['--erp-color-primary', '--erp-space-3', '--erp-page-padding', '--erp-font-size-title'].map((name) => [name, style.getPropertyValue(name).trim()])),
        local_svg_count: document.querySelectorAll('svg path').length,
      };
    });
    assert.equal(measured.horizontal_overflow, false);
    assert(measured.pagination.bottom <= height + 1);
    assert(Math.abs(measured.row.height - 48) <= 2);
    assert(Math.abs(measured.header.height - 40) <= 2);
    assert.equal(measured.title_font, '20px');
    assert.equal(measured.tokens['--erp-color-primary'].toLowerCase(), '#3986ff');
    assert.equal(measured.tokens['--erp-space-3'], '12px');
    assert.equal(measured.tokens['--erp-page-padding'], '12px');
    assert(measured.local_svg_count > 0);
    assert.equal(external, 0); assert.equal(errors, 0);
    await page.screenshot({ path: resolve(output, `technical-${width}x${height}.png`), fullPage: true });
    report.viewports.push({ width, height, ...measured, external_requests: external, page_errors: errors });
    await context.close();
  }
  report.passed = true;
} catch (error) {
  report.failure_type = error.name;
} finally {
  if (browser) await browser.close();
  await writeFile(resolve(output, 'review.json'), JSON.stringify(report, null, 2) + '\n');
  console.log(JSON.stringify(report));
}
if (!report.passed) process.exitCode = 1;
