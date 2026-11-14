import { test, expect } from "@playwright/test";
import type { Page } from "@playwright/test";
import { readFileSync, mkdirSync } from "node:fs";
import { resolve } from "node:path";

const root = resolve(import.meta.dirname, "../../..");
const env = Object.fromEntries(
  readFileSync(resolve(root, ".local/runtime.env"), "utf8")
    .split("\n")
    .filter((line) => line.includes("="))
    .map((line) => [line.slice(0, line.indexOf("=")), line.slice(line.indexOf("=") + 1)]),
);
async function login(page: Page, username: string) {
  await page.goto("/");
  await page.getByPlaceholder("输入技术验证账号").fill(username);
  await page.getByPlaceholder("输入环境中配置的密码").fill(env.MES_TECHNICAL_PASSWORD!);
  await page.getByRole("button", { name: "登录", exact: true }).click();
  await expect(page.getByRole("heading", { name: "技术验证记录", exact: true })).toBeVisible();
}

test("required login fields reject submission without sending a login command", async ({
  page,
}) => {
  let loginCommands = 0;
  page.on("request", (request) => {
    if (request.method() === "POST" && new URL(request.url()).pathname === "/api/auth/login")
      loginCommands++;
  });
  await page.goto("/");
  await page.getByRole("button", { name: "登录", exact: true }).click();
  await expect(page.getByText("请输入账号", { exact: true })).toBeVisible();
  await expect(page.getByText("请输入密码", { exact: true })).toBeVisible();
  expect(loginCommands).toBe(0);
  await page.getByPlaceholder("输入技术验证账号").fill("validator");
  await page.getByRole("button", { name: "登录", exact: true }).click();
  await expect(page.getByText("请输入账号", { exact: true })).toHaveCount(0);
  await expect(page.getByText("请输入密码", { exact: true })).toBeVisible();
  expect(loginCommands).toBe(0);
});

test("the application entry does not load template analytics", async ({ page }) => {
  let analyticsRequests = 0;
  await page.route("https://hm.baidu.com/**", async (route) => {
    analyticsRequests++;
    await route.abort();
  });
  await page.addInitScript(() => {
    Object.defineProperty(window, "_VBEN_ADMIN_PRO_APP_CONF_", { value: {}, configurable: true });
  });
  await page.goto("/");
  await expect(page.getByPlaceholder("输入技术验证账号")).toBeVisible();
  expect(analyticsRequests).toBe(0);
});

test("login, create, search, edit and inspect audit", async ({ page }) => {
  await login(page, "validator");
  const title = `端到端验证-${Date.now()}`;
  await page.getByRole("button", { name: "新增记录", exact: true }).click();
  await page.locator(".record-dialog input").fill(title);
  await page.locator(".record-dialog textarea").fill("技术验证，不含生产数据");
  await page.getByRole("button", { name: "保存", exact: true }).click();
  await expect(page.locator(".record-dialog")).toHaveCount(0);
  await page.getByPlaceholder("按标题查询").fill(title);
  await page.getByRole("button", { name: "搜索", exact: true }).click();
  await expect(page.getByText(title, { exact: true })).toBeVisible();
  await page.getByRole("button", { name: "修改", exact: true }).click();
  await page.locator(".record-dialog textarea").fill("已修改");
  await page.getByRole("button", { name: "保存", exact: true }).click();
  await expect(page.locator(".record-dialog")).toHaveCount(0);
  await page.getByRole("button", { name: "详情", exact: true }).click();
  await expect(page.getByText("CREATE · 1001", { exact: false })).toBeVisible();
  await expect(page.getByText("UPDATE · 1001", { exact: false })).toBeVisible();
});

test("table headers sort the real backend results in both directions", async ({ page }) => {
  await login(page, "validator");
  const prefix = `真实排序-${Date.now()}-`;
  for (const suffix of ["B", "Z", "A"]) {
    await page.getByRole("button", { name: "新增记录", exact: true }).click();
    await page.locator(".record-dialog input").fill(prefix + suffix);
    await page.getByRole("button", { name: "保存", exact: true }).click();
    await expect(page.locator(".record-dialog")).toHaveCount(0);
  }
  await page.getByPlaceholder("按标题查询").fill(prefix);
  await page.getByRole("button", { name: "搜索", exact: true }).click();
  const header = page.locator(".vxe-table--main-wrapper .vxe-header--column")
    .filter({ has: page.locator(".vxe-cell--title", { hasText: /^标题$/ }) });
  const titles = page.locator(".vxe-table--main-wrapper .vxe-body--row td")
    .filter({ hasText: prefix });
  await header.locator(".vxe-sort--asc-btn").click();
  await expect(titles).toHaveText([prefix + "A", prefix + "B", prefix + "Z"]);
  await header.locator(".vxe-sort--desc-btn").click();
  await expect(titles).toHaveText([prefix + "Z", prefix + "B", prefix + "A"]);
});

test("read-only role has no write action and empty search has recovery", async ({ page }) => {
  await login(page, "reader");
  await expect(page.getByRole("button", { name: "新增记录", exact: true })).toHaveCount(0);
  await page.getByPlaceholder("按标题查询").fill(`不存在-${Date.now()}`);
  await page.getByRole("button", { name: "搜索", exact: true }).click();
  await expect(page.getByText("没有符合条件的记录")).toBeVisible();
  await page.getByRole("button", { name: "清除查询条件", exact: true }).click();
  await expect(page.getByPlaceholder("按标题查询")).toHaveValue("");
});

for (const [width, height] of [
  [1920, 1080],
  [1440, 900],
  [1366, 768],
]) {
  test(`desktop ${width}x${height}`, async ({ page }) => {
    await page.setViewportSize({ width: width!, height: height! });
    await login(page, "validator");
    await expect(page.locator(".erp-pagination")).toBeVisible();
    await page.waitForTimeout(500);
    const pagination = await page.locator(".erp-pagination").boundingBox();
    expect(pagination!.y + pagination!.height).toBeLessThanOrEqual(height!);
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(
      true,
    );
    mkdirSync(resolve(root, ".local/screenshots"), { recursive: true });
    await page.screenshot({
      path: resolve(root, `.local/screenshots/technical-${width}x${height}.png`),
      fullPage: true,
    });
  });
}

// Controlled response ordering verifies the UI independently of network timing.
for (const staleStatus of [200, 500]) {
  test(`newer search survives a stale HTTP ${staleStatus} response`, async ({ page }) => {
    let release!: () => void;
    let markStarted!: () => void;
    const held = new Promise<void>((resolve) => {
      release = resolve;
    });
    const started = new Promise<void>((resolve) => {
      markStarted = resolve;
    });
    const record = (title: string) => ({
      id: "900001",
      title,
      description: "请求乱序测试",
      version: 0,
    });
    await page.route("**/api/technical/records?**", async (route) => {
      const query = new URL(route.request().url()).searchParams.get("query");
      if (query === "slow-request") {
        markStarted();
        await held;
        await route.fulfill({
          status: staleStatus,
          json:
            staleStatus === 200
              ? { code: 0, data: { items: [record("过期查询结果")], total: 1 } }
              : { code: 500, message: "过期请求错误" },
        });
      } else {
        await route.fulfill({
          json: {
            code: 0,
            data: {
              items: [record(query === "latest-request" ? "最新查询结果" : "初始结果")],
              total: 1,
            },
          },
        });
      }
    });
    try {
      await login(page, "validator");
      await page.getByPlaceholder("按标题查询").fill("slow-request");
      await page
        .locator("form.erp-search")
        .evaluate((form) => (form as HTMLFormElement).requestSubmit());
      await started;
      await page.getByPlaceholder("按标题查询").fill("latest-request");
      await page
        .locator("form.erp-search")
        .evaluate((form) => (form as HTMLFormElement).requestSubmit());
      await expect(page.getByText("最新查询结果", { exact: true })).toBeVisible();
      const response = page.waitForResponse(
        (r) => new URL(r.url()).searchParams.get("query") === "slow-request",
      );
      release();
      await (await response).finished();
      await page.waitForLoadState("networkidle");
      await expect(page.getByText("最新查询结果", { exact: true })).toBeVisible();
      await expect(page.getByText("过期查询结果", { exact: true })).toHaveCount(0);
      await expect(page.getByText("过期请求错误", { exact: true })).toHaveCount(0);
    } finally {
      release();
    }
  });
}

test("a previous drawer request cannot overwrite the current record audit", async ({ page }) => {
  let release!: () => void;
  let markStarted!: () => void;
  const held = new Promise<void>((resolve) => {
    release = resolve;
  });
  const started = new Promise<void>((resolve) => {
    markStarted = resolve;
  });
  await page.route("**/api/technical/records?**", async (route) => {
    await route.fulfill({
      json: {
        code: 0,
        data: {
          items: [
            { id: "900001", title: "第一条请求记录", version: 0 },
            { id: "900002", title: "第二条请求记录", version: 0 },
          ],
          total: 2,
        },
      },
    });
  });
  await page.route("**/api/technical/records/*/audit", async (route) => {
    const first = route.request().url().includes("/900001/");
    if (first) {
      markStarted();
      await held;
    }
    await route.fulfill({
      json: {
        code: 0,
        data: [{ id: first ? "1" : "2", action: "CREATE", actorId: first ? "111" : "222" }],
      },
    });
  });
  try {
    await login(page, "validator");
    await page.getByRole("button", { name: "详情", exact: true }).nth(0).click();
    await started;
    await page.locator(".n-drawer-header__close").click();
    await expect(page.locator(".n-drawer")).toHaveCount(0);
    await page.getByRole("button", { name: "详情", exact: true }).nth(1).click();
    await expect(page.getByText("CREATE · 222", { exact: false })).toBeVisible();
    const response = page.waitForResponse((r) => r.url().includes("/900001/audit"));
    release();
    await (await response).finished();
    await page.waitForLoadState("networkidle");
    await expect(page.getByText("CREATE · 222", { exact: false })).toBeVisible();
    await expect(page.getByText("CREATE · 111", { exact: false })).toHaveCount(0);
  } finally {
    release();
  }
});
