import { beforeEach, describe, expect, it, vi } from 'vitest';
import { createPinia, setActivePinia } from 'pinia';

const context = vi.hoisted(() => {
  const access = {
    accessToken: 'login-a' as string | null, accessCodes: ['sys:user:read'], isAccessChecked: true, loginExpired: false,
    $reset: vi.fn(), setAccessToken: vi.fn(), setAccessCodes: vi.fn(), setAccessMenus: vi.fn(), setAccessRoutes: vi.fn(), setLoginExpired: vi.fn(),
  };
  const user = { userInfo: null as null | { userId: string; username: string; realName: string; roles: string[]; homePath: string }, setUserInfo: vi.fn(), $reset: vi.fn() };
  return {
    access, user, mode: 'system',
    router: { currentRoute: { value: { name: 'SystemAdministration', fullPath: '/system/administration' } }, hasRoute: vi.fn(), replace: vi.fn(), push: vi.fn() },
    api: { getAccessCodesApi: vi.fn(), getUserInfoApi: vi.fn(), loginApi: vi.fn(), logoutApi: vi.fn() },
    generateAccess: vi.fn(),
  };
});
vi.mock('vue-router', () => ({ useRouter: () => context.router }));
vi.mock('@vben/stores', () => ({
  useAccessStore: () => context.access,
  useUserStore: () => context.user,
  resetAllStores: () => { context.access.accessToken = null; context.access.accessCodes = []; context.user.userInfo = null; },
}));
vi.mock('@vben/constants', () => ({ LOGIN_PATH: '/auth/login' }));
vi.mock('@vben/preferences', () => ({ preferences: { app: { defaultHomePath: '/technical-validation' } } }));
vi.mock('#/adapter/naive', () => ({ notification: { success: vi.fn() } }));
vi.mock('#/api', () => context.api);
vi.mock('#/locales', () => ({ $t: (key: string) => key }));
vi.mock('#/views/technical/list-state', () => ({ technicalListStateCache: { clear: vi.fn() } }));
vi.mock('#/utils/auth-mode', () => ({ getAuthMode: () => context.mode, setAuthMode: (mode: string) => { context.mode = mode; } }));
vi.mock('#/router/access', () => ({ generateAccess: context.generateAccess }));
vi.mock('#/router/routes', () => ({ accessRoutes: [{ name: 'SystemWorkspace', path: '/system/workspace' }] }));

import { useAuthStore } from './auth';

function identity(id: string, roles: string[]) {
  return { userId: id, username: `user-${id}`, realName: `人员${id}`, roles, homePath: '/system/workspace' };
}
function deferred<T>() {
  let resolve!: (value: T) => void;
  const promise = new Promise<T>((done) => { resolve = done; });
  return { promise, resolve };
}

beforeEach(() => {
  vi.clearAllMocks(); setActivePinia(createPinia()); context.mode = 'system';
  context.access.accessToken = 'login-a'; context.access.accessCodes = ['sys:user:read']; context.access.isAccessChecked = true; context.access.loginExpired = false;
  context.user.userInfo = identity('1', ['system-user', 'system-management', 'account-reader']);
  context.access.$reset.mockImplementation(() => { context.access.accessToken = null; context.access.accessCodes = []; });
  context.user.$reset.mockImplementation(() => { context.user.userInfo = null; });
  context.access.setAccessToken.mockImplementation((token) => { context.access.accessToken = token; });
  context.access.setAccessCodes.mockImplementation((codes) => { context.access.accessCodes = codes; });
  context.user.setUserInfo.mockImplementation((user) => { context.user.userInfo = user; });
  context.api.logoutApi.mockResolvedValue(undefined);
  context.router.replace.mockResolvedValue(undefined); context.router.push.mockResolvedValue(undefined);
  context.router.hasRoute.mockImplementation((name) => name === 'SystemWorkspace');
  context.router.currentRoute.value = { name: 'SystemAdministration', fullPath: '/system/administration' };
  context.generateAccess.mockResolvedValue({ accessibleMenus: [{ name: '工作台', path: '/system/workspace' }], accessibleRoutes: [{ name: 'SystemWorkspace', path: '/system/workspace' }] });
});

describe('current-login permission refresh', () => {
  it('replaces menus and routes and leaves a page revoked by the new roles', async () => {
    context.api.getUserInfoApi.mockResolvedValue(identity('1', ['system-user'])); context.api.getAccessCodesApi.mockResolvedValue([]);
    const result = await useAuthStore().refreshPermissions();
    expect(result?.codes).toEqual([]);
    expect(context.generateAccess).toHaveBeenCalledOnce();
    expect(context.generateAccess.mock.calls[0]?.[0].roles).toEqual(['system-user']);
    expect(context.generateAccess.mock.calls[0]?.[1]()).toBe(true);
    expect(context.access.setAccessMenus).toHaveBeenCalledWith([{ name: '工作台', path: '/system/workspace' }]);
    expect(context.router.replace).toHaveBeenCalledWith({ path: '/system/workspace', force: true });
    expect(context.user.userInfo?.roles).toEqual(['system-user']);
  });

  it('ignores identity and permissions that arrive after logout', async () => {
    const user = deferred<ReturnType<typeof identity>>(), codes = deferred<string[]>();
    context.api.getUserInfoApi.mockReturnValue(user.promise); context.api.getAccessCodesApi.mockReturnValue(codes.promise);
    const auth = useAuthStore(), pending = auth.refreshPermissions(); await auth.logout(false);
    user.resolve(identity('1', ['system-user', 'system-management'])); codes.resolve(['sys:user:read']);
    expect(await pending).toBeUndefined(); expect(context.access.accessCodes).toEqual([]); expect(context.user.userInfo).toBeNull();
    expect(context.generateAccess).not.toHaveBeenCalled(); expect(context.access.setAccessMenus).not.toHaveBeenCalled();
  });

  it('keeps the latest refresh when an older request finishes later', async () => {
    const oldUser = deferred<ReturnType<typeof identity>>(), oldCodes = deferred<string[]>();
    context.api.getUserInfoApi.mockReturnValueOnce(oldUser.promise).mockResolvedValueOnce(identity('1', ['system-user']));
    context.api.getAccessCodesApi.mockReturnValueOnce(oldCodes.promise).mockResolvedValueOnce([]);
    const auth = useAuthStore(), old = auth.refreshPermissions(); await auth.refreshPermissions();
    oldUser.resolve(identity('1', ['system-user', 'system-management', 'account-reader'])); oldCodes.resolve(['sys:user:read']);
    expect(await old).toBeUndefined(); expect(context.access.accessCodes).toEqual([]); expect(context.generateAccess).toHaveBeenCalledOnce();
  });

  it('does not apply an old login refresh after a different account signs in', async () => {
    const oldUser = deferred<ReturnType<typeof identity>>(), oldCodes = deferred<string[]>();
    context.api.getUserInfoApi.mockReturnValueOnce(oldUser.promise).mockResolvedValueOnce(identity('2', ['system-user']));
    context.api.getAccessCodesApi.mockReturnValueOnce(oldCodes.promise).mockResolvedValueOnce([]);
    context.api.loginApi.mockResolvedValue({ accessToken: 'login-b' });
    const auth = useAuthStore(), old = auth.refreshPermissions();
    await auth.authLogin({ username: 'user-2', password: 'synthetic-test-password' }, undefined, 'system');
    oldUser.resolve(identity('1', ['system-admin'])); oldCodes.resolve(['sys:user:read']);
    expect(await old).toBeUndefined(); expect(context.access.accessToken).toBe('login-b'); expect(context.user.userInfo?.userId).toBe('2');
    expect(context.access.accessCodes).toEqual([]); expect(context.generateAccess).not.toHaveBeenCalled();
  });
});
