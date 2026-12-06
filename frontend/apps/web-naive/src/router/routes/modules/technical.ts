import type { RouteRecordRaw } from 'vue-router';
const routes: RouteRecordRaw[] = [{ name: 'TechnicalValidation', path: '/technical-validation', component: () => import('#/views/technical/index.vue'), meta: { title: '技术验证记录', icon: 'lucide:clipboard-check', affixTab: true, authority: ['technical'] } }];
export default routes;
