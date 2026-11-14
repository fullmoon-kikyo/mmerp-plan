import type { TypedSchema, TypedSchemaError } from "vee-validate";
import type { input, output, ZodType } from "zod";

import { z } from "zod";
import { toRaw } from "vue";

/** Unwrap field metadata without evaluating user transforms or async refinements. */
export function getBaseRules(schema?: ZodType): ZodType | null {
  if (!schema || typeof schema === "string") return null;
  schema = toRaw(schema);
  if (schema instanceof z.ZodPipe) {
    return getBaseRules(
      (toRaw(schema.in) instanceof z.ZodTransform ? schema.out : schema.in) as ZodType,
    );
  }
  if (
    "unwrap" in schema &&
    typeof schema.unwrap === "function" &&
    !(schema instanceof z.ZodArray)
  ) {
    return getBaseRules(schema.unwrap() as ZodType);
  }
  return schema;
}

/** A form's initial value remains an input value, not a parsed submit value. */
export function getDefaultValueInZodStack(schema?: ZodType): unknown {
  if (!schema || typeof schema === "string") return undefined;
  schema = toRaw(schema);
  if (schema instanceof z.ZodDefault || schema instanceof z.ZodPrefault)
    return schema.def.defaultValue;
  if (schema instanceof z.ZodPipe) {
    return getDefaultValueInZodStack(
      (toRaw(schema.in) instanceof z.ZodTransform ? schema.out : schema.in) as ZodType,
    );
  }
  if (
    "unwrap" in schema &&
    typeof schema.unwrap === "function" &&
    !(schema instanceof z.ZodArray)
  ) {
    return getDefaultValueInZodStack(schema.unwrap() as ZodType);
  }
  return undefined;
}

function initialValue(schema: ZodType, hints: boolean): unknown {
  schema = toRaw(schema);
  if (schema instanceof z.ZodDefault || schema instanceof z.ZodPrefault)
    return schema.def.defaultValue;
  if (schema instanceof z.ZodOptional) {
    const inner = toRaw(schema.unwrap());
    return inner instanceof z.ZodDefault || inner instanceof z.ZodPrefault
      ? inner.def.defaultValue
      : undefined;
  }
  if (schema instanceof z.ZodPipe)
    return initialValue(
      (toRaw(schema.in) instanceof z.ZodTransform ? schema.out : schema.in) as ZodType,
      hints,
    );
  if (schema instanceof z.ZodObject) {
    return Object.fromEntries(
      Object.entries(schema.shape)
        .map(([key, value]) => [key, initialValue(value as ZodType, hints)])
        .filter(([, value]) => value !== undefined),
    );
  }
  if (schema instanceof z.ZodIntersection) {
    const left = initialValue(schema.def.left as ZodType, hints),
      right = initialValue(schema.def.right as ZodType, hints);
    return { ...(isRecord(left) ? left : {}), ...(isRecord(right) ? right : {}) };
  }
  if (!hints) return undefined;
  if (schema instanceof z.ZodString) return "";
  if (schema instanceof z.ZodNumber) return 0;
  if (schema instanceof z.ZodBoolean) return false;
  if (schema instanceof z.ZodArray) return [];
  if (schema instanceof z.ZodRecord) return {};
  if (schema instanceof z.ZodTuple)
    return schema.def.items.map((item) => initialValue(item as ZodType, hints));
  if (schema instanceof z.ZodUnion) return initialValue(schema.options[0] as ZodType, hints);
  return undefined;
}

/** Matches the previously measured Vben + zod-defaults initializer, including number=0. */
export function getSchemaInitialValue(schema: ZodType): unknown {
  return initialValue(schema, true);
}

export function isRequiredSchema(schema: ZodType): boolean {
  schema = toRaw(schema);
  const candidate =
    schema instanceof z.ZodDefault || schema instanceof z.ZodPrefault
      ? (toRaw(schema.unwrap()) as ZodType)
      : schema;
  try {
    return !candidate.isOptional();
  } catch {
    return true;
  }
}

/** Strip only the wrappers whose optional/default/null fallback is disabled by an explicitly required field. */
export function unwrapRequiredFieldRules(schema: ZodType): ZodType {
  let current = toRaw(schema);
  while (
    current instanceof z.ZodOptional ||
    current instanceof z.ZodNullable ||
    current instanceof z.ZodDefault ||
    current instanceof z.ZodPrefault
  ) {
    current = toRaw(current.unwrap() as ZodType);
  }
  return current;
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return (
    typeof value === "object" &&
    value !== null &&
    !Array.isArray(value) &&
    Object.getPrototypeOf(value) === Object.prototype
  );
}

function mergeDeclaredDefaults(defaults: unknown, value: unknown): unknown {
  if (!isRecord(defaults) || !isRecord(value)) return value;
  const merged = { ...defaults };
  for (const [key, entry] of Object.entries(value)) {
    if (entry !== undefined)
      Object.defineProperty(merged, key, {
        value: mergeDeclaredDefaults(defaults[key], entry),
        enumerable: true,
        writable: true,
        configurable: true,
      });
  }
  return merged;
}

function schemaForPath(schema: ZodType, path: string): ZodType | undefined {
  let current = getBaseRules(schema);
  const segments =
    path.startsWith("[") && path.endsWith("]") && !path.includes("].")
      ? [path.slice(1, -1)]
      : (path.match(/[^.[\]]+/g) ?? []);
  for (const segment of segments) {
    current = getBaseRules(current ?? undefined);
    if (current instanceof z.ZodObject) current = current.shape[segment] ?? null;
    else if (current instanceof z.ZodArray && /^\d+$/.test(segment))
      current = current.element as ZodType;
    else return undefined;
  }
  return current ? toRaw(current) : undefined;
}

function formPath(path: PropertyKey[]): string {
  if (path.length === 1 && typeof path[0] === "string" && /[.\[\]]/.test(path[0]))
    return `[${path[0]}]`;
  return path.reduce<string>(
    (name, part) =>
      typeof part === "number" || /^\d+$/.test(String(part))
        ? `${name}[${String(part)}]`
        : `${name}${name ? "." : ""}${String(part)}`,
    "",
  );
}

/** Bridge Zod 4 to Vee 4's public TypedSchema contract; no dependency on its Zod 3 resolver. */
export function toVeeTypedSchema<T extends ZodType>(schema: T): TypedSchema<input<T>, output<T>> {
  schema = toRaw(schema);
  return {
    __type: "VVTypedSchema",
    async parse(value) {
      const parsed = await schema.safeParseAsync(value);
      if (parsed.success) return { value: parsed.data, errors: [] };
      const errors = new Map<string, TypedSchemaError>();
      const collect = (issues: z.core.$ZodIssue[], prefix: PropertyKey[] = []) => {
        for (const issue of issues) {
          const fullPath = [...prefix, ...issue.path];
          if (issue.code === "invalid_union") {
            for (const branch of issue.errors) collect(branch, fullPath);
            if (!fullPath.length) continue;
          }
          const path = formPath(fullPath);
          const entry = errors.get(path) ?? { path, errors: [] };
          entry.errors.push(issue.message);
          errors.set(path, entry);
        }
      };
      collect(parsed.error.issues);
      return { errors: [...errors.values()] };
    },
    cast(value) {
      try {
        return schema.parse(value) as input<T>;
      } catch {
        return mergeDeclaredDefaults(initialValue(schema, false), value) as input<T>;
      }
    },
    describe(path) {
      const field = path ? schemaForPath(schema, String(path)) : schema;
      if (!field) return { exists: false, required: false };
      try {
        return { exists: true, required: !field.isOptional() };
      } catch {
        return { exists: true, required: true };
      }
    },
  };
}
