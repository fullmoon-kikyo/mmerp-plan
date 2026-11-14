// @vitest-environment happy-dom
import { afterEach, describe, expect, it, vi } from "vitest";
import { createApp, defineComponent, h, nextTick, reactive, readonly } from "vue";
import { useForm } from "vee-validate";
import { z } from "zod";
import ActualFormField from "../src/form-render/form-field.vue";
import { provideFormRenderProps } from "../src/form-render/context";
import { provideComponentRefMap, provideFormProps } from "../src/use-form-context";

// Keep the real SFC and real Vee Field. Only visual shells and unrelated context plumbing are replaced.
vi.mock("@vben-core/icons", () => ({ ChevronsDown: () => null, CircleAlert: () => null }));
vi.mock("@vben-core/shadcn-ui", async () => {
  const { defineComponent, h, inject, provide } = await import("vue");
  const { Field } = await import("vee-validate");
  const Shell = defineComponent({
    inheritAttrs: false,
    setup(_, { attrs, slots }) {
      return () => h("div", attrs, slots.default?.());
    },
  });
  const Collapsible = defineComponent({
    setup(_, { slots }) {
      return () => h("section", slots.collapsibleContent?.());
    },
  });
  return {
    createContext: (name: string) => {
      const key = Symbol(name);
      return [() => inject(key), (value: unknown) => provide(key, value)];
    },
    FormField: Field,
    Button: Shell,
    FormControl: Shell,
    FormDescription: Shell,
    FormItem: Shell,
    FormMessage: Shell,
    FormLabel: Shell,
    VbenHelpTooltip: Shell,
    VbenTooltip: Shell,
    VbenRenderContent: Shell,
    VbenCollapsible: Collapsible,
  };
});

const cleanups: (() => void)[] = [];
afterEach(() => {
  for (const cleanup of cleanups.splice(0)) cleanup();
  document.body.innerHTML = "";
});
const Input = defineComponent({
  props: ["modelValue"],
  setup() {
    return () => h("input");
  },
});

function mountField(schema: z.ZodType) {
  let form!: ReturnType<typeof useForm>;
  const errors: unknown[] = [];
  const host = document.createElement("div");
  document.body.append(host);
  const app = createApp(
    defineComponent({
      setup() {
        form = useForm({ initialValues: { items: [] } });
        provideFormProps([{ formApi: {} }, form] as unknown as Parameters<
          typeof provideFormProps
        >[0]);
        provideComponentRefMap(new Map());
        provideFormRenderProps({
          form,
          componentMap: {},
          componentBindEventMap: {},
          layout: "vertical",
        } as unknown as Parameters<typeof provideFormRenderProps>[0]);
        return () =>
          h(ActualFormField, {
            component: Input,
            fieldName: "items",
            rules: schema,
            commonComponentProps: {},
            hideLabel: true,
          });
      },
    }),
  );
  app.config.errorHandler = (error) => errors.push(error);
  app.mount(host);
  cleanups.push(() => app.unmount());
  expect(errors).toEqual([]);
  return { form, errors, host };
}

describe("real form-field.vue required array rules", () => {
  it("keeps explicitly nonoptional semantics in the actual required branch", async () => {
    const { form, errors } = mountField(
      z.array(z.string()).min(1, "至少选择一项").optional().nonoptional(),
    );
    form.setFieldValue("items", undefined);
    await nextTick();
    expect((await form.validate()).valid).toBe(false);
    form.setFieldValue("items", ["x"]);
    await nextTick();
    expect((await form.validate()).valid).toBe(true);
    expect(errors).toEqual([]);
  });

  it.each(["plain", "reactive", "readonly"] as const)(
    "keeps container and item constraints for %s rules",
    async (mode) => {
      const array = z.array(z.string().min(1, "元素不能为空")).min(1, "至少选择一项");
      const rules = (
        mode === "plain" ? array : mode === "reactive" ? reactive(array) : readonly(array)
      ) as z.ZodType;
      const { form, errors } = mountField(rules);
      const observations: { valid: boolean; message: string | undefined }[] = [];
      for (const value of [["x"], [], "x", [""]]) {
        form.setFieldValue("items", value);
        await nextTick();
        const result = await form.validate();
        observations.push({ valid: result.valid, message: form.errors.value.items });
      }
      expect(observations.map((result) => result.valid)).toEqual([true, false, false, false]);
      expect(observations[1]?.message).toBe("至少选择一项");
      expect(observations[3]?.message).toBe("元素不能为空");
      expect(errors).toEqual([]);
    },
  );
});
