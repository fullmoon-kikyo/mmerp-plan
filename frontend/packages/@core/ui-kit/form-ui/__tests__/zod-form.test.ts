// @vitest-environment happy-dom
import { afterEach, describe, expect, it, vi } from "vitest";
import {
  computed,
  createApp,
  defineComponent,
  h,
  nextTick,
  reactive,
  readonly,
  ref,
  unref,
} from "vue";
import { Field, useForm } from "vee-validate";
import { z } from "zod";
import { getSchemaInitialValue, isRequiredSchema, toVeeTypedSchema } from "../src/zod-schema";
import { useFormInitial } from "../src/use-form-context";
// Context wiring is unrelated to initialization; the real Vee form runtime remains active.
vi.mock("@vben-core/shadcn-ui", () => ({ createContext: () => [() => undefined, () => {}] }));
const unmounts: (() => void)[] = [];
afterEach(() => {
  for (const cleanup of unmounts.splice(0)) cleanup();
  document.body.innerHTML = "";
});

describe("Zod 4 with the stable Vee 4 field/form runtime", () => {
  it.each(["reactive", "readonly", "computed"] as const)(
    "initializes and validates real Vee fields from %s form props",
    async (mode) => {
      let form!: ReturnType<typeof useForm>;
      let submit!: () => Promise<void>;
      const submitted = vi.fn();
      const model = reactive({
        schema: [
          {
            component: "VbenInput",
            fieldName: "code",
            rules: z.string().min(1, "请输入代码").default("seed"),
          },
        ],
      });
      const props =
        mode === "reactive"
          ? model
          : mode === "readonly"
            ? readonly(model)
            : computed(() => readonly(model));
      const host = document.createElement("div");
      document.body.append(host);
      const app = createApp(
        defineComponent({
          setup() {
            ({ form } = useFormInitial(props as unknown as Parameters<typeof useFormInitial>[0]));
            submit = form.handleSubmit(submitted);
            return () =>
              h(
                Field,
                {
                  name: "code",
                  rules: toVeeTypedSchema(unref(props).schema[0]!.rules as z.ZodType),
                },
                { default: () => h("input") },
              );
          },
        }),
      );
      const errors: unknown[] = [];
      app.config.errorHandler = (error) => errors.push(error);
      app.mount(host);
      unmounts.push(() => app.unmount());
      expect(errors).toEqual([]);
      expect(form.values.code).toBe("seed");
      form.setFieldValue("code", "");
      await submit();
      expect(form.errors.value.code).toBe("请输入代码");
      expect(submitted).not.toHaveBeenCalled();
      form.setFieldValue("code", "entered");
      await submit();
      expect(submitted.mock.calls[0]?.[0]).toEqual({ code: "entered" });
      expect(errors).toEqual([]);
    },
  );

  it("preserves explicit field defaults over schema defaults and resolves nested field names", () => {
    let form!: ReturnType<typeof useForm>;
    const host = document.createElement("div");
    document.body.append(host);
    const app = createApp(
      defineComponent({
        setup() {
          ({ form } = useFormInitial({
            schema: [
              {
                component: "VbenInput",
                fieldName: "explicit",
                defaultValue: "provided",
                rules: z.string().default("fallback"),
              },
              {
                component: "VbenInput",
                fieldName: "cleared",
                defaultValue: undefined,
                rules: z.string().default("fallback"),
              },
              {
                component: "VbenInput",
                fieldName: "nested.mode",
                rules: z.string().default("draft"),
              },
              { component: "VbenInput", fieldName: "amount", rules: z.number() },
              {
                component: "VbenInput",
                fieldName: "code",
                rules: z.string().default("12").transform(Number),
              },
            ],
          }));
          return () => h("form");
        },
      }),
    );
    app.mount(host);
    unmounts.push(() => app.unmount());
    expect(form.values).toEqual({
      explicit: "provided",
      nested: { mode: "draft" },
      amount: 0,
      code: "12",
    });
    expect(form.values.cleared).toBeUndefined();
  });
  it("blocks invalid login fields, reports their messages and submits trimmed parsed input", async () => {
    const submitted = vi.fn();
    let submit!: () => Promise<void>;
    let form!: ReturnType<typeof useForm>;
    const schema = z.object({
      username: z
        .string()
        .min(1, "请输入账号")
        .transform((value) => value.trim()),
      password: z.string().min(1, "请输入密码"),
    });
    const host = document.createElement("div");
    document.body.append(host);
    const app = createApp(
      defineComponent({
        setup() {
          form = useForm({
            initialValues: getSchemaInitialValue(schema) as { username: string; password: string },
            validationSchema: toVeeTypedSchema(schema),
          });
          submit = form.handleSubmit(submitted);
          return () => h("form", { onSubmit: submit });
        },
      }),
    );
    app.mount(host);
    unmounts.push(() => app.unmount());
    await submit();
    expect(submitted).not.toHaveBeenCalled();
    expect(form.errors.value).toEqual({ username: "请输入账号", password: "请输入密码" });
    form.setValues({ username: " validator ", password: "synthetic-form-only" });
    await submit();
    expect(submitted.mock.calls[0]?.[0]).toEqual({
      username: "validator",
      password: "synthetic-form-only",
    });
  });
  it("updates conditional rules and required metadata while preserving mounted Vee field behavior", async () => {
    const required = ref(false);
    let form!: ReturnType<typeof useForm>;
    const optional = z.string().optional(),
      mandatory = z.string().min(1, "必须填写");
    const host = document.createElement("div");
    document.body.append(host);
    const app = createApp(
      defineComponent({
        setup() {
          form = useForm({ initialValues: { note: "" } });
          return () =>
            h(
              Field,
              { name: "note", rules: toVeeTypedSchema(required.value ? mandatory : optional) },
              {
                default: () =>
                  h("input", {
                    "aria-required": isRequiredSchema(required.value ? mandatory : optional),
                  }),
              },
            );
        },
      }),
    );
    app.mount(host);
    unmounts.push(() => app.unmount());
    expect((await form.validate()).valid).toBe(true);
    expect(host.querySelector("input")?.getAttribute("aria-required")).toBe("false");
    required.value = true;
    await nextTick();
    expect((await form.validate()).valid).toBe(false);
    expect(form.errors.value.note).toBe("必须填写");
    expect(host.querySelector("input")?.getAttribute("aria-required")).toBe("true");
    form.setFieldValue("note", "entered");
    expect((await form.validate()).valid).toBe(true);
  });
});
