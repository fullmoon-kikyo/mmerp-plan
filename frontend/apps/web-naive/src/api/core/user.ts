import type { UserInfo } from "@vben/types";
import { useAccessStore } from "@vben/stores";
import { api } from "../client";
import { getAuthMode } from '#/utils/auth-mode';
export async function getUserInfoApi(): Promise<UserInfo> {
  const { data } = getAuthMode() === 'system' ? await api.GET('/api/system/auth/user') : await api.GET('/api/auth/user');
  const user = data?.data;
  if (!user?.userId || !user.username) throw new Error("用户信息响应无效");
  return {
    userId: user.userId,
    username: user.username,
    realName: user.realName ?? user.username,
    roles: user.roles ?? [],
    homePath: user.homePath ?? "/technical-validation",
    avatar: user.avatar ?? "/mes-mark.svg",
    desc: user.desc ?? "",
    token: useAccessStore().accessToken ?? "",
  };
}
