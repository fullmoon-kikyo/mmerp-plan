import type { components } from "../generated/schema";
import { useAccessStore } from "@vben/stores";
import { baseRequestClient, requestClient } from "#/api/request";
export namespace AuthApi {
  export type LoginParams = components["schemas"]["Login"];
  export type LoginResult = components["schemas"]["Token"];
}
export async function loginApi(data: AuthApi.LoginParams) {
  return requestClient.post<AuthApi.LoginResult>("/auth/login", data);
}
export async function logoutApi() {
  const token = useAccessStore().accessToken;
  return baseRequestClient.post("/auth/logout", undefined, {
    headers: { Authorization: token ? `Bearer ${token}` : "" },
  });
}
export async function getAccessCodesApi() {
  return requestClient.get<string[]>("/auth/codes");
}
