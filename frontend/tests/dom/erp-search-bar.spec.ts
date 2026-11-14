import { afterEach, describe, expect, it, vi } from "vitest";
import { createApp, defineComponent, h, nextTick, ref } from "vue";
import type { App } from "vue";

import ErpStandardSearchBar from "../../apps/web-naive/src/components/erp/ErpStandardSearchBar.vue";

let app: App | undefined;
afterEach(() => {
  app?.unmount();
  app = undefined;
  document.body.innerHTML = "";
});

function mountSearchBar(loading = ref(false)) {
  const query = ref("");
  const search = vi.fn();
  const reset = vi.fn();
  const root = document.createElement("div");
  document.body.append(root);
  app = createApp(
    defineComponent({
      setup: () => () =>
        h(ErpStandardSearchBar, {
          modelValue: query.value,
          loading: loading.value,
          "onUpdate:modelValue": (value: string) => {
            query.value = value;
          },
          onSearch: search,
          onReset: reset,
        }),
    }),
  );
  app.mount(root);
  return { root, query, search, reset };
}

describe("ErpStandardSearchBar with Vue and Naive UI", () => {
  it("updates the query through a real input event and emits form submission", async () => {
    const { root, query, search } = mountSearchBar();
    const input = root.querySelector("input")!;
    input.value = "技术验证";
    input.dispatchEvent(new Event("input", { bubbles: true }));
    await nextTick();
    expect(query.value).toBe("技术验证");
    root.querySelector("form")!.requestSubmit();
    expect(search).toHaveBeenCalledTimes(1);
  });

  it("prevents reset while loading and restores the action after loading", async () => {
    const loading = ref(true);
    const { root, reset } = mountSearchBar(loading);
    const button = Array.from(root.querySelectorAll("button")).find(
      (item) => item.textContent === "重置",
    )!;
    expect(button.disabled).toBe(true);
    button.click();
    expect(reset).not.toHaveBeenCalled();
    loading.value = false;
    await nextTick();
    expect(button.disabled).toBe(false);
    button.click();
    expect(reset).toHaveBeenCalledTimes(1);
  });
});
