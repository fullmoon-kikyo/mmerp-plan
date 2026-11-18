<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue';
import { NAlert, NButton, NCheckbox, NCheckboxGroup, NForm, NFormItem, NInput, NInputNumber, NModal, NSelect, NSwitch, NTabPane, NTabs, NTag, NTreeSelect } from 'naive-ui';
import { updatePreferences } from '@vben/preferences';
import { useAccessStore } from '@vben/stores';
import { useAuthStore } from '#/store';
import { getSystemUsers } from '#/api/system';
import { ApiError } from '#/api/client';
import type { SystemUserView } from '#/api/system';
import { assignDepartment, assignRoles, deleteDepartment, deleteRole, deleteSetting, getDepartments, getPermissions, getRoles, getRolesPage, getSettingsPage, saveDepartment, saveRole, saveSetting } from '#/api/system-administration';
import type { Department, Permission, Role, Setting } from '#/api/system-administration';
import ErpPageShell from '#/components/erp/ErpPageShell.vue';
import ErpActionToolbar from '#/components/erp/ErpActionToolbar.vue';
import ErpDataTable from '#/components/erp/ErpDataTable.vue';
import ErpEmptyState from '#/components/erp/ErpEmptyState.vue';
import ErpPaginationBar from '#/components/erp/ErpPaginationBar.vue';

const auth = useAuthStore();
const access = useAccessStore();
const can = (code: string) => access.accessCodes.includes(code);
const tabs = computed(() => [
  { name: 'departments', label: '部门管理', visible: can('sys:dept:read') },
  { name: 'roles', label: '角色权限', visible: can('sys:role:read') },
  { name: 'members', label: '账号归属', visible: can('sys:user:read') },
  { name: 'settings', label: '系统设置', visible: can('sys:setting:read') },
].filter((tab) => tab.visible));
const active = ref('departments');
const departments = ref<Department[]>([]), roles = ref<Role[]>([]), settings = ref<Setting[]>([]), permissions = ref<Permission[]>([]);
const users = ref<SystemUserView[]>([]);
const loading = ref(false), saving = ref(false), error = ref(''), formError = ref(''), notice = ref(''), formConflict = ref(false);
const page = ref(1), pageSize = ref(20), total = ref(0), query = ref('');
const dialog = ref<'department' | 'role' | 'setting' | 'user-roles' | 'user-department' | null>(null);
const editedId = ref<string>(), expectedVersion = ref(0), name = ref(''), key = ref(''), value = ref('');
const parentId = ref<string | null>(null), sortOrder = ref<number | null>(0), enabled = ref(true), selectedPermissions = ref<string[]>([]), selectedRoles = ref<string[]>([]);
const selectedUser = ref<SystemUserView>();
const removal = ref<{ kind: 'department' | 'role' | 'setting'; id: string; name: string; version: number }>();
let generation = 0, disposed = false;
const departmentColumns = [{ field: 'hierarchyName', title: '部门名称', minWidth: 200 }, { field: 'parentName', title: '上级部门', minWidth: 200 }, { field: 'sortOrder', title: '排序', width: 100 }, { field: 'actions', title: '操作', width: 170, fixed: 'right' as const, slots: { default: 'actions' } }];
const roleColumns = [{ field: 'name', title: '角色名称', minWidth: 160 }, { field: 'roleKey', title: '角色编码', minWidth: 170 }, { field: 'statusName', title: '状态', width: 100 }, { field: 'permissionCount', title: '权限数', width: 100 }, { field: 'actions', title: '操作', width: 170, fixed: 'right' as const, slots: { default: 'actions' } }];
const settingColumns = [{ field: 'name', title: '参数名称', minWidth: 170 }, { field: 'settingKey', title: '参数键名', minWidth: 190 }, { field: 'value', title: '参数值', minWidth: 240 }, { field: 'kindName', title: '类型', width: 100 }, { field: 'actions', title: '操作', width: 170, fixed: 'right' as const, slots: { default: 'actions' } }];
const memberColumns = [{ field: 'username', title: '登录名', minWidth: 170 }, { field: 'displayName', title: '姓名', minWidth: 140 }, { field: 'departmentName', title: '部门', minWidth: 160 }, { field: 'roleNames', title: '角色', minWidth: 200 }, { field: 'actions', title: '操作', width: 210, fixed: 'right' as const, slots: { default: 'actions' } }];
const departmentRows = computed(() => {
  const result: Array<Department & { hierarchyName: string; parentName: string }> = [], visited = new Set<string>();
  function append(row: Department, depth: number) {
    if (!row.id || visited.has(row.id)) return;
    visited.add(row.id);
    result.push({ ...row, hierarchyName: `${'　'.repeat(depth)}${depth ? '└ ' : ''}${row.name ?? ''}`, parentName: departments.value.find((p) => p.id === row.parentId)?.name ?? '顶级部门' });
    for (const child of departments.value) if (child.parentId === row.id) append(child, depth + 1);
  }
  for (const row of departments.value) if (!row.parentId) append(row, 0);
  for (const row of departments.value) append(row, 0);
  return result;
});
const roleRows = computed(() => roles.value.map((row) => ({ ...row, statusName: row.enabled ? '启用' : '停用', permissionCount: row.permissions?.length ?? 0 })));
const settingRows = computed(() => settings.value.map((row) => ({ ...row, kindName: row.builtIn ? '内置' : '自定义' })));
const memberRows = computed(() => users.value.map((row) => ({ ...row, departmentName: departments.value.find((d) => d.id === row.departmentId)?.name ?? '未分配', roleNames: row.roleIds?.map((id) => roles.value.find((r) => r.id === id)?.name ?? id).join('、') || '未分配' })));
const roleOptions = computed(() => roles.value.map((role) => ({ label: `${role.name}${role.enabled ? '' : '（停用）'}`, value: role.id!, disabled: !role.enabled })));
type TreeNode = { key: string; label: string; children?: TreeNode[] };
const departmentOptions = computed(() => {
  const excluded = new Set<string>();
  if (dialog.value === 'department' && editedId.value) {
    excluded.add(editedId.value);
    let previous = 0;
    while (previous !== excluded.size) {
      previous = excluded.size;
      for (const row of departments.value) if (row.parentId && excluded.has(row.parentId) && row.id) excluded.add(row.id);
    }
  }
  const nodes = new Map<string, TreeNode>();
  for (const row of departments.value) if (row.id && !excluded.has(row.id)) nodes.set(row.id, { key: row.id, label: row.name ?? '' });
  const roots: TreeNode[] = [];
  for (const row of departments.value) {
    const node = nodes.get(row.id!); if (!node) continue;
    const parent = row.parentId ? nodes.get(row.parentId) : undefined;
    if (parent) (parent.children ??= []).push(node); else roots.push(node);
  }
  return roots;
});
const title = computed(() => dialog.value === 'role' ? `${editedId.value ? '编辑' : '新增'}角色` : dialog.value === 'department' ? `${editedId.value ? '编辑' : '新增'}部门` : dialog.value === 'setting' ? `${editedId.value ? '编辑' : '新增'}参数` : dialog.value === 'user-roles' ? `分配角色 · ${selectedUser.value?.username ?? ''}` : `归属部门 · ${selectedUser.value?.username ?? ''}`);
const failureMessage = (failure: unknown) => failure instanceof Error ? failure.message : '请求失败，请稍后重试';
async function reload() {
  if (disposed) return;
  const epoch = ++generation; loading.value = true; error.value = '';
  try {
    const currentPermissions = await auth.refreshPermissions();
    if (epoch !== generation || !currentPermissions) return;
    if (!tabs.value.some((tab) => tab.name === active.value)) active.value = tabs.value[0]?.name ?? '';
    if (active.value === 'departments') {
      const result = await getDepartments(); if (epoch === generation) departments.value = result;
    } else if (active.value === 'roles') {
      const [items, catalog] = await Promise.all([getRolesPage(query.value, page.value, pageSize.value), getPermissions()]);
      if (epoch === generation) { roles.value = items.items ?? []; total.value = items.total ?? 0; permissions.value = catalog; }
    } else if (active.value === 'settings') {
      const result = await getSettingsPage(query.value, page.value, pageSize.value); if (epoch === generation) { settings.value = result.items ?? []; total.value = result.total ?? 0; }
    } else if (active.value === 'members') {
      const [members, org, catalog] = await Promise.all([getSystemUsers(query.value, page.value, pageSize.value), can('sys:dept:read') ? getDepartments() : Promise.resolve([]), can('sys:role:read') ? getRoles() : Promise.resolve([])]);
      if (epoch === generation) { users.value = members.items ?? []; total.value = members.total ?? 0; departments.value = org; roles.value = catalog; }
    }
  } catch (failure) { if (epoch === generation) error.value = failureMessage(failure); }
  finally { if (epoch === generation) loading.value = false; }
}
function switchTab(next: string | number) { if (!saving.value && !dialog.value) { active.value = String(next); notice.value = ''; query.value = ''; page.value = 1; void reload(); } }
function open(kind: 'department' | 'role' | 'setting', row?: Department | Role | Setting) {
  editedId.value = row?.id; expectedVersion.value = row?.version ?? 0; name.value = row?.name ?? ''; key.value = ''; value.value = ''; parentId.value = null; sortOrder.value = 0; enabled.value = true; selectedPermissions.value = []; formError.value = '';
  if (kind === 'department' && row) { parentId.value = (row as Department).parentId ?? null; sortOrder.value = (row as Department).sortOrder ?? 0; }
  if (kind === 'role' && row) { key.value = (row as Role).roleKey ?? ''; enabled.value = (row as Role).enabled ?? false; selectedPermissions.value = [...((row as Role).permissions ?? [])]; }
  if (kind === 'setting' && row) { key.value = (row as Setting).settingKey ?? ''; value.value = (row as Setting).value ?? ''; }
  formConflict.value = false; dialog.value = kind;
}
function openMember(kind: 'user-roles' | 'user-department', row: SystemUserView) {
  selectedUser.value = row; expectedVersion.value = row.version ?? 0; selectedRoles.value = [...(row.roleIds ?? [])]; parentId.value = row.departmentId ?? null; formError.value = ''; formConflict.value = false; dialog.value = kind;
}
function close() { if (!saving.value) dialog.value = null; }
function refreshAfterConflict() { if (!saving.value) { dialog.value = null; removal.value = undefined; formError.value = ''; void reload(); } }
async function save() {
  if (saving.value) return;
  formError.value = ''; formConflict.value = false;
  if (['role', 'department', 'setting'].includes(dialog.value ?? '') && !name.value.trim()) { formError.value = '请填写名称'; return; }
  if (['role', 'setting'].includes(dialog.value ?? '') && !key.value.trim()) { formError.value = '请填写编码或键名'; return; }
  saving.value = true;
  try {
    if (dialog.value === 'role') await saveRole(editedId.value, { roleKey: key.value, name: name.value, enabled: enabled.value, expectedVersion: expectedVersion.value, permissions: selectedPermissions.value });
    else if (dialog.value === 'department') await saveDepartment(editedId.value, { parentId: parentId.value ?? undefined, name: name.value, sortOrder: sortOrder.value ?? 0, expectedVersion: expectedVersion.value });
    else if (dialog.value === 'setting') {
      await saveSetting(editedId.value, { settingKey: key.value, name: name.value, value: value.value, expectedVersion: expectedVersion.value });
      if (disposed) return;
      if (key.value === 'app.name') updatePreferences({ app: { name: value.value } });
    } else if (selectedUser.value?.id) {
      if (dialog.value === 'user-roles') await assignRoles(selectedUser.value.id, selectedRoles.value, expectedVersion.value);
      else await assignDepartment(selectedUser.value.id, parentId.value, expectedVersion.value);
    }
    if (disposed) return;
    dialog.value = null; notice.value = '保存成功'; await reload();
  } catch (failure) { formError.value = failureMessage(failure); formConflict.value = failure instanceof ApiError && failure.status === 409; }
  finally { saving.value = false; }
}
function requestDelete(kind: 'department' | 'role' | 'setting', row: Department | Role | Setting) { if (row.id) { formError.value = ''; formConflict.value = false; removal.value = { kind, id: row.id, name: row.name ?? '', version: row.version ?? 0 }; } }
async function confirmDelete() {
  if (!removal.value || saving.value) return;
  saving.value = true; formError.value = '';
  const item = removal.value;
  try {
    if (item.kind === 'role') await deleteRole(item.id, item.version);
    else if (item.kind === 'department') await deleteDepartment(item.id, item.version);
    else await deleteSetting(item.id, item.version);
    if (disposed) return;
    removal.value = undefined; notice.value = '删除成功'; await reload();
  } catch (failure) { formError.value = failureMessage(failure); formConflict.value = failure instanceof ApiError && failure.status === 409; }
  finally { saving.value = false; }
}
function search() { page.value = 1; void reload(); }
onMounted(reload);
onBeforeUnmount(() => { disposed = true; generation++; });
</script>

<template>
  <ErpPageShell title="系统管理" description="部门组织、角色权限与系统参数">
    <NAlert v-if="error" type="error" role="alert">{{ error }} <NButton text :disabled="saving" @click="reload">刷新权限与数据</NButton></NAlert>
    <NAlert v-if="notice" type="success" closable @close="notice = ''">{{ notice }}</NAlert>
    <section v-if="tabs.length" class="admin-card">
      <NTabs :value="active" type="line" :animated="false" @update:value="switchTab">
        <NTabPane v-for="tab in tabs" :key="tab.name" :name="tab.name" :tab="tab.label" :disabled="saving || !!dialog">
          <template v-if="tab.name === 'departments'">
            <ErpActionToolbar><NButton v-if="can('sys:dept:create')" type="primary" :disabled="loading || saving" @click="open('department')">新增部门</NButton><NButton :loading="loading" @click="reload">刷新</NButton><template #end>组织归属不改变车间授权</template></ErpActionToolbar>
            <ErpDataTable v-if="departmentRows.length" height="100%" :rows="departmentRows" :columns="departmentColumns" :loading="loading" table-id="system-departments"><template #actions="{ row }"><div class="admin-row-actions"><NButton v-if="can('sys:dept:update')" size="small" :disabled="saving" @click="open('department', row as Department)">编辑</NButton><NButton v-if="can('sys:dept:delete')" size="small" type="error" quaternary :disabled="saving" @click="requestDelete('department', row as Department)">删除</NButton></div></template></ErpDataTable>
            <ErpEmptyState v-else :message="loading ? '正在加载部门' : '尚未建立部门'" />
            <footer class="admin-summary">共 {{ departments.length }} 个部门</footer>
          </template>
          <template v-else-if="tab.name === 'roles'">
            <ErpActionToolbar><NButton v-if="can('sys:role:create')" type="primary" :disabled="loading || saving" @click="open('role')">新增角色</NButton><NButton :loading="loading" @click="reload">刷新</NButton><template #end>页面与操作由角色权限决定</template></ErpActionToolbar>
            <form class="admin-search" @submit.prevent="search"><label for="role-query">角色名称 / 编码</label><NInput id="role-query" v-model:value="query" clearable placeholder="查询角色" :disabled="loading || saving" /><NButton attr-type="submit" :loading="loading">查询</NButton></form>
            <ErpDataTable v-if="roleRows.length" height="100%" :rows="roleRows" :columns="roleColumns" :loading="loading" table-id="system-roles"><template #actions="{ row }"><div class="admin-row-actions"><NButton v-if="can('sys:role:update')" size="small" :disabled="saving" @click="open('role', row as Role)">编辑</NButton><NButton v-if="can('sys:role:delete')" size="small" type="error" quaternary :disabled="saving" @click="requestDelete('role', row as Role)">删除</NButton></div></template></ErpDataTable>
            <ErpEmptyState v-else :message="loading ? '正在加载角色' : '尚未建立角色'" />
            <ErpPaginationBar :page="page" :page-size="pageSize" :total="total" :disabled="loading || saving" @update:page="(v) => { page = v; reload(); }" @update:page-size="(v) => { pageSize = v; page = 1; reload(); }" />
          </template>
          <template v-else-if="tab.name === 'members'">
            <ErpActionToolbar><NButton :loading="loading" @click="reload">刷新账号</NButton><template #end>部门用于组织归属，角色决定可用功能</template></ErpActionToolbar>
            <form class="admin-search" @submit.prevent="search"><label for="member-query">登录名 / 姓名</label><NInput id="member-query" v-model:value="query" clearable placeholder="查询账号" :disabled="loading || saving" /><NButton attr-type="submit" :loading="loading">查询</NButton></form>
            <ErpDataTable v-if="memberRows.length" height="100%" :rows="memberRows" :columns="memberColumns" :loading="loading" table-id="system-members"><template #actions="{ row }"><div class="admin-row-actions"><NButton v-if="can('sys:user:role')" size="small" :disabled="saving || !can('sys:role:read')" @click="openMember('user-roles', row as SystemUserView)">分配角色</NButton><NButton v-if="can('sys:user:department')" size="small" :disabled="saving || !can('sys:dept:read')" @click="openMember('user-department', row as SystemUserView)">归属部门</NButton></div></template></ErpDataTable>
            <ErpEmptyState v-else :message="loading ? '正在加载账号' : '没有符合条件的账号'" />
            <ErpPaginationBar :page="page" :page-size="pageSize" :total="total" :disabled="loading || saving" @update:page="(v) => { page = v; reload(); }" @update:page-size="(v) => { pageSize = v; page = 1; reload(); }" />
          </template>
          <template v-else>
            <ErpActionToolbar><NButton v-if="can('sys:setting:create')" type="primary" :disabled="loading || saving" @click="open('setting')">新增参数</NButton><NButton :loading="loading" @click="reload">刷新</NButton><template #end><NTag size="small" type="info">内置参数保留</NTag></template></ErpActionToolbar>
            <form class="admin-search" @submit.prevent="search"><label for="setting-query">参数名称 / 键名</label><NInput id="setting-query" v-model:value="query" clearable placeholder="查询参数" :disabled="loading || saving" /><NButton attr-type="submit" :loading="loading">查询</NButton></form>
            <ErpDataTable v-if="settingRows.length" height="100%" :rows="settingRows" :columns="settingColumns" :loading="loading" table-id="system-settings"><template #actions="{ row }"><div class="admin-row-actions"><NButton v-if="can('sys:setting:update')" size="small" :disabled="saving" @click="open('setting', row as Setting)">编辑</NButton><NButton v-if="can('sys:setting:delete') && !row.builtIn" size="small" type="error" quaternary :disabled="saving" @click="requestDelete('setting', row as Setting)">删除</NButton></div></template></ErpDataTable>
            <ErpEmptyState v-else :message="loading ? '正在加载参数' : '暂无系统参数'" />
            <ErpPaginationBar :page="page" :page-size="pageSize" :total="total" :disabled="loading || saving" @update:page="(v) => { page = v; reload(); }" @update:page-size="(v) => { pageSize = v; page = 1; reload(); }" />
          </template>
        </NTabPane>
      </NTabs>
    </section>
    <ErpEmptyState v-else :message="loading ? '正在读取权限' : '暂无系统管理权限，请联系管理员'" />
    <NModal :show="!!dialog" preset="card" class="administration-dialog" :title="title" :mask-closable="!saving" :closable="!saving" :close-on-esc="!saving" @close="close" @update:show="(show) => { if (!show) close(); }">
      <NAlert v-if="formError" type="error" role="alert">{{ formError }} <NButton v-if="formConflict" text :disabled="saving" @click="refreshAfterConflict">关闭并刷新</NButton></NAlert>
      <NForm @submit.prevent="save">
        <NFormItem v-if="dialog === 'department' || dialog === 'role' || dialog === 'setting'" label="名称" required><NInput v-model:value="name" :maxlength="80" :disabled="saving" placeholder="请输入名称" /></NFormItem>
        <template v-if="dialog === 'department'"><NFormItem label="上级部门"><NTreeSelect v-model:value="parentId" clearable filterable :options="departmentOptions" :disabled="saving" placeholder="不选择则为顶级部门" /></NFormItem><NFormItem label="显示排序"><NInputNumber v-model:value="sortOrder" :min="0" :max="999999" :precision="0" :disabled="saving" /></NFormItem></template>
        <template v-else-if="dialog === 'role'"><NFormItem label="角色编码" required><NInput v-model:value="key" :maxlength="64" :disabled="saving" placeholder="请输入角色编码" /></NFormItem><NFormItem label="启用"><NSwitch v-model:value="enabled" :disabled="saving" /></NFormItem><NFormItem label="操作权限"><NCheckboxGroup v-model:value="selectedPermissions" :disabled="saving"><div class="permission-list"><NCheckbox v-for="permission in permissions" :key="permission.code" :value="permission.code!" :label="`${permission.name}（${permission.code}）`" /></div></NCheckboxGroup></NFormItem></template>
        <template v-else-if="dialog === 'setting'"><NFormItem label="参数键名" required><NInput v-model:value="key" :maxlength="80" :disabled="saving || (!!editedId && !!settings.find((row) => row.id === editedId)?.builtIn)" placeholder="请输入参数键名" /></NFormItem><NFormItem label="参数值" required><NInput v-model:value="value" type="textarea" :maxlength="1024" :autosize="{ minRows: 3, maxRows: 6 }" :disabled="saving" /><template #feedback>用于业务参数；数据库连接、密码等凭证由部署配置管理。</template></NFormItem></template>
        <NFormItem v-else-if="dialog === 'user-roles'" label="角色"><NSelect v-model:value="selectedRoles" multiple filterable clearable :options="roleOptions" :disabled="saving" placeholder="选择用户角色" /><template #feedback>保存后替换当前角色集合，服务端下一请求即按新权限检查。</template></NFormItem>
        <NFormItem v-else-if="dialog === 'user-department'" label="所属部门"><NTreeSelect v-model:value="parentId" clearable filterable :options="departmentOptions" :disabled="saving" placeholder="选择所属部门，清空表示未分配" /><template #feedback>用户归属一个部门，功能权限通过角色分配。</template></NFormItem>
        <div class="admin-form-actions"><NButton :disabled="saving" @click="close">取消</NButton><NButton type="primary" attr-type="submit" :loading="saving" :disabled="formConflict">保存</NButton></div>
      </NForm>
    </NModal>
    <NModal :show="!!removal" preset="card" class="administration-confirm" title="确认删除" :mask-closable="!saving" :closable="!saving" :close-on-esc="!saving" @update:show="(show) => { if (!show && !saving) removal = undefined; }">
      <NAlert v-if="formError" type="error" role="alert">{{ formError }} <NButton v-if="formConflict" text :disabled="saving" @click="refreshAfterConflict">关闭并刷新</NButton></NAlert>
      <p>确认删除“{{ removal?.name }}”？存在人员、子部门或角色引用时将拒绝删除。</p>
      <div class="admin-form-actions"><NButton :disabled="saving" @click="removal = undefined">取消</NButton><NButton type="error" :loading="saving" :disabled="formConflict" @click="confirmDelete">删除</NButton></div>
    </NModal>
  </ErpPageShell>
</template>

<style scoped>
.admin-card { display: flex; flex: 1; flex-direction: column; min-height: 0; overflow: hidden; border: 1px solid var(--erp-color-border); border-radius: var(--erp-radius-card); background: var(--erp-color-surface); }
.admin-card :deep(.n-tabs) { height: 100%; }
.admin-card :deep(.n-tabs-pane-wrapper) { flex: 1; min-height: 0; }
.admin-card :deep(.n-tab-pane) { display: flex; flex-direction: column; min-height: 0; height: 100%; }
.admin-row-actions { display: flex; gap: var(--erp-space-2); }
.admin-search { display: flex; align-items: center; gap: var(--erp-space-3); padding: var(--erp-space-4); }
.admin-search .n-input { width: 260px; }
.admin-summary { flex-shrink: 0; padding: var(--erp-space-4); border-top: 1px solid var(--erp-color-border); color: var(--erp-color-text-secondary); }
.admin-form-actions { display: flex; justify-content: flex-end; gap: var(--erp-space-2); margin-top: var(--erp-space-4); }
.permission-list :deep(.n-checkbox__label) { white-space: normal; overflow-wrap: anywhere; }
.permission-list { width: 100%; display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: var(--erp-space-3); max-height: 320px; overflow: auto; }
:global(.administration-dialog) { width: 640px; max-width: calc(100vw - 32px); max-height: calc(100vh - 32px); overflow-y: auto; }
:global(.administration-confirm) { width: 480px; max-width: calc(100vw - 32px); }
</style>
