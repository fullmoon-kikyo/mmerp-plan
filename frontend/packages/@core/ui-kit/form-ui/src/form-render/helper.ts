import { isObject } from "@vben-core/shared/utils";

export { getBaseRules, getDefaultValueInZodStack } from "../zod-schema";

export function isEventObjectLike(obj: any) {
  if (!obj || !isObject(obj)) {
    return false;
  }
  return Reflect.has(obj, "target") && Reflect.has(obj, "stopPropagation");
}
