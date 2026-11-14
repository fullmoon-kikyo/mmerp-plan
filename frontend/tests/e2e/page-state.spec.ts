import { expect, test } from "@playwright/test";
import type { Page, Route } from "@playwright/test";

const pageErrors = new WeakMap<Page, string[]>();
test.beforeEach(async ({ page }) => {
  const errors: string[] = [];
  pageErrors.set(page, errors);
  page.on("pageerror", (error) => errors.push(error.message));
});
test.afterEach(async ({ page }) => {
  expect(pageErrors.get(page), "unexpected browser exceptions").toEqual([]);
});

// These tests use synthetic identities and responses. Real SQL, workshop scope,
// authentication and transactions remain the responsibility of integration/E2E tests.
function deferred() {
  let release!: () => void;
  const promise = new Promise<void>((resolve) => { release = resolve; });
  return { promise, release };
}

type ListReply = (route: Route, parameters: URLSearchParams) => Promise<void>;
type SaveReply = (route: Route) => Promise<void>;

async function fixture(page: Page) {
  let username = "fixture-a";
  const requests: URLSearchParams[] = [];
  const listReplies: ListReply[] = [];
  const saveReplies: SaveReply[] = [];
  const saveMethods: string[] = [];
  let marker = "初次数据";
  let total = 140;
  async function list(route: Route, parameters: URLSearchParams) {
    const currentPage = Number(parameters.get("page") ?? 1);
    const pageSize = Number(parameters.get("pageSize") ?? 20);
    await route.fulfill({ json: { code: 0, data: {
      total, page: currentPage, pageSize,
      items: Array.from({ length: Math.min(pageSize, Math.max(0, total - (currentPage - 1) * pageSize)) }, (_, index) => ({
        id: String(currentPage * 1000 + index + 1),
        title: `${marker}-${currentPage}-${String(index + 1).padStart(3, "0")}`,
        description: "合成浏览器样例，不读取或写入业务数据库",
        version: 0, updatedAt: "2026-11-13T01:00:00Z",
      })),
    } } });
  }
  await page.route("**/api/**", async (route) => {
    const request = route.request();
    const url = new URL(request.url());
    if (!url.pathname.startsWith("/api/")) { await route.continue(); return; }
    if (url.pathname === "/api/auth/login") {
      username = request.postDataJSON().username;
      await route.fulfill({ json: { code: 0, data: { accessToken: `synthetic-${username}` } } });
    } else if (url.pathname === "/api/auth/user") {
      await route.fulfill({ json: { code: 0, data: {
        userId: username === "fixture-a" ? "7101" : "7102", username,
        realName: username === "fixture-a" ? "状态测试用户甲" : "状态测试用户乙",
        roles: ["technical"], homePath: "/technical-validation",
      } } });
    } else if (url.pathname === "/api/auth/codes") {
      await route.fulfill({ json: { code: 0, data: ["tech:record:read", "tech:record:create", "tech:record:update", "tech:audit:read"] } });
    } else if (url.pathname === "/api/auth/logout") {
      await route.fulfill({ json: { code: 0, data: null } });
    } else if (url.pathname === "/api/technical/records" && request.method() === "GET") {
      requests.push(url.searchParams);
      const reply = listReplies.shift();
      await (reply ? reply(route, url.searchParams) : list(route, url.searchParams));
    } else if ((url.pathname === "/api/technical/records" && request.method() === "POST") ||
      (/^\/api\/technical\/records\/\d+$/.test(url.pathname) && request.method() === "PUT")) {
      saveMethods.push(request.method());
      const reply = saveReplies.shift();
      if (reply) await reply(route);
      else await route.fulfill({ json: { code: 0, data: { id: "9901", ...request.postDataJSON(), version: 1 } } });
    } else if (/^\/api\/technical\/records\/\d+\/audit$/.test(url.pathname)) {
      await route.fulfill({ json: { code: 0, data: [] } });
    } else await route.fulfill({ status: 404, json: { code: 404, message: "未定义的测试接口" } });
  });
  async function login(user = "fixture-a", waitForRows = true) {
    await page.goto("/");
    await page.getByPlaceholder("输入技术验证账号").fill(user);
    await page.getByPlaceholder("输入环境中配置的密码").fill("synthetic-browser-input");
    await page.getByRole("button", { name: "登录", exact: true }).click();
    await expect(page.getByRole("heading", { name: "技术验证记录", exact: true })).toBeVisible();
    if (waitForRows) await expect(page.getByText(`${marker}-1-001`, { exact: true })).toBeVisible();
  }
  return { requests, listReplies, saveReplies, saveMethods, list, login,
    setMarker(value: string) { marker = value; }, setTotal(value: number) { total = value; } };
}

function column(page: Page, name: string) {
  return page.locator(".vxe-table--main-wrapper .vxe-header--column")
    .filter({ has: page.locator(".vxe-cell--title", { hasText: name }) }).first();
}
async function leaveAndReturn(page: Page, whileAway?: () => void) {
  // The application uses hash history. Same-document navigation talks to its
  // installed router even after HMR; importing a router module could create a
  // second instance and leave the rendered application on the original route.
  await page.evaluate(() => { window.location.hash = "/state-test-away"; });
  await expect(page).toHaveURL(/#\/state-test-away$/);
  await expect(page.getByRole("heading", { name: "技术验证记录", exact: true })).toHaveCount(0);
  whileAway?.();
  await page.goBack();
  await expect(page).toHaveURL(/#\/technical-validation$/);
  await expect(page.getByRole("heading", { name: "技术验证记录", exact: true })).toBeVisible();
}
async function logout(page: Page) {
  await page.getByAltText(/状态测试用户/).first().click();
  await page.getByRole("menuitem", { name: /退出/ }).click();
  await page.getByRole("dialog").getByRole("button", { name: /确认|确定/ }).click();
  await expect(page.getByPlaceholder("输入技术验证账号")).toBeVisible();
}

test("returning restores applied filters, unsent query draft and pagination but reloads rows", async ({ page }) => {
  const data = await fixture(page);
  await data.login();
  await page.getByPlaceholder("按标题查询").fill("已提交查询");
  await page.getByRole("button", { name: "搜索", exact: true }).click();
  await column(page, "标题").locator(".vxe-sort--asc-btn").click();
  await page.locator(".erp-pagination .n-pagination-item").filter({ hasText: /^3$/ }).click();
  await expect.poll(() => data.requests.at(-1)?.get("page")).toBe("3");
  await expect(page.getByText("初次数据-3-001", { exact: true })).toBeVisible();
  await page.getByPlaceholder("按标题查询").fill("尚未提交的查询草稿");
  await page.getByRole("button", { name: "新增记录", exact: true }).click();
  await page.locator(".record-dialog input").fill("不应缓存的未提交记录");
  const previousRequests = data.requests.length;
  await leaveAndReturn(page, () => data.setMarker("重新查询数据"));
  await expect.poll(() => data.requests.length).toBeGreaterThan(previousRequests);
  await expect.poll(() => {
    const query = data.requests.at(-1)!;
    return [query.get("query"), query.get("page"), query.get("pageSize"), query.get("sortBy"), query.get("sortDirection")];
  }).toEqual(["已提交查询", "3", "20", "title", "asc"]);
  await expect(page.getByPlaceholder("按标题查询")).toHaveValue("尚未提交的查询草稿");
  await expect(page.getByText("重新查询数据-3-001", { exact: true })).toBeVisible();
  await expect(page.getByText("初次数据-3-001", { exact: true })).toHaveCount(0);
  await expect(page.locator(".record-dialog")).toHaveCount(0);
  await expect(column(page, "标题").locator(".vxe-sort--asc-btn")).toHaveClass(/sort--active/);
});

test("a restored page beyond the new total is re-queried at the last valid page", async ({ page }) => {
  const data = await fixture(page);
  await data.login();
  await page.locator(".erp-pagination .n-pagination-item").filter({ hasText: /^3$/ }).click();
  await expect(page.getByText("初次数据-3-001", { exact: true })).toBeVisible();
  const beforeReturn = data.requests.length;
  await leaveAndReturn(page, () => { data.setTotal(5); data.setMarker("缩减后的数据"); });
  await expect(page.getByText("缩减后的数据-1-001", { exact: true })).toBeVisible();
  expect(data.requests.slice(beforeReturn).map((query) => query.get("page"))).toEqual(["3", "1"]);
  await expect(page.locator(".erp-pagination")).toContainText("共 5 条");
});

test("returning restores the table scroll position with at most one hundred API rows", async ({ page }) => {
  await page.setViewportSize({ width: 1366, height: 768 });
  const data = await fixture(page);
  await data.login();
  await page.locator(".erp-pagination .n-base-selection").click();
  await page.locator(".n-base-select-option").filter({ hasText: /100/ }).click();
  await expect.poll(() => data.requests.at(-1)?.get("pageSize")).toBe("100");
  await expect(page.getByText("初次数据-1-100", { exact: true })).toHaveCount(1);
  const resize = (await column(page, "说明").locator(".vxe-cell--col-resizable").boundingBox())!;
  await page.mouse.move(resize.x + resize.width / 2, resize.y + resize.height / 2);
  await page.mouse.down();
  await page.mouse.move(resize.x + 350, resize.y + resize.height / 2, { steps: 8 });
  await page.mouse.up();
  const scroll = page.locator(".vxe-table--main-wrapper .vxe-table--body-inner-wrapper");
  const saved = await scroll.evaluate((element) => {
    element.scrollTop = 630; element.scrollLeft = 180;
    element.dispatchEvent(new Event("scroll"));
    return { top: element.scrollTop, left: element.scrollLeft };
  });
  expect(saved.top).toBeGreaterThan(500);
  expect(saved.left).toBeGreaterThan(100);
  await leaveAndReturn(page);
  await expect.poll(() => data.requests.at(-1)?.get("pageSize")).toBe("100");
  await expect.poll(async () => scroll.evaluate((element) => ({ top: element.scrollTop, left: element.scrollLeft })))
    .toEqual(saved);
});

for (const nextUser of ["fixture-a", "fixture-b"]) {
  test(`logout clears list state before ${nextUser} logs in`, async ({ page }) => {
    const data = await fixture(page);
    await data.login();
    const privateQuery = "仅当前会话的查询条件";
    await page.getByPlaceholder("按标题查询").fill(privateQuery);
    await page.getByRole("button", { name: "搜索", exact: true }).click();
    await expect.poll(() => data.requests.at(-1)?.get("query")).toBe(privateQuery);
    await logout(page);
    // Use the already-loaded SPA login page: page.goto would discard the in-memory
    // cache and could conceal an application logout bug.
    await page.getByPlaceholder("输入技术验证账号").fill(nextUser);
    await page.getByPlaceholder("输入环境中配置的密码").fill("synthetic-browser-input");
    await page.getByRole("button", { name: "登录", exact: true }).click();
    await expect(page.getByRole("heading", { name: "技术验证记录", exact: true })).toBeVisible();
    await expect(page.getByPlaceholder("按标题查询")).toHaveValue("");
    await expect.poll(() => [data.requests.at(-1)?.get("query"), data.requests.at(-1)?.get("page"), data.requests.at(-1)?.get("sortBy")])
      .toEqual(["", "1", "id"]);
    expect(await page.evaluate((query) => [localStorage, sessionStorage].every((storage) =>
      Object.keys(storage).every((key) => !storage.getItem(key)?.includes(query))), privateQuery)).toBe(true);
  });
}

test("initial and local loading lead to retryable network error and distinct permission refusal", async ({ page }) => {
  const data = await fixture(page);
  const initial = deferred(); const initialStarted = deferred();
  data.listReplies.push(async (route, parameters) => { initialStarted.release(); await initial.promise; await data.list(route, parameters); });
  try {
    await data.login("fixture-a", false);
    await initialStarted.promise;
    await expect.poll(() => page.locator(".n-skeleton").count()).toBeGreaterThan(0);
    initial.release();
    await expect(page.getByText("初次数据-1-001", { exact: true })).toBeVisible();
    const refresh = deferred(); const refreshStarted = deferred();
    data.listReplies.push(async (route) => { refreshStarted.release(); await refresh.promise; await route.abort("failed"); });
    try {
      await page.getByRole("button", { name: "刷新", exact: true }).click();
      await refreshStarted.promise;
      await expect(page.locator(".vxe-table.is--loading")).toBeVisible();
      refresh.release();
      await expect(page.getByRole("button", { name: "重新加载", exact: true })).toBeVisible();
      await page.getByRole("button", { name: "重新加载", exact: true }).click();
      await expect(page.getByText("初次数据-1-001", { exact: true })).toBeVisible();
      data.setTotal(0);
      await page.getByRole("button", { name: "刷新", exact: true }).click();
      await expect(page.getByText("暂无记录，新增一条开始验证", { exact: true })).toBeVisible();
      await page.getByPlaceholder("按标题查询").fill("无结果查询");
      await page.getByRole("button", { name: "搜索", exact: true }).click();
      await expect(page.getByText("没有符合条件的记录", { exact: true })).toBeVisible();
      await page.getByRole("button", { name: "清除查询条件", exact: true }).click();
      await expect(page.getByPlaceholder("按标题查询")).toHaveValue("");
      await expect(page.getByText("暂无记录，新增一条开始验证", { exact: true })).toBeVisible();
      data.listReplies.push(async (route) => { await route.fulfill({ status: 403, json: { code: 403, message: "无权访问技术验证记录" } }); });
      await page.getByRole("button", { name: "刷新", exact: true }).click();
      await expect(page.getByText("无权访问技术验证记录", { exact: true })).toBeVisible();
      await expect(page.getByRole("button", { name: "重新加载", exact: true })).toHaveCount(0);
    } finally { refresh.release(); }
  } finally { initial.release(); }
});

test("save rejects blank title, suppresses duplicate submits, and permits retry after failure", async ({ page }) => {
  const data = await fixture(page);
  await data.login();
  await page.getByRole("button", { name: "新增记录", exact: true }).click();
  await page.getByRole("button", { name: "保存", exact: true }).click();
  await expect(page.getByText("请输入 1～120 字符的标题", { exact: true })).toBeVisible();
  expect(data.saveMethods).toEqual([]);
  await page.locator(".record-dialog input").fill("等待保存的技术记录");
  const pending = deferred(); const started = deferred();
  data.saveReplies.push(async (route) => { started.release(); await pending.promise; await route.fulfill({ status: 500, json: { code: 500, message: "保存失败，请重试" } }); });
  try {
    await page.getByRole("button", { name: "保存", exact: true }).click();
    await started.promise;
    await expect(page.locator(".record-dialog input")).toBeDisabled();
    await expect(page.getByRole("button", { name: "取消", exact: true })).toBeDisabled();
    await page.locator(".record-dialog form").evaluate((form) => { (form as HTMLFormElement).requestSubmit(); (form as HTMLFormElement).requestSubmit(); });
    expect(data.saveMethods).toEqual(["POST"]);
    pending.release();
    await expect(page.getByText("保存失败，请重试", { exact: true })).toBeVisible();
    await expect(page.locator(".record-dialog input")).toBeEnabled();
    await page.getByRole("button", { name: "保存", exact: true }).click();
    await expect(page.locator(".record-dialog")).toHaveCount(0);
    expect(data.saveMethods).toEqual(["POST", "POST"]);
    await expect.poll(() => data.requests.length).toBeGreaterThan(1);
  } finally { pending.release(); }
});

test("version conflict disables further writes until the user closes and refreshes", async ({ page }) => {
  const data = await fixture(page);
  await data.login();
  await page.getByRole("button", { name: "修改", exact: true }).first().click();
  await page.locator(".record-dialog input").fill("产生版本冲突的记录");
  data.saveReplies.push(async (route) => { await route.fulfill({ status: 409, json: { code: 409, message: "记录已被修改，请刷新后重试" } }); });
  await page.getByRole("button", { name: "保存", exact: true }).click();
  await expect(page.locator(".record-dialog [role=alert]")).toContainText("记录已被修改，请刷新后重试");
  await expect(page.locator(".record-dialog input")).toBeDisabled();
  await expect(page.getByRole("button", { name: "保存", exact: true })).toBeDisabled();
  await page.locator(".record-dialog form").evaluate((form) => (form as HTMLFormElement).requestSubmit());
  expect(data.saveMethods).toEqual(["PUT"]);
  const beforeRefresh = data.requests.length;
  data.setMarker("冲突后刷新数据");
  await page.getByRole("button", { name: "关闭并刷新记录", exact: true }).click();
  await expect(page.locator(".record-dialog")).toHaveCount(0);
  await expect.poll(() => data.requests.length).toBeGreaterThan(beforeRefresh);
  await expect(page.getByText("冲突后刷新数据-1-001", { exact: true })).toBeVisible();
  expect(data.saveMethods).toEqual(["PUT"]);
});

test("a pending save resists Escape and its late response cannot refresh the departed page", async ({ page }) => {
  const data = await fixture(page);
  await data.login();
  await page.getByRole("button", { name: "新增记录", exact: true }).click();
  await page.locator(".record-dialog input").fill("页面离开后完成的保存");
  const pending = deferred();
  const started = deferred();
  data.saveReplies.push(async (route) => {
    started.release();
    await pending.promise;
    await route.fulfill({ json: { code: 0, data: {
      id: "9901", title: "页面离开后完成的保存", description: "", version: 0,
    } } });
  });
  try {
    await page.getByRole("button", { name: "保存", exact: true }).click();
    await started.promise;
    await page.keyboard.press("Escape");
    await expect(page.locator(".record-dialog")).toBeVisible();
    await expect(page.locator(".record-dialog input")).toBeDisabled();
    await leaveAndReturn(page, () => data.setMarker("返回后的数据"));
    await expect(page.getByText("返回后的数据-1-001", { exact: true })).toBeVisible();
    await expect(page.locator(".record-dialog")).toHaveCount(0);
    const requestsAfterReturn = data.requests.length;
    const response = page.waitForResponse((reply) =>
      new URL(reply.url()).pathname === "/api/technical/records" && reply.request().method() === "POST");
    pending.release();
    await (await response).finished();
    await page.waitForLoadState("networkidle");
    expect(data.requests.length).toBe(requestsAfterReturn);
    expect(data.saveMethods).toEqual(["POST"]);
    await expect(page.getByText("保存成功", { exact: true })).toHaveCount(0);
    await expect(page.locator(".record-dialog")).toHaveCount(0);
    await expect(page.getByText("返回后的数据-1-001", { exact: true })).toBeVisible();
  } finally { pending.release(); }
});
