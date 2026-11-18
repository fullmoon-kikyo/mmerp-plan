<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue';
import { NAlert, NButton, NEmpty, NForm, NFormItem, NInput, NModal, NTabPane, NTabs } from 'naive-ui';
import { useAccessStore, useUserStore } from '@vben/stores';
import { useAuthStore } from '#/store';
import ErpPageShell from '#/components/erp/ErpPageShell.vue';
import ErpActionToolbar from '#/components/erp/ErpActionToolbar.vue';
import ErpDataTable from '#/components/erp/ErpDataTable.vue';
import ErpPaginationBar from '#/components/erp/ErpPaginationBar.vue';
import { createSystemUser, getSystemAudit, getSystemUsers, getSystemWorkspace } from '#/api/system';
import type { SystemUserView, SystemWorkspace } from '#/api/system';
import type { components } from '#/api/generated/schema';

const auth = useAuthStore();
const access = useAccessStore(), identity = useUserStore();
const can = (code: string) => access.accessCodes.includes(code);
const tabs = computed(() => [
  { name: 'users', label: '账号管理', visible: can('sys:user:read') || can('sys:user:create') },
  { name: 'audit', label: '操作记录', visible: can('sys:audit:read') },
].filter((tab) => tab.visible));
const active = ref('users');
const workspace = ref<SystemWorkspace>();
const users = ref<SystemUserView[]>([]);
const audit = ref<components['schemas']['AuditView'][]>([]);
const loading = ref(false), saving = ref(false), error = ref(''), formError = ref(''), notice = ref('');
const query = ref(''), page = ref(1), pageSize = ref(20), total = ref(0);
const auditPage = ref(1), auditTotal = ref(0), auditSize = ref(20);
const userDialog = ref(false);
const username = ref(''), displayName = ref(''), password = ref('');
let generation = 0, disposed = false;
const userColumns = [
  { field: 'username', title: '登录名', minWidth: 220 },
  { field: 'displayName', title: '姓名', minWidth: 220 },
];
const auditColumns = [
  { field: 'occurredAt', title: '时间', minWidth: 230 }, { field: 'actorName', title: '操作人', minWidth: 130 },
  { field: 'actionName', title: '操作', minWidth: 150 }, { field: 'subjectUsername', title: '相关账号', minWidth: 150 },
  { field: 'targetName', title: '管理对象', minWidth: 200 },
];
const actionNames: Record<string, string> = { ADMIN_INITIALIZED: '初始化管理员', USER_CREATED: '创建账号', WORKSHOP_CREATED: '历史：创建车间', WORKSHOP_GRANTED: '历史：授权车间', WORKSHOP_SWITCHED: '历史：切换车间', LOGIN: '登录', LOGOUT: '退出', DEPARTMENT_CREATED: '创建部门', DEPARTMENT_UPDATED: '修改部门', DEPARTMENT_DELETED: '删除部门', USER_DEPARTMENT_CHANGED: '调整所属部门', ROLE_CREATED: '创建角色', ROLE_UPDATED: '修改角色', ROLE_DELETED: '删除角色', USER_ROLES_CHANGED: '分配账号角色', SETTING_CREATED: '创建参数', SETTING_UPDATED: '修改参数', SETTING_DELETED: '删除参数', WORKFLOW_DEFINITION_CREATED: '创建审批定义', WORKFLOW_DEFINITION_REVISED: '修订审批定义', WORKFLOW_STARTED: '发起审批', WORKFLOW_APPROVED: '审批通过', WORKFLOW_REJECTED: '审批驳回', WORKFLOW_TRANSFERRED: '审批转办' };
function auditTarget(detail?: string) { try { return detail ? String(JSON.parse(detail).targetName ?? '') : ''; } catch { return ''; } }
const auditRows = computed(() => audit.value.map((row) => ({ ...row, actionName: actionNames[row.action ?? ''] ?? row.action, targetName: auditTarget(row.detail) })));
function message(failure: unknown) { return failure instanceof Error ? failure.message : '请求失败，请重试'; }
async function reload() {
  if (disposed) return;
  const epoch = ++generation; loading.value = true; error.value = ''; users.value = []; audit.value = [];
  try {
    const [current, permissions] = await Promise.all([getSystemWorkspace(), auth.refreshPermissions()]);
    if (epoch !== generation || !permissions) return;
    workspace.value = current;
    if (!can('sys:user:create')) { userDialog.value = false; password.value = ''; }
    if (!tabs.value.some((tab) => tab.name === active.value)) active.value = tabs.value[0]?.name ?? '';
    if (active.value === 'users' && can('sys:user:read')) {
      const result = await getSystemUsers(query.value, page.value, pageSize.value);
      if (epoch !== generation) return;
      users.value = result.items ?? []; total.value = result.total ?? 0;
    } else if (active.value === 'audit' && can('sys:audit:read')) {
      const events = await getSystemAudit(auditPage.value, auditSize.value);
      if (epoch !== generation) return;
      audit.value = events?.items ?? []; auditTotal.value = events?.total ?? 0;
    }
  } catch (failure) { if (epoch === generation) error.value = message(failure); }
  finally { if (epoch === generation) loading.value = false; }
}
function changeTab(value: string | number) { if (!saving.value && !userDialog.value) { active.value = String(value); notice.value = ''; void reload(); } }
function openUser() {
  if (!can('sys:user:create')) return;
  formError.value = ''; username.value = ''; displayName.value = ''; password.value = ''; userDialog.value = true;
}
function close() { if (!saving.value) { userDialog.value = false; password.value = ''; } }
async function save() {
  if (saving.value || !userDialog.value || !can('sys:user:create')) return;
  formError.value = '';
  if (!username.value || !displayName.value.trim() || password.value.length < 12) {
    formError.value = '请填写登录名、姓名及至少 12 位的初始密码'; return;
  }
  saving.value = true;
  try {
    await createSystemUser({ username: username.value, displayName: displayName.value, password: password.value });
    if (disposed) return;
    userDialog.value = false; password.value = ''; notice.value = '账号已创建，请在系统管理中按需分配角色'; await reload();
  } catch (failure) { if (!disposed) formError.value = message(failure); }
  finally { saving.value = false; }
}
function search() { page.value = 1; void reload(); }
onMounted(reload);
onBeforeUnmount(() => { disposed = true; generation++; password.value = ''; });
</script>

<template>
  <ErpPageShell title="工作台" description="机加（模具）· 页面与操作由登录角色权限决定">
    <NAlert v-if="error" type="error" role="alert">{{ error }} <NButton text :disabled="saving" @click="reload">刷新权限与数据</NButton></NAlert>
    <NAlert v-if="notice" type="success" closable @close="notice = ''">{{ notice }}</NAlert>
    <section class="system-identity" aria-label="当前账号">
      <div class="identity-copy"><span class="identity-label">当前账号</span><strong>{{ identity.userInfo?.realName || workspace?.username || '正在读取账号' }}</strong><span class="identity-help">{{ workspace?.username }} · 从左侧菜单进入已获授权的功能</span></div>
      <NButton :loading="loading" :disabled="saving || userDialog" @click="reload">刷新权限与数据</NButton>
    </section>
    <section v-if="tabs.length" class="system-card">
      <NTabs :value="active" type="line" :animated="false" @update:value="changeTab">
        <NTabPane v-for="tab in tabs" :key="tab.name" :name="tab.name" :tab="tab.label" :disabled="saving || userDialog">
          <template v-if="tab.name === 'users'">
            <ErpActionToolbar><NButton v-if="can('sys:user:create')" type="primary" :disabled="loading || saving" @click="openUser">创建账号</NButton><NButton :disabled="loading || saving" @click="reload">刷新</NButton></ErpActionToolbar>
            <template v-if="can('sys:user:read')">
              <form class="system-search" @submit.prevent="search"><label for="system-query">登录名 / 姓名</label><NInput id="system-query" v-model:value="query" placeholder="查询账号" clearable :disabled="loading" /><NButton attr-type="submit" :loading="loading">查询</NButton></form>
              <ErpDataTable v-if="users.length" height="100%" :rows="users" :columns="userColumns" :loading="loading" table-id="system-users" />
              <NEmpty v-else :description="loading ? '正在加载账号' : '没有符合条件的账号'" />
              <ErpPaginationBar :page="page" :page-size="pageSize" :total="total" :disabled="loading || saving" @update:page="(value) => { page = value; reload(); }" @update:page-size="(value) => { pageSize = value; page = 1; reload(); }" />
            </template>
            <NEmpty v-else description="当前角色可创建账号，暂无账号列表查看权限" />
          </template>
          <template v-else>
            <ErpActionToolbar><NButton :loading="loading" @click="reload">刷新记录</NButton></ErpActionToolbar>
            <ErpDataTable v-if="auditRows.length" height="100%" :rows="auditRows" :columns="auditColumns" :loading="loading" table-id="system-audit" />
            <NEmpty v-else :description="loading ? '正在加载操作记录' : '暂无操作记录'" />
            <ErpPaginationBar :page="auditPage" :page-size="auditSize" :total="auditTotal" :disabled="loading || saving" @update:page="(value) => { auditPage = value; reload(); }" @update:page-size="(value) => { auditSize = value; auditPage = 1; reload(); }" />
          </template>
        </NTabPane>
      </NTabs>
    </section>
    <section v-else class="system-card system-start"><h2>{{ loading ? '正在读取权限' : '登录成功' }}</h2><p>可用菜单、页面和操作根据已分配角色显示。如需使用其他功能，请联系管理员调整角色。</p></section>
    <NModal :show="userDialog" preset="card" class="system-dialog" title="创建账号" :mask-closable="!saving" :closable="!saving" :close-on-esc="!saving" @close="close" @update:show="(show) => { if (!show) close(); }">
      <NAlert v-if="formError" type="error" role="alert">{{ formError }}</NAlert>
      <NForm @submit.prevent="save">
        <NFormItem label="登录名" required><NInput v-model:value="username" placeholder="字母、数字或 ._-，不区分大小写" :maxlength="64" :disabled="saving" /></NFormItem>
        <NFormItem label="姓名" required><NInput v-model:value="displayName" :maxlength="80" :disabled="saving" /></NFormItem>
        <NFormItem label="初始密码" required><NInput v-model:value="password" type="password" autocomplete="new-password" :maxlength="256" placeholder="至少 12 位" :disabled="saving" /></NFormItem>
        <div class="system-form-actions"><NButton :disabled="saving" @click="close">取消</NButton><NButton type="primary" attr-type="submit" :loading="saving">保存</NButton></div>
      </NForm>
    </NModal>
  </ErpPageShell>
</template>

<style scoped>
.system-identity { display: flex; flex-shrink: 0; align-items: center; justify-content: space-between; gap: var(--erp-space-4); padding: var(--erp-space-4); background: var(--erp-color-primary-soft); border: 1px solid var(--erp-color-border); border-left: 4px solid var(--erp-color-primary); border-radius: var(--erp-radius-card); }
.identity-copy { display: flex; flex-direction: column; gap: var(--erp-space-1); }
.identity-label, .identity-help { color: var(--erp-color-text-secondary); font-size: var(--erp-font-size-xs); }
.identity-copy strong { font-size: var(--erp-font-size-title); color: var(--erp-color-text-primary); }
.system-card { background: var(--erp-color-surface); border: 1px solid var(--erp-color-border); border-radius: var(--erp-radius-card); min-height: 0; flex: 1; display: flex; flex-direction: column; overflow: hidden; }
.system-card :deep(.n-tabs) { height: 100%; }
.system-card :deep(.n-tabs-pane-wrapper) { flex: 1; min-height: 0; }
.system-card :deep(.n-tab-pane) { display: flex; flex-direction: column; min-height: 0; height: 100%; }
.system-search { display: flex; align-items: center; gap: var(--erp-space-3); padding: var(--erp-space-4); }
.system-search .n-input { width: 260px; }
:global(.system-dialog) { width: 520px; max-width: calc(100vw - 32px); }
.system-form-actions { display: flex; justify-content: flex-end; gap: var(--erp-space-2); }
.system-start { padding: var(--erp-space-6); }
.system-start p { margin: var(--erp-space-4) 0; color: var(--erp-color-text-secondary); }
@media (max-width: 900px) { .system-identity { align-items: flex-start; flex-direction: column; } }
</style>
