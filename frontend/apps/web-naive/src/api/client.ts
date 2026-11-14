import createClient from "openapi-fetch";
import { useAccessStore } from "@vben/stores";
import type { paths } from "./generated/schema";

export class ApiError extends Error {
  constructor(
    public status: number,
    message: string,
    public requestId?: string,
  ) {
    super(message);
  }
}

// Request paths and bodies are checked against the generated OpenAPI contract.
export const api = createClient<paths>({
  baseUrl: globalThis.location?.origin ?? "http://localhost",
});
api.use({
  onRequest({ request }) {
    const token = useAccessStore().accessToken;
    if (token) request.headers.set("Authorization", `Bearer ${token}`);
    return request;
  },
  async onResponse({ response }) {
    if (!response.ok) {
      const body = (await response
        .clone()
        .json()
        .catch(() => null)) as { message?: string; requestId?: string } | null;
      throw new ApiError(response.status, body?.message ?? "请求失败，请稍后重试", body?.requestId);
    }
    return response;
  },
});
