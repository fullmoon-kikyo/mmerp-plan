import type { RouteRecordRaw } from 'vue-router';
const routes: RouteRecordRaw[] = [{ name: 'SystemWorkspace', path: '/system/workspace', component: () => import('#/views/system/index.vue'), meta: { title: '车间工作台', icon: 'lucide:clipboard-check', affixTab: true, authority: ['system-user'] } }];
export default routes;
