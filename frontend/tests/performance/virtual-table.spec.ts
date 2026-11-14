import { expect, test } from "@playwright/test";
import { performance as nodePerformance } from "node:perf_hooks";
import { writeFile } from "node:fs/promises";

for (const [width, height] of [[1920, 1080], [1440, 900], [1366, 768]]) {
  test(`1200 rows render a bounded window and scroll to the final row at ${width}x${height}`, async ({ page }, testInfo) => {
    await page.setViewportSize({ width: width!, height: height! });
    const errors: string[] = [];
    page.on("pageerror", (error) => errors.push(error.message));
    await page.goto("/__table_performance__/");
    const mainRows = page.locator(".vxe-table--main-wrapper .vxe-body--row");
    await expect(page.getByText("性能样例-0001", { exact: true })).toBeVisible();
    const initialRows = await mainRows.count();
    // Structural regression guard, not a latency SLA: 1200 rows must not
    // produce 1200 DOM rows. A generous bound permits Vxe overscan changes.
    expect(initialRows).toBeGreaterThan(0);
    expect(initialRows).toBeLessThan(200);
    const mountToVisibleMs = await page.evaluate(() => performance.now() - performance.getEntriesByName("table-fixture-mount-start")[0]!.startTime);
    const started = nodePerformance.now();
    const scrollGeometry = await page.locator(".vxe-table--main-wrapper .vxe-table--body-inner-wrapper").evaluate((element) => {
      const scroll = element as HTMLElement;
      scroll.scrollTop = scroll.scrollHeight;
      scroll.dispatchEvent(new Event("scroll"));
      return { scrollHeight: scroll.scrollHeight, clientHeight: scroll.clientHeight };
    });
    await expect(page.getByText("性能样例-1200", { exact: true })).toBeVisible();
    const scrollToFinalRowMs = nodePerformance.now() - started;
    const finalRows = await mainRows.count();
    expect(finalRows).toBeGreaterThan(0);
    expect(finalRows).toBeLessThan(200);
    expect(scrollGeometry.scrollHeight).toBeGreaterThan(scrollGeometry.clientHeight);
    expect(errors).toEqual([]);
    const evidence = testInfo.outputPath("virtual-table-observation.json");
    await writeFile(evidence, JSON.stringify({ rows: 1200, viewport: { width, height }, initialRows, finalRows, mountToVisibleMs, scrollToFinalRowMs, ...scrollGeometry, pageErrors: errors }, null, 2));
    await testInfo.attach("virtual-table-observation", { path: evidence, contentType: "application/json" });
  });
}
