import type { RouteRecordRaw } from 'vue-router';
const routes: RouteRecordRaw[] = [{
  name: 'WorkflowCenter', path: '/workflow/center',
  component: () => import('#/views/workflow/index.vue'),
  meta: { title: '审批中心', icon: 'lucide:clipboard-check', authority: ['system-admin', 'workflow-user'] },
}];
export default routes;
