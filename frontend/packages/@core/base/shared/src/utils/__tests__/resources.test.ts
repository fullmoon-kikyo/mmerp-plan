import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

import { loadScript } from "../resources";

describe("loadScript", () => {
  beforeEach(() => {
    document.head.innerHTML = "";
    const append = document.head.append.bind(document.head);
    vi.spyOn(document.head, "append").mockImplementation((...nodes) => {
      for (const node of nodes) {
        if (node instanceof HTMLScriptElement) {
          // Keep real DOM insertion and src matching, but never fetch/execute a script.
          // Tests explicitly deliver the browser load/error event under examination.
          node.type = "application/x-erp-resource-test";
        }
      }
      append(...nodes);
    });
  });

  afterEach(() => {
    vi.restoreAllMocks();
    document.head.innerHTML = "";
  });

  it("should resolve when the script loads successfully", async () => {
    const promise = loadScript("/test-script.js");
    const script = document.querySelector('script[src="/test-script.js"]') as HTMLScriptElement;
    expect(script).toBeTruthy();
    let settled = false;
    void promise.then(() => {
      settled = true;
    });
    await Promise.resolve();
    expect(settled).toBe(false);
    script.dispatchEvent(new Event("load"));
    await expect(promise).resolves.toBeUndefined();
  });

  it("should not insert duplicate script and resolve immediately if already loaded", async () => {
    const existing = document.createElement("script");
    existing.src = "bar.js";
    document.head.append(existing);
    existing.dispatchEvent(new Event("load"));

    const promise = loadScript("bar.js");
    await expect(promise).resolves.toBeUndefined();
    expect(document.head.querySelectorAll('script[src="bar.js"]')).toHaveLength(1);
  });

  it("should reject when the script fails to load", async () => {
    const promise = loadScript("error.js");
    const script = document.querySelector('script[src="error.js"]') as HTMLScriptElement;
    expect(script).toBeTruthy();
    script.dispatchEvent(new Event("error"));
    await expect(promise).rejects.toThrow("Failed to load script: error.js");
  });

  it("should handle multiple concurrent calls and only insert one script tag", async () => {
    const p1 = loadScript("/test-script.js");
    const p2 = loadScript("/test-script.js");
    const scripts = document.head.querySelectorAll('script[src="/test-script.js"]');
    expect(scripts).toHaveLength(1);
    scripts[0]!.dispatchEvent(new Event("load"));
    await expect(p1).resolves.toBeUndefined();
    await expect(p2).resolves.toBeUndefined();
    expect(document.head.querySelectorAll('script[src="/test-script.js"]')).toHaveLength(1);
  });
});
