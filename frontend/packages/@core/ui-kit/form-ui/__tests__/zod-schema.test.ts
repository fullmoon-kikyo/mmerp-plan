import { describe, expect, expectTypeOf, it } from "vitest";
import { z } from "zod";
import { reactive, readonly } from "vue";
import {
  getBaseRules,
  getDefaultValueInZodStack,
  getSchemaInitialValue,
  isRequiredSchema,
  toVeeTypedSchema,
  unwrapRequiredFieldRules,
} from "../src/zod-schema";

describe("Zod 4 field schema compatibility", () => {
  it("unwraps only intent wrappers while preserving containers and nonoptional semantics", async () => {
    const array = z.array(z.string()).min(1);
    const tuple = z.tuple([z.string()]);
    const nonoptional = array.optional().nonoptional();
    const frozen = array.readonly();
    for (const schema of [array, tuple, nonoptional, frozen]) {
      expect(unwrapRequiredFieldRules(schema)).toBe(schema);
    }
    expect(
      unwrapRequiredFieldRules(
        readonly(array.optional().default(["x"]).nullable()) as unknown as z.ZodType,
      ),
    ).toBe(array);
    expect(
      (await toVeeTypedSchema(unwrapRequiredFieldRules(nonoptional)).parse(undefined)).errors,
    ).not.toEqual([]);
    expect(
      Object.isFrozen(
        (await toVeeTypedSchema(unwrapRequiredFieldRules(frozen)).parse(["x"])).value,
      ),
    ).toBe(true);
  });

  it.each(["reactive", "readonly"] as const)(
    "accepts %s Zod schema proxies at every adapter boundary",
    async (mode) => {
      const wrap = <T extends z.ZodType>(schema: T): T =>
        (mode === "reactive" ? reactive(schema) : readonly(schema)) as T;
      const schema = wrap(
        z.object({ code: z.string().default("12").transform(Number), note: z.string().optional() }),
      );
      expect(getSchemaInitialValue(schema)).toEqual({ code: "12" });
      expect(getBaseRules(schema)?.type).toBe("object");
      expect(getDefaultValueInZodStack(wrap(z.string().default("seed")))).toBe("seed");
      expect(isRequiredSchema(wrap(z.string().optional()))).toBe(false);
      const typed = toVeeTypedSchema(schema);
      expect(await typed.parse({ code: "12" })).toEqual({ value: { code: 12 }, errors: [] });
      expect(typed.describe?.("note")).toEqual({ exists: true, required: false });
    },
  );

  it("preserves the measured Zod 3/Vben initializer for ordinary, nested and intersection fields", () => {
    const rules = z.object({
      text: z.string().min(1),
      count: z.number(),
      flag: z.boolean(),
      rows: z.array(z.string()),
      optional: z.string().optional(),
      defaulted: z.string().default("schema-default"),
      nested: z.object({ name: z.string(), count: z.number(), mode: z.string().default("x") }),
      intersection: z.intersection(z.object({ a: z.string() }), z.object({ count: z.number() })),
    });
    expect(getSchemaInitialValue(rules)).toEqual({
      text: "",
      count: 0,
      flag: false,
      rows: [],
      defaulted: "schema-default",
      nested: { name: "", count: 0, mode: "x" },
      intersection: { a: "", count: 0 },
    });
  });
  it("extracts partial defaults without parsing an empty object or running user transforms", () => {
    const rules = z.object({
      name: z.string().min(1),
      mode: z.string().default("draft"),
      nested: z.object({ amount: z.number().default(12) }),
      optional: z.string().optional(),
      nullable: z.string().nullable(),
    });
    expect(getSchemaInitialValue(rules)).toEqual({
      name: "",
      mode: "draft",
      nested: { amount: 12 },
    });
    const converted = z.string().default("12").transform(Number);
    expect(getSchemaInitialValue(converted)).toBe("12");
    expect(getDefaultValueInZodStack(converted)).toBe("12");
    expect(getBaseRules(converted)?.type).toBe("string");
  });
  it("retains required metadata for defaulted fields and optional metadata for optional fields", () => {
    expect(isRequiredSchema(z.string().default("a"))).toBe(true);
    expect(isRequiredSchema(z.string().optional())).toBe(false);
    expect(isRequiredSchema(z.string().optional().default("a"))).toBe(false);
    expect(isRequiredSchema(z.string().refine(async (value) => value === "ok"))).toBe(true);
    expect(
      toVeeTypedSchema(
        z.object({ name: z.string(), items: z.array(z.object({ label: z.string().optional() })) }),
      ).describe?.("items[0].label"),
    ).toEqual({ exists: true, required: false });
  });
  it("passes parsed coerce/transform output and keeps its static submission type", async () => {
    const typed = toVeeTypedSchema(
      z.object({
        amount: z.coerce.number().int(),
        code: z
          .string()
          .trim()
          .transform((value) => value.length),
      }),
    );
    const result = await typed.parse({ amount: "12", code: " abc " });
    expect(result).toEqual({ value: { amount: 12, code: 3 }, errors: [] });
    expectTypeOf(result.value).toEqualTypeOf<{ amount: number; code: number } | undefined>();
  });
  it("preserves async validation messages and nested array paths", async () => {
    const typed = toVeeTypedSchema(
      z.object({
        items: z.array(
          z.object({ code: z.string().refine(async (value) => value === "valid", "invalid-code") }),
        ),
      }),
    );
    expect(await typed.parse({ items: [{ code: "bad" }] })).toEqual({
      errors: [{ path: "items[0].code", errors: ["invalid-code"] }],
    });
  });
  it("normalizes union branch paths relative to the containing field", async () => {
    const typed = toVeeTypedSchema(
      z.object({ choice: z.union([z.object({ a: z.string() }), z.object({ b: z.number() })]) }),
    );
    // @ts-expect-error Deliberately malformed runtime input must be rejected by static callers.
    const result = await typed.parse({ choice: {} });
    expect(result.errors.map((error) => error.path)).toEqual(["choice.a", "choice.b", "choice"]);
  });
  it("casts invalid partial objects using only declared defaults and preserves entered values", () => {
    const typed = toVeeTypedSchema(
      z.object({
        required: z.string().min(1),
        nested: z.object({ mode: z.string().default("draft"), name: z.string().min(1) }),
      }),
    );
    expect(typed.cast?.({ nested: { name: "entered" } })).toEqual({
      nested: { mode: "draft", name: "entered" },
    });
  });
});
