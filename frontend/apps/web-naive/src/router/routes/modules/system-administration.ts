import type { RouteRecordRaw } from 'vue-router';
const routes: RouteRecordRaw[] = [{
  name: 'SystemAdministration', path: '/system/administration',
  component: () => import('#/views/system/administration.vue'),
  meta: { title: '系统管理', icon: 'lucide:settings', authority: ['system-admin', 'system-management'] },
}];
export default routes;
