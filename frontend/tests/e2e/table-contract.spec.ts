import { expect, test } from "@playwright/test";
import type { Page } from "@playwright/test";

// Browser/component contract tests deliberately use synthetic responses. Server
// sorting, permission and workshop enforcement have separate integration tests.
async function installFixture(page: Page) {
  const requests: URLSearchParams[] = [];
  await page.route("**/api/**", async (route) => {
    const url = new URL(route.request().url());
    // Vite also serves source modules below /src/api/. Only intercept API
    // requests at the application root, never those JavaScript modules.
    if (!url.pathname.startsWith("/api/")) {
      await route.continue();
      return;
    }
    let data: unknown;
    switch (url.pathname) {
      case "/api/auth/login":
        data = { accessToken: "browser-fixture-not-a-real-token" };
        break;
      case "/api/auth/user":
        data = {
          userId: "1001", username: "fixture", realName: "表格契约样例",
          roles: ["technical"], homePath: "/technical-validation",
        };
        break;
      case "/api/auth/codes":
        data = ["tech:record:read"];
        break;
      case "/api/technical/records": {
        requests.push(url.searchParams);
        const pageNumber = Number(url.searchParams.get("page") ?? 1);
        // Deliberately contradict title/id ascending order. The component must
        // show the server response unchanged instead of sorting the page again.
        data = {
          total: 60, page: pageNumber, pageSize: 20,
          items: [
            { id: String(pageNumber * 100 + 3), title: "Z-服务器首行", description: "固定样例", version: 0, updatedAt: "2026-11-12T02:00:00Z" },
            { id: String(pageNumber * 100 + 1), title: "A-服务器次行", description: "固定样例", version: 0, updatedAt: "2026-11-12T01:00:00Z" },
          ],
        };
        break;
      }
      default:
        await route.fulfill({ status: 404, json: { code: 404, message: "未定义的测试接口" } });
        return;
    }
    await route.fulfill({ json: { code: 0, message: "success", data } });
  });
  await page.goto("/");
  await page.getByPlaceholder("输入技术验证账号").fill("fixture");
  await page.getByPlaceholder("输入环境中配置的密码").fill("synthetic-fixture-input");
  await page.getByRole("button", { name: "登录", exact: true }).click();
  await expect(page.getByRole("heading", { name: "技术验证记录", exact: true })).toBeVisible();
  await expect(page.getByText("Z-服务器首行", { exact: true }).first()).toBeVisible();
  return requests;
}

function header(page: Page, title: string) {
  return page.locator(".vxe-table--main-wrapper .vxe-header--column")
    .filter({ has: page.locator(".vxe-cell--title", { hasText: title }) }).first();
}

test("table sorting requests the server, resets the page, and preserves response order", async ({ page }) => {
  const requests = await installFixture(page);
  await page.locator(".erp-pagination .n-pagination-item").filter({ hasText: /^2$/ }).click();
  await expect.poll(() => requests.at(-1)?.get("page")).toBe("2");
  await header(page, "标题").locator(".vxe-sort--asc-btn").click();
  await expect.poll(() => [requests.at(-1)?.get("sortBy"), requests.at(-1)?.get("sortDirection"), requests.at(-1)?.get("page")])
    .toEqual(["title", "asc", "1"]);
  const titleCells = page.locator(".vxe-table--main-wrapper .vxe-body--row").locator("td").filter({ hasText: /服务器(首|次)行/ });
  await expect(titleCells).toHaveText(["Z-服务器首行", "A-服务器次行"]);
  await page.locator(".erp-pagination .n-pagination-item").filter({ hasText: /^2$/ }).click();
  await expect.poll(() => [requests.at(-1)?.get("page"), requests.at(-1)?.get("sortBy"), requests.at(-1)?.get("sortDirection")])
    .toEqual(["2", "title", "asc"]);
  await expect(header(page, "标题").locator(".vxe-sort--asc-btn")).toHaveClass(/sort--active/);
  await page.getByPlaceholder("按标题查询").fill("服务器");
  await page.getByRole("button", { name: "搜索", exact: true }).click();
  await expect.poll(() => [requests.at(-1)?.get("query"), requests.at(-1)?.get("sortBy"), requests.at(-1)?.get("sortDirection"), requests.at(-1)?.get("page")])
    .toEqual(["服务器", "title", "asc", "1"]);
  await expect(header(page, "标题").locator(".vxe-sort--asc-btn")).toHaveClass(/sort--active/);
  await page.getByRole("button", { name: "重置", exact: true }).click();
  await expect.poll(() => [requests.at(-1)?.get("query"), requests.at(-1)?.get("sortBy"), requests.at(-1)?.get("sortDirection"), requests.at(-1)?.get("page")])
    .toEqual(["", "id", "desc", "1"]);
  await expect(header(page, "编号").locator(".vxe-sort--desc-btn")).toHaveClass(/sort--active/);
  const beforeClear = requests.length;
  await header(page, "编号").locator(".vxe-sort--desc-btn").click();
  await expect.poll(() => requests.length).toBeGreaterThan(beforeClear);
  await expect(header(page, "编号").locator(".vxe-sort--desc-btn")).toHaveClass(/sort--active/);
});

test("timestamp display column maps to API updatedAt and clearing sorting restores the default", async ({ page }) => {
  const requests = await installFixture(page);
  const descending = header(page, "更新时间").locator(".vxe-sort--desc-btn");
  await descending.click();
  await expect.poll(() => [requests.at(-1)?.get("sortBy"), requests.at(-1)?.get("sortDirection")])
    .toEqual(["updatedAt", "desc"]);
  await descending.click();
  await expect.poll(() => [requests.at(-1)?.get("sortBy"), requests.at(-1)?.get("sortDirection")])
    .toEqual(["id", "desc"]);
  await expect(header(page, "编号").locator(".vxe-sort--desc-btn")).toHaveClass(/sort--active/);
});

test("selection count and actual checkbox state clear when server rows are replaced", async ({ page }) => {
  await installFixture(page);
  const firstCheckbox = page.locator(".vxe-table--main-wrapper .vxe-body--row .vxe-cell--checkbox").first();
  await firstCheckbox.click();
  await expect(page.getByText("已选 1 项", { exact: false })).toBeVisible();
  await expect(firstCheckbox).toHaveClass(/is--checked/);
  await page.getByRole("button", { name: "刷新", exact: true }).click();
  await expect(page.getByText("已选 1 项", { exact: false })).toHaveCount(0);
  await expect(firstCheckbox).not.toHaveClass(/is--checked/);
});

test("selection and action columns stay fixed and a hidden column is restored from settings", async ({ page }) => {
  await page.setViewportSize({ width: 1366, height: 768 });
  await installFixture(page);
  // A table fitting the viewport does not render fixed-column copies. Widen a
  // real column through its resize handle, then verify a real horizontal scroll.
  const descriptionWidth = (await header(page, "说明").boundingBox())!.width;
  const resizeHandle = await header(page, "说明").locator(".vxe-cell--col-resizable").boundingBox();
  await page.mouse.move(resizeHandle!.x + resizeHandle!.width / 2, resizeHandle!.y + resizeHandle!.height / 2);
  await page.mouse.down();
  await page.mouse.move(resizeHandle!.x + 350, resizeHandle!.y + resizeHandle!.height / 2, { steps: 8 });
  await page.mouse.up();
  await expect.poll(async () => (await header(page, "说明").boundingBox())!.width).toBeGreaterThan(descriptionWidth + 200);
  const fixedSelection = page.locator(".vxe-table--fixed-left-wrapper .vxe-cell--checkbox").first();
  const fixedAction = page.locator(".vxe-table--fixed-right-wrapper").getByRole("button", { name: "详情", exact: true }).first();
  await expect(fixedSelection).toBeVisible();
  await expect(fixedAction).toBeVisible();
  const leftBeforeScroll = (await fixedSelection.boundingBox())!.x;
  const rightBeforeScroll = (await fixedAction.boundingBox())!.x;
  const scrollOffset = await page.locator(".vxe-table--main-wrapper .vxe-table--body-inner-wrapper").evaluate((element) => {
    element.scrollLeft = element.scrollWidth;
    element.dispatchEvent(new Event("scroll"));
    return element.scrollLeft;
  });
  expect(scrollOffset).toBeGreaterThan(0);
  await expect.poll(async () => Math.abs((await fixedSelection.boundingBox())!.x - leftBeforeScroll)).toBeLessThan(2);
  await expect.poll(async () => Math.abs((await fixedAction.boundingBox())!.x - rightBeforeScroll)).toBeLessThan(2);
  const settings = page.getByRole("button", { name: "列设置", exact: true });
  await expect(settings).toBeVisible();
  await settings.click();
  const descriptionSetting = page.locator(".vxe-table-custom--body .vxe-table-custom--option").filter({ hasText: /^说明$/ }).locator(".vxe-table-custom--checkbox-option");
  await descriptionSetting.click();
  await page.getByRole("button", { name: "确认", exact: true }).click();
  await expect(header(page, "说明")).toHaveCount(0);
  await page.reload();
  await expect(page.getByText("Z-服务器首行", { exact: true }).first()).toBeVisible();
  await expect(header(page, "说明")).toHaveCount(0);
  await settings.click();
  await descriptionSetting.click();
  await page.getByRole("button", { name: "确认", exact: true }).click();
  await expect(header(page, "说明")).toBeVisible();
});
