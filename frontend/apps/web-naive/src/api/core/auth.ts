import type { components } from "../generated/schema";
import { useAccessStore } from "@vben/stores";
import { baseRequestClient, requestClient } from "#/api/request";
import { getAuthMode, type AuthMode } from '#/utils/auth-mode';
export namespace AuthApi {
  export type LoginParams = components["schemas"]["Login"];
  export type LoginResult = components["schemas"]["Token"];
}
export async function loginApi(data: AuthApi.LoginParams, mode: AuthMode = 'technical') {
  return requestClient.post<AuthApi.LoginResult>(mode === 'system' ? '/system/auth/login' : '/auth/login', data);
}
export async function logoutApi() {
  const token = useAccessStore().accessToken;
  return baseRequestClient.post(getAuthMode() === 'system' ? '/system/auth/logout' : '/auth/logout', undefined, {
    headers: { Authorization: token ? `Bearer ${token}` : "" },
  });
}
export async function getAccessCodesApi() {
  return requestClient.get<string[]>(getAuthMode() === 'system' ? '/system/auth/codes' : '/auth/codes');
}
