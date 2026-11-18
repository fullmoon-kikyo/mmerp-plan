<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue';
import { NAlert, NButton, NEmpty, NForm, NFormItem, NInput, NModal, NSelect, NTabPane, NTabs, NTag } from 'naive-ui';
import { useUserStore } from '@vben/stores';
import ErpPageShell from '#/components/erp/ErpPageShell.vue';
import ErpActionToolbar from '#/components/erp/ErpActionToolbar.vue';
import ErpDataTable from '#/components/erp/ErpDataTable.vue';
import ErpPaginationBar from '#/components/erp/ErpPaginationBar.vue';
import { createSystemUser, createSystemWorkshop, getSystemAudit, getSystemContext, getSystemUsers, getSystemWorkshops, getSystemWorkspace, grantSystemWorkshops, switchSystemWorkshop } from '#/api/system';
import type { SystemContext, SystemUserView, SystemWorkspace, Workshop } from '#/api/system';
import type { components } from '#/api/generated/schema';

const administrator = computed(() => useUserStore().userInfo?.roles?.includes('system-admin') ?? false);
const context = ref<SystemContext>();
const workspace = ref<SystemWorkspace>();
const workshops = ref<Workshop[]>([]);
const users = ref<SystemUserView[]>([]);
const audit = ref<components['schemas']['AuditView'][]>([]);
const loading = ref(false), saving = ref(false), error = ref(''), formError = ref('');
const selectedWorkshop = ref<string | null>(null);
const query = ref(''), page = ref(1), pageSize = ref(20), total = ref(0);
const auditPage = ref(1), auditTotal = ref(0), auditSize = ref(20);
const dialog = ref<'user' | 'workshop' | 'grant' | null>(null);
const username = ref(''), displayName = ref(''), password = ref(''), workshopName = ref('');
const grantedIds = ref<string[]>([]), grantUser = ref<SystemUserView>();
let generation = 0;
const options = computed(() => (context.value?.workshops ?? []).map((w) => ({ label: w.name ?? '', value: w.id! })));
const allOptions = computed(() => workshops.value.map((w) => ({ label: w.name ?? '', value: w.id! })));
const workshopNames = (ids?: string[]) => ids?.map((id) => workshops.value.find((w) => w.id === id)?.name ?? id).join('、') || '未分配';
const rows = computed(() => users.value.map((u) => ({ ...u, workshopNames: workshopNames(u.workshopIds) })));
const userColumns = [
  { field: 'username', title: '登录名', minWidth: 180 },
  { field: 'displayName', title: '姓名', minWidth: 160 },
  { field: 'workshopNames', title: '授权车间', minWidth: 260 },
  { field: 'actions', title: '操作', width: 120, fixed: 'right' as const, slots: { default: 'actions' } },
];
const auditColumns = [
  { field: 'occurredAt', title: '时间', minWidth: 230 }, { field: 'actorName', title: '操作人', minWidth: 130 },
  { field: 'actionName', title: '操作', minWidth: 150 }, { field: 'subjectUsername', title: '相关账号', minWidth: 150 },
  { field: 'targetName', title: '管理对象', minWidth: 160 }, { field: 'fromWorkshop', title: '原车间', minWidth: 160 }, { field: 'toWorkshop', title: '目标车间', minWidth: 160 },
];
const actionNames: Record<string, string> = { ADMIN_INITIALIZED: '初始化管理员', USER_CREATED: '创建账号', WORKSHOP_CREATED: '创建车间', WORKSHOP_GRANTED: '授权车间', WORKSHOP_SWITCHED: '切换车间', LOGIN: '登录', LOGOUT: '退出', DEPARTMENT_CREATED: '创建部门', DEPARTMENT_UPDATED: '修改部门', DEPARTMENT_DELETED: '删除部门', USER_DEPARTMENT_CHANGED: '调整所属部门', ROLE_CREATED: '创建角色', ROLE_UPDATED: '修改角色', ROLE_DELETED: '删除角色', USER_ROLES_CHANGED: '分配账号角色', SETTING_CREATED: '创建参数', SETTING_UPDATED: '修改参数', SETTING_DELETED: '删除参数', WORKFLOW_DEFINITION_CREATED: '创建审批定义', WORKFLOW_DEFINITION_REVISED: '修订审批定义', WORKFLOW_STARTED: '发起审批', WORKFLOW_APPROVED: '审批通过', WORKFLOW_REJECTED: '审批驳回', WORKFLOW_TRANSFERRED: '审批转办' };
function auditTarget(detail?: string) { try { return detail ? String(JSON.parse(detail).targetName ?? '') : ''; } catch { return ''; } }
const auditRows = computed(() => audit.value.map((a) => ({ ...a, actionName: actionNames[a.action ?? ''] ?? a.action, targetName: auditTarget(a.detail) })));
function message(failure: unknown) { return failure instanceof Error ? failure.message : '请求失败，请重试'; }
async function reload() {
  const epoch = ++generation; loading.value = true; error.value = ''; workspace.value = undefined;
  try {
    const next = await getSystemContext();
    if (epoch !== generation) return;
    context.value = next; selectedWorkshop.value = next.workshopId ?? null;
    if (next.workshopId) {
      const current = await getSystemWorkspace(next.version ?? 0);
      if (epoch !== generation) return;
      workspace.value = current;
    }
    if (administrator.value) {
      const [all, accountPage, events] = await Promise.all([getSystemWorkshops(), getSystemUsers(query.value, page.value, pageSize.value), getSystemAudit(auditPage.value, auditSize.value)]);
      if (epoch !== generation) return;
      workshops.value = all; users.value = accountPage.items ?? []; total.value = accountPage.total ?? 0;
      audit.value = events?.items ?? []; auditTotal.value = events?.total ?? 0;
    }
  } catch (failure) { if (epoch === generation) error.value = message(failure); }
  finally { if (epoch === generation) loading.value = false; }
}
async function changeWorkshop() {
  if (!context.value || !selectedWorkshop.value || saving.value || dialog.value) return;
  saving.value = true; error.value = ''; ++generation; workspace.value = undefined;
  try {
    await switchSystemWorkshop(selectedWorkshop.value, context.value.version ?? 0);
    query.value = ''; page.value = 1; users.value = []; audit.value = []; auditPage.value = 1;
    await reload();
  } catch (failure) { error.value = message(failure); }
  finally { saving.value = false; }
}
function open(kind: 'user' | 'workshop' | 'grant', user?: SystemUserView) {
  formError.value = ''; username.value = ''; displayName.value = ''; password.value = ''; workshopName.value = '';
  grantUser.value = user; grantedIds.value = user?.workshopIds ? [...user.workshopIds] : []; dialog.value = kind;
}
function close() { if (!saving.value) { dialog.value = null; password.value = ''; } }
async function save() {
  if (saving.value) return;
  formError.value = '';
  if (dialog.value === 'user' && (!username.value || !displayName.value.trim() || password.value.length < 12)) {
    formError.value = '请填写登录名、姓名及至少 12 位的初始密码'; return;
  }
  if (dialog.value === 'workshop' && !workshopName.value.trim()) { formError.value = '请填写车间名称'; return; }
  if (dialog.value === 'grant' && !grantedIds.value.length) { formError.value = '请选择至少一个授权车间'; return; }
  saving.value = true;
  try {
    if (dialog.value === 'user') await createSystemUser({ username: username.value, displayName: displayName.value, password: password.value, workshopIds: grantedIds.value });
    else if (dialog.value === 'workshop') await createSystemWorkshop(workshopName.value);
    else if (grantUser.value?.id) await grantSystemWorkshops(grantUser.value.id, grantedIds.value);
    dialog.value = null; password.value = ''; await reload();
  } catch (failure) { formError.value = message(failure); }
  finally { saving.value = false; }
}
function search() { page.value = 1; void reload(); }
onMounted(reload);
onBeforeUnmount(() => { generation++; password.value = ''; });
</script>

<template>
  <ErpPageShell title="车间工作台" description="机加（模具）· 当前车间与账号授权">
    <NAlert v-if="error" type="error" role="alert">{{ error }} <NButton text :disabled="saving" @click="reload">刷新上下文</NButton></NAlert>
    <section class="system-scope" aria-label="当前车间">
      <div class="scope-copy"><span class="scope-label">当前业务车间</span><strong>{{ workspace?.workshopName ?? '尚未选择车间' }}</strong><span class="scope-help">{{ !loading && !context?.workshops?.length ? (administrator ? '尚未分配车间，请创建车间后为自己及使用人员授权' : '尚未分配车间，请联系系统管理员') : context?.workshopId ? '业务数据按当前车间读取' : '选择已授权车间后开始工作' }}</span></div>
      <div class="scope-controls"><NSelect v-model:value="selectedWorkshop" filterable aria-label="选择车间" placeholder="选择授权车间" :options="options" :disabled="loading || saving || !!dialog" /><NButton type="primary" :loading="saving" :disabled="loading || !!dialog || !selectedWorkshop || selectedWorkshop === context?.workshopId" @click="changeWorkshop">切换车间</NButton></div>
    </section>
    <section v-if="administrator" class="system-card">
      <NTabs type="line" animated>
        <NTabPane name="users" tab="账号管理">
          <ErpActionToolbar><NButton type="primary" :disabled="loading || saving" @click="open('user')">创建账号</NButton><NButton :disabled="loading || saving" @click="reload">刷新</NButton><template #end><NTag size="small" type="info">系统管理员</NTag></template></ErpActionToolbar>
          <form class="system-search" @submit.prevent="search"><label for="system-query">登录名 / 姓名</label><NInput id="system-query" v-model:value="query" placeholder="查询账号" clearable :disabled="loading" /><NButton attr-type="submit" :loading="loading">查询</NButton></form>
          <ErpDataTable v-if="rows.length" height="100%" :rows="rows" :columns="userColumns" :loading="loading" table-id="system-users"><template #actions="{ row }"><NButton size="small" :disabled="saving" @click="open('grant', row as SystemUserView)">授权车间</NButton></template></ErpDataTable>
          <NEmpty v-else :description="loading ? '正在加载账号' : '没有符合条件的账号'" />
          <ErpPaginationBar :page="page" :page-size="pageSize" :total="total" :disabled="loading || saving" @update:page="(v) => { page = v; reload(); }" @update:page-size="(v) => { pageSize = v; page = 1; reload(); }" />
        </NTabPane>
        <NTabPane name="workshops" tab="车间管理">
          <ErpActionToolbar><NButton type="primary" :disabled="loading || saving" @click="open('workshop')">创建车间</NButton></ErpActionToolbar>
          <ul v-if="workshops.length" class="workshop-list"><li v-for="w in workshops" :key="w.id">{{ w.name }}</li></ul><NEmpty v-else description="尚未建立车间，请先创建实际使用的车间" />
        </NTabPane>
        <NTabPane name="audit" tab="操作记录">
          <ErpActionToolbar><NButton :loading="loading" @click="reload">刷新记录</NButton></ErpActionToolbar>
          <ErpDataTable v-if="auditRows.length" height="100%" :rows="auditRows" :columns="auditColumns" :loading="loading" table-id="system-audit" />
          <NEmpty v-else description="暂无操作记录" />
          <ErpPaginationBar :page="auditPage" :page-size="auditSize" :total="auditTotal" :disabled="loading || saving" @update:page="(v) => { auditPage = v; reload(); }" @update:page-size="(v) => { auditSize = v; auditPage = 1; reload(); }" />
        </NTabPane>
      </NTabs>
    </section>
    <section v-else class="system-card system-start"><h2>车间身份已建立</h2><p>当前车间决定本次工作范围。如需使用其他车间，请联系管理员调整授权。</p><NButton :loading="loading" @click="reload">刷新车间信息</NButton></section>
    <NModal :show="!!dialog" preset="card" class="system-dialog" :title="dialog === 'user' ? '创建账号' : dialog === 'workshop' ? '创建车间' : `授权车间 · ${grantUser?.username ?? ''}`" :mask-closable="!saving" :closable="!saving" :close-on-esc="!saving" @close="close" @update:show="(v) => { if (!v) close(); }">
      <NAlert v-if="formError" type="error" role="alert">{{ formError }}</NAlert>
      <NForm @submit.prevent="save">
        <template v-if="dialog === 'user'"><NFormItem label="登录名" required><NInput v-model:value="username" placeholder="字母、数字或 ._-，不区分大小写" :maxlength="64" :disabled="saving" /></NFormItem><NFormItem label="姓名" required><NInput v-model:value="displayName" :maxlength="80" :disabled="saving" /></NFormItem><NFormItem label="初始密码" required><NInput v-model:value="password" type="password" autocomplete="new-password" :maxlength="256" placeholder="至少 12 位" :disabled="saving" /></NFormItem></template>
        <NFormItem v-if="dialog === 'workshop'" label="车间名称" required><NInput v-model:value="workshopName" :maxlength="80" :disabled="saving" /></NFormItem>
        <NFormItem v-else label="授权车间"><NSelect v-model:value="grantedIds" multiple filterable aria-label="授权车间" placeholder="选择可使用的车间" :options="allOptions" :disabled="saving" /><template #feedback>车间授权只追加；本页不撤销已有授权。</template></NFormItem>
        <div class="system-form-actions"><NButton :disabled="saving" @click="close">取消</NButton><NButton type="primary" attr-type="submit" :loading="saving">保存</NButton></div>
      </NForm>
    </NModal>
  </ErpPageShell>
</template>

<style scoped>
.system-scope { display: flex; flex-shrink: 0; justify-content: space-between; gap: var(--erp-space-4); padding: var(--erp-space-4); background: var(--erp-color-primary-soft); border: 1px solid var(--erp-color-border); border-left: 4px solid var(--erp-color-primary); border-radius: var(--erp-radius-card); }
.scope-copy { display: flex; flex-direction: column; gap: var(--erp-space-1); }
.scope-label, .scope-help { color: var(--erp-color-text-secondary); font-size: var(--erp-font-size-xs); }
.scope-copy strong { font-size: var(--erp-font-size-title); color: var(--erp-color-text-primary); }
.scope-controls { display: flex; align-items: center; gap: var(--erp-space-3); width: 360px; }
.scope-controls .n-select { flex: 1; }
.system-card { background: var(--erp-color-surface); border: 1px solid var(--erp-color-border); border-radius: var(--erp-radius-card); min-height: 0; flex: 1; display: flex; flex-direction: column; overflow: hidden; }
.system-card :deep(.n-tabs) { height: 100%; }
.system-card :deep(.n-tabs-pane-wrapper) { flex: 1; min-height: 0; }
.system-card :deep(.n-tab-pane) { display: flex; flex-direction: column; min-height: 0; height: 100%; }
.system-search { display: flex; align-items: center; gap: var(--erp-space-3); padding: var(--erp-space-4); }
.system-search .n-input { width: 260px; }
:global(.system-dialog) { width: 520px; max-width: calc(100vw - 32px); }
.system-form-actions { display: flex; justify-content: flex-end; gap: var(--erp-space-2); }
.workshop-list, .system-start { padding: var(--erp-space-6); }
.workshop-list li { padding: var(--erp-space-3); border-bottom: 1px solid var(--erp-color-border); }
.system-start p { margin: var(--erp-space-4) 0; color: var(--erp-color-text-secondary); }
@media (max-width: 900px) { .system-scope { flex-direction: column; } .scope-controls { width: 100%; } }
</style>
