import type {
  ComponentRecordType,
  GenerateMenuAndRoutesOptions,
} from '@vben/types';

import { generateAccessible } from '@vben/access';
import { createMemoryHistory, createRouter } from 'vue-router';
import type { Router, RouteRecordRaw } from 'vue-router';
import { cloneDeep } from '@vben/utils';
import { preferences } from '@vben/preferences';

import { message } from '#/adapter/naive';
import { getAllMenusApi } from '#/api';
import { BasicLayout, IFrameView } from '#/layouts';
import { $t } from '#/locales';
import { coreRoutes } from './routes/core';

const forbiddenComponent = () => import('#/views/_core/fallback/forbidden.vue');

type AccessResult = Awaited<ReturnType<typeof generateAccessible>>;
function generateAccess(options: GenerateMenuAndRoutesOptions): Promise<AccessResult>;
function generateAccess(options: GenerateMenuAndRoutesOptions, isCurrent: () => boolean): Promise<AccessResult | undefined>;
async function generateAccess(options: GenerateMenuAndRoutesOptions, isCurrent?: () => boolean) {
  const pageMap: ComponentRecordType = import.meta.glob('../views/**/*.vue');

  const layoutMap: ComponentRecordType = {
    BasicLayout,
    IFrameView,
  };

  const configuration = {
    ...options,
    fetchMenuListAsync: async () => {
      message.loading(`${$t('common.loadingMenu')}...`, {
        duration: 1.5,
      });
      return await getAllMenusApi();
    },
    // 可以指定没有权限跳转403页面
    forbiddenComponent,
    // 如果 route.meta.menuVisibleWithForbidden = true
    layoutMap,
    pageMap,
  };
  // Initial generation keeps the template behavior. A permission refresh is
  // staged so a response from an old login cannot mutate the live router.
  if (!isCurrent) {
    replaceAccessRoutes(options.router, options.routes, []);
    return generateAccessible(preferences.app.accessMode, configuration);
  }
  if (!isCurrent()) return;
  const staging = createRouter({ history: createMemoryHistory(), routes: cloneDeep(coreRoutes) });
  const result = await generateAccessible(preferences.app.accessMode, { ...configuration, router: staging });
  if (!isCurrent()) return;
  replaceAccessRoutes(options.router, options.routes, result.accessibleRoutes);
  return result;
}

function replaceAccessRoutes(router: Router, configured: RouteRecordRaw[], accessible: RouteRecordRaw[]) {
  const dynamicNames = new Set<string | symbol>();
  function remove(routes: RouteRecordRaw[]) {
    for (const route of routes) {
      if (route.name) {
        dynamicNames.add(route.name);
        if (router.hasRoute(route.name)) router.removeRoute(route.name);
      }
      if (route.children) remove(route.children);
    }
  }
  remove(configured);
  const root = cloneDeep(coreRoutes.find((route) => route.path === '/'));
  if (!root?.name) throw new Error('Application root route is missing');
  // Recreate the root from core routes; the framework otherwise retains old
  // dynamic children when roles lose access.
  root.children = [...(root.children ?? []).filter((route) => !route.name || !dynamicNames.has(route.name)), ...accessible.filter((route) => !route.meta?.noBasicLayout)];
  if (router.hasRoute(root.name)) router.removeRoute(root.name);
  router.addRoute(root);
  for (const route of accessible) if (route.meta?.noBasicLayout) router.addRoute(route);
}

export { generateAccess };
