import type { Recordable, UserInfo } from '@vben/types';

import { ref } from 'vue';
import { useRouter } from 'vue-router';

import { LOGIN_PATH } from '@vben/constants';
import { preferences } from '@vben/preferences';
import { resetAllStores, useAccessStore, useUserStore } from '@vben/stores';

import { defineStore } from 'pinia';

import { notification } from '#/adapter/naive';
import { getAccessCodesApi, getUserInfoApi, loginApi, logoutApi } from '#/api';
import { $t } from '#/locales';
import { technicalListStateCache } from '#/views/technical/list-state';
import { getAuthMode, setAuthMode, type AuthMode } from '#/utils/auth-mode';

export const useAuthStore = defineStore('auth', () => {
  const accessStore = useAccessStore();
  const userStore = useUserStore();
  const router = useRouter();

  const loginLoading = ref(false);
  let sessionGeneration = 0, permissionGeneration = 0;

  /**
   * 异步处理登录操作
   * Asynchronously handle the login process
   * @param params 登录表单数据
   */
  async function authLogin(
    params: Recordable<any>,
    onSuccess?: () => Promise<void> | void,
    mode: AuthMode = 'technical',
  ) {
    // 异步处理用户登录操作并获取 accessToken
    let userInfo: null | UserInfo = null;
    const generation = ++sessionGeneration; permissionGeneration++;
    try {
      loginLoading.value = true;
      const { accessToken } = await loginApi({ username: String(params.username ?? ''), password: String(params.password ?? '') }, mode);

      // A newer login/logout makes this response obsolete.
      if (generation !== sessionGeneration) return { userInfo: null };
      // 如果成功获取到 accessToken
      if (accessToken) {
        accessStore.$reset();
        userStore.$reset();
        setAuthMode(mode);
        technicalListStateCache.clear();
        // 将 accessToken 存储到 accessStore 中
        accessStore.setAccessToken(accessToken);

        // 获取用户信息并存储到 accessStore 中
        const [fetchUserInfoResult, accessCodes] = await Promise.all([
          fetchUserInfo(),
          getAccessCodesApi(),
        ]);

        if (generation !== sessionGeneration || accessStore.accessToken !== accessToken) return { userInfo: null };
        userInfo = fetchUserInfoResult;

        userStore.setUserInfo(userInfo);
        accessStore.setAccessCodes(accessCodes);

        if (accessStore.loginExpired) {
          accessStore.setLoginExpired(false);
        } else {
          onSuccess
            ? await onSuccess?.()
            : await router.push(
                userInfo.homePath || preferences.app.defaultHomePath,
              );
        }

        if (userInfo?.realName) {
          notification.success({
            content: $t('authentication.loginSuccess'),
            description: `${$t('authentication.loginSuccessDesc')}:${userInfo?.realName}`,
            duration: 3000,
          });
        }
      }
    } finally {
      if (generation === sessionGeneration) loginLoading.value = false;
    }

    return {
      userInfo,
    };
  }

  async function logout(redirect: boolean = true) {
    const mode = getAuthMode(), generation = ++sessionGeneration; permissionGeneration++;
    technicalListStateCache.clear();
    try {
      await logoutApi();
    } catch {
      // 不做任何处理
    }
    if (generation !== sessionGeneration) return;
    resetAllStores();
    accessStore.setLoginExpired(false);

    // 回登录页带上当前路由地址
    await router.replace({
      path: mode === 'system' ? '/auth/system-login' : LOGIN_PATH,
      query: redirect
        ? {
            redirect: encodeURIComponent(router.currentRoute.value.fullPath),
          }
        : {},
    });
  }

  async function fetchUserInfo() {
    const token = accessStore.accessToken, mode = getAuthMode(), generation = sessionGeneration;
    const userInfo = await getUserInfoApi();
    if (generation === sessionGeneration && token === accessStore.accessToken && mode === getAuthMode()) userStore.setUserInfo(userInfo);
    return userInfo;
  }

  /** Read current role permissions and replace obsolete menus/routes in this login. */
  async function refreshPermissions() {
    const token = accessStore.accessToken, mode = getAuthMode(), session = sessionGeneration;
    if (!token) return;
    const generation = ++permissionGeneration;
    const isCurrent = () => generation === permissionGeneration && session === sessionGeneration
      && token === accessStore.accessToken && mode === getAuthMode();
    const [userInfo, codes] = await Promise.all([getUserInfoApi(), getAccessCodesApi()]);
    if (!isCurrent()) return;
    const roles = [...(userInfo.roles ?? [])].sort();
    const previous = [...(userStore.userInfo?.roles ?? [])].sort();
    const changed = roles.join('|') !== previous.join('|');
    let generated: Awaited<ReturnType<typeof import('#/router/access')['generateAccess']>>;
    if (changed && accessStore.isAccessChecked) {
      const [{ generateAccess }, { accessRoutes }] = await Promise.all([import('#/router/access'), import('#/router/routes')]);
      if (!isCurrent()) return;
      generated = await generateAccess({ roles, router, routes: accessRoutes }, isCurrent);
      if (!isCurrent() || !generated) return;
    }
    userStore.setUserInfo(userInfo); accessStore.setAccessCodes(codes);
    if (generated) {
      accessStore.setAccessMenus(generated.accessibleMenus); accessStore.setAccessRoutes(generated.accessibleRoutes);
      const current = router.currentRoute.value;
      const target = current.name && router.hasRoute(current.name) ? current.fullPath : userInfo.homePath || '/system/workspace';
      await router.replace({ path: target, force: true });
      if (!isCurrent()) return;
    }
    return { userInfo, codes };
  }

  function $reset() {
    technicalListStateCache.clear();
    loginLoading.value = false;
  }

  return {
    $reset,
    authLogin,
    fetchUserInfo,
    refreshPermissions,
    loginLoading,
    logout,
  };
});
