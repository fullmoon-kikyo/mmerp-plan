<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue';
import { useRouter } from 'vue-router';
import { NAlert, NButton, NDescriptions, NDescriptionsItem, NDrawer, NDrawerContent, NForm, NFormItem, NInput, NModal, NSelect, NSwitch, NTabPane, NTabs, NTimeline, NTimelineItem } from 'naive-ui';
import { useAccessStore, useUserStore } from '@vben/stores';
import { ApiError } from '#/api/client';
import { getAccessCodesApi } from '#/api/core/auth';
import { getSystemContext } from '#/api/system';
import type { SystemContext } from '#/api/system';
import { actOnWorkflowTask, getWorkflowDefinitions, getWorkflowDetail, getWorkflowGroups, getWorkflowInstances, getWorkflowTasks, saveWorkflowDefinition } from '#/api/workflow';
import type { WorkflowDefinition, WorkflowDetail, WorkflowGroup, WorkflowInstance, WorkflowTask } from '#/api/workflow';
import ErpPageShell from '#/components/erp/ErpPageShell.vue';
import ErpActionToolbar from '#/components/erp/ErpActionToolbar.vue';
import ErpDataTable from '#/components/erp/ErpDataTable.vue';
import ErpPaginationBar from '#/components/erp/ErpPaginationBar.vue';
import ErpEmptyState from '#/components/erp/ErpEmptyState.vue';
import ErpStatusTag from '#/components/erp/ErpStatusTag.vue';

const router = useRouter();
const access = useAccessStore();
const administrator = computed(() => useUserStore().userInfo?.roles?.includes('system-admin') ?? false);
const can = (code: string) => administrator.value || access.accessCodes.includes(code);
const canReadInstances = computed(() => can('wf:instance:read') || can('wf:task:process'));
const tabs = computed(() => [
  { name: 'pending', label: '我的待办', visible: canReadInstances.value },
  { name: 'started', label: '我发起的', visible: canReadInstances.value || can('wf:instance:start') },
  { name: 'processed', label: '我的已办', visible: canReadInstances.value },
  { name: 'definitions', label: '流程定义', visible: can('wf:definition:read') || can('wf:definition:manage') },
].filter((tab) => tab.visible));
const active = ref('pending');
const context = ref<SystemContext>();
const definitions = ref<WorkflowDefinition[]>([]), tasks = ref<WorkflowTask[]>([]), instances = ref<WorkflowInstance[]>([]);
const groups = ref<WorkflowGroup[]>([]);
const loading = ref(false), saving = ref(false), error = ref(''), notice = ref('');
const page = ref(1), pageSize = ref(20), total = ref(0), query = ref('');
let generation = 0, detailGeneration = 0, groupGeneration = 0, disposed = false;
const definitionOpen = ref(false), editedDefinition = ref<WorkflowDefinition>(), definitionContextVersion = ref(0);
const definitionName = ref(''), businessType = ref(''), definitionEnabled = ref(true), definitionError = ref(''), definitionConflict = ref(false);
type EditableNode = { key: string; name: string; roleId: string | null; mode: 'ANY' | 'ALL' };
const nodes = ref<EditableNode[]>([]);
const modeOptions = [{ label: '任意一人通过（ANY）', value: 'ANY' }, { label: '全员通过（ALL）', value: 'ALL' }];
const groupOptions = computed(() => {
  const options = groups.value.map((group) => ({ label: `${group.name} · ${group.members?.length ?? 0} 人可选`, value: group.id! }));
  for (const node of nodes.value) if (node.roleId && !options.some((option) => option.value === node.roleId)) options.push({ label: `原角色组 #${node.roleId}`, value: node.roleId });
  return options;
});
const detailOpen = ref(false), detailLoading = ref(false), detail = ref<WorkflowDetail>(), detailError = ref(''), detailContextVersion = ref(0);
const actionOpen = ref(false), actionTask = ref<WorkflowTask>(), action = ref<'APPROVE' | 'REJECT' | 'TRANSFER'>('APPROVE');
const comment = ref(''), transferTo = ref<string | null>(null), actionKey = ref(''), actionError = ref(''), actionConflict = ref(false);
const actionNames = { APPROVE: '通过', REJECT: '驳回', TRANSFER: '转办' };
const statusNames: Record<string, string> = { IN_PROGRESS: '审批中', APPROVED: '已通过', REJECTED: '已驳回', WAITING: '未到达', PENDING: '待处理', TRANSFERRED: '已转办', SKIPPED: '已跳过' };
const recordNames: Record<string, string> = { START: '发起审批', APPROVE: '通过', REJECT: '驳回', TRANSFER: '转办' };
const statusName = (status?: string) => statusNames[status ?? ''] ?? status ?? '';
function semantic(status?: string) { return status === 'APPROVED' ? 'success' : status === 'REJECTED' ? 'danger' : status === 'IN_PROGRESS' || status === 'PENDING' ? 'processing' : 'neutral'; }
function dateTime(value?: string) { return value ? new Date(value).toLocaleString('zh-CN', { hour12: false, timeZone: 'Asia/Shanghai' }) : ''; }
const taskColumns = [{ field: 'summary', title: '单据摘要', minWidth: 240 }, { field: 'businessType', title: '业务类型', minWidth: 160 }, { field: 'nodeName', title: '审批节点', minWidth: 160 }, { field: 'statusName', title: '状态', width: 110 }, { field: 'createdAtText', title: '创建时间', minWidth: 180 }, { field: 'actions', title: '操作', width: 130, fixed: 'right' as const, slots: { default: 'actions' } }];
const instanceColumns = [{ field: 'summary', title: '单据摘要', minWidth: 240 }, { field: 'businessType', title: '业务类型', minWidth: 160 }, { field: 'statusName', title: '状态', width: 110 }, { field: 'definitionRevision', title: '流程修订', width: 110 }, { field: 'createdAtText', title: '发起时间', minWidth: 180 }, { field: 'actions', title: '操作', width: 130, fixed: 'right' as const, slots: { default: 'actions' } }];
const definitionColumns = [{ field: 'name', title: '流程名称', minWidth: 200 }, { field: 'businessType', title: '适用业务', minWidth: 180 }, { field: 'revision', title: '修订', width: 90 }, { field: 'nodeCount', title: '节点数', width: 100 }, { field: 'enabledName', title: '状态', width: 100 }, { field: 'actions', title: '操作', width: 150, fixed: 'right' as const, slots: { default: 'actions' } }];
const taskRows = computed(() => tasks.value.map((row) => ({ ...row, statusName: statusName(row.status), createdAtText: dateTime(row.createdAt) })));
const instanceRows = computed(() => instances.value.map((row) => ({ ...row, statusName: statusName(row.status), createdAtText: dateTime(row.createdAt) })));
const definitionRows = computed(() => definitions.value.map((row) => ({ ...row, nodeCount: row.nodes?.length ?? 0, enabledName: row.enabled ? '启用' : '停用' })));
const errorMessage = (failure: unknown) => failure instanceof Error ? failure.message : '请求失败，请稍后重试';
const isConflict = (failure: unknown) => failure instanceof ApiError && failure.status === 409;
function invalidateDetails() { detailGeneration++; detailOpen.value = false; detail.value = undefined; actionOpen.value = false; }
function closeDetails() { if (!saving.value) invalidateDetails(); }
async function reload() {
  if (disposed) return;
  const epoch = ++generation; loading.value = true; error.value = '';
  try {
    const [next, codes] = await Promise.all([getSystemContext(), getAccessCodesApi()]);
    if (epoch !== generation) return;
    access.setAccessCodes(codes);
    if (context.value && (context.value.workshopId !== next.workshopId || context.value.version !== next.version)) {
      invalidateDetails(); definitionOpen.value = false; definitions.value = []; tasks.value = []; instances.value = []; page.value = 1;
    }
    context.value = next;
    if (!tabs.value.some((tab) => tab.name === active.value)) active.value = tabs.value[0]?.name ?? '';
    if (!next.workshopId || !tabs.value.length) { definitions.value = []; tasks.value = []; instances.value = []; total.value = 0; return; }
    const version = next.version ?? 0;
    if (active.value === 'definitions') {
      const result = await getWorkflowDefinitions(version, query.value, page.value, pageSize.value);
      if (epoch === generation) { definitions.value = result.items ?? []; total.value = result.total ?? 0; }
    } else if (active.value === 'started') {
      const result = await getWorkflowInstances(version, query.value, page.value, pageSize.value);
      if (epoch === generation) { instances.value = result.items ?? []; total.value = result.total ?? 0; }
    } else {
      const result = await getWorkflowTasks(version, active.value === 'pending' ? 'PENDING' : 'PROCESSED', query.value, page.value, pageSize.value);
      if (epoch === generation) { tasks.value = result.items ?? []; total.value = result.total ?? 0; }
    }
  } catch (failure) { if (epoch === generation) { error.value = errorMessage(failure); definitions.value = []; tasks.value = []; instances.value = []; total.value = 0; } }
  finally { if (epoch === generation) loading.value = false; }
}
function changeTab(value: string | number) { if (!saving.value && !definitionOpen.value && !actionOpen.value) { active.value = String(value); page.value = 1; query.value = ''; notice.value = ''; closeDetails(); void reload(); } }
function search() { page.value = 1; void reload(); }
async function loadGroups(query = '') {
  if (!context.value?.workshopId) return;
  const epoch = ++groupGeneration, version = definitionContextVersion.value;
  try { const result = await getWorkflowGroups(version, query); if (epoch === groupGeneration && definitionOpen.value) groups.value = result; }
  catch (failure) { if (epoch === groupGeneration && definitionOpen.value) definitionError.value = errorMessage(failure); }
}
function addNode() { const used = new Set(nodes.value.map((node) => node.key)); let number = nodes.value.length + 1; while (used.has(`node-${number}`)) number++; nodes.value.push({ key: `node-${number}`, name: '', roleId: null, mode: 'ANY' }); }
function moveNode(index: number, offset: number) { const target = index + offset; if (target >= 0 && target < nodes.value.length) { const current = nodes.value.splice(index, 1)[0]!; nodes.value.splice(target, 0, current); } }
function openDefinition(row?: WorkflowDefinition) {
  if (!context.value?.workshopId) return;
  editedDefinition.value = row; definitionContextVersion.value = context.value.version ?? 0; definitionName.value = row?.name ?? ''; businessType.value = row?.businessType ?? ''; definitionEnabled.value = row?.enabled ?? true;
  nodes.value = (row?.nodes ?? []).map((node) => ({ key: node.key ?? '', name: node.name ?? '', roleId: node.roleId ?? null, mode: node.mode === 'ALL' ? 'ALL' : 'ANY' }));
  if (!nodes.value.length) addNode();
  definitionError.value = ''; definitionConflict.value = false; groups.value = []; definitionOpen.value = true; void loadGroups();
}
function closeDefinition() { if (!saving.value) { groupGeneration++; definitionOpen.value = false; } }
async function saveDefinition() {
  if (saving.value || definitionConflict.value) return;
  definitionError.value = '';
  if (!definitionName.value.trim() || !businessType.value.trim() || !nodes.value.length || nodes.value.some((node) => !node.key.trim() || !node.name.trim() || !node.roleId)) { definitionError.value = '请填写流程名称、适用业务和每个节点的名称、编码及角色组'; return; }
  if (new Set(nodes.value.map((node) => node.key)).size !== nodes.value.length) { definitionError.value = '节点编码不能重复'; return; }
  saving.value = true;
  try {
    await saveWorkflowDefinition(definitionContextVersion.value, editedDefinition.value?.id, { name: definitionName.value, businessType: businessType.value, enabled: definitionEnabled.value, expectedVersion: editedDefinition.value?.version ?? 0, nodes: nodes.value.map((node) => ({ key: node.key, name: node.name, roleId: node.roleId!, mode: node.mode })) });
    definitionOpen.value = false; notice.value = editedDefinition.value ? '新修订已保存，已有审批保持原流程' : '流程定义已保存'; await reload();
  } catch (failure) { definitionError.value = errorMessage(failure); definitionConflict.value = isConflict(failure); }
  finally { saving.value = false; }
}
async function openDetail(id?: string) {
  if (!id || !context.value?.workshopId) return;
  const epoch = ++detailGeneration; detailContextVersion.value = context.value.version ?? 0; detail.value = undefined; detailError.value = ''; detailLoading.value = true; detailOpen.value = true;
  try { const result = await getWorkflowDetail(detailContextVersion.value, id); if (epoch === detailGeneration) detail.value = result; }
  catch (failure) { if (epoch === detailGeneration) detailError.value = errorMessage(failure); }
  finally { if (epoch === detailGeneration) detailLoading.value = false; }
}
function transferTargets(task?: WorkflowTask) {
  if (!task) return [];
  const snapshot = detail.value?.snapshot?.nodes?.find((node) => node.key === task.nodeKey);
  const excluded = new Set((detail.value?.tasks ?? []).filter((item) => item.nodeKey === task.nodeKey && ['PENDING', 'WAITING', 'APPROVED', 'REJECTED'].includes(item.status ?? '')).map((item) => item.assigneeId));
  return (snapshot?.members ?? []).filter((member) => member.id && !excluded.has(member.id)).map((member) => ({ label: `${member.name}（${member.username}）`, value: member.id! }));
}
function requestKey() {
  const bytes = crypto.getRandomValues(new Uint8Array(16)); bytes[6] = (bytes[6]! & 0x0f) | 0x40; bytes[8] = (bytes[8]! & 0x3f) | 0x80;
  const hex = [...bytes].map((value) => value.toString(16).padStart(2, '0')).join('');
  return `${hex.slice(0, 8)}-${hex.slice(8, 12)}-${hex.slice(12, 16)}-${hex.slice(16, 20)}-${hex.slice(20)}`;
}
function openAction(task: WorkflowTask, next: 'APPROVE' | 'REJECT' | 'TRANSFER') { actionTask.value = task; action.value = next; comment.value = ''; transferTo.value = null; actionKey.value = requestKey(); actionError.value = ''; actionConflict.value = false; actionOpen.value = true; }
watch([comment, transferTo], () => { if (!saving.value && actionOpen.value) actionKey.value = requestKey(); });
function closeAction() { if (!saving.value) actionOpen.value = false; }
async function submitAction() {
  if (!actionTask.value?.id || !detail.value?.instance?.id || saving.value || actionConflict.value) return;
  actionError.value = '';
  if (action.value === 'REJECT' && !comment.value.trim()) { actionError.value = '请填写驳回原因'; return; }
  if (action.value === 'TRANSFER' && !transferTo.value) { actionError.value = '请选择本节点冻结角色组中的接收人'; return; }
  const id = detail.value.instance.id; saving.value = true;
  try {
    await actOnWorkflowTask(detailContextVersion.value, actionTask.value.id, { action: action.value, comment: comment.value, transferToUserId: action.value === 'TRANSFER' ? transferTo.value! : undefined, requestKey: actionKey.value, expectedVersion: actionTask.value.version ?? 0 });
    if (disposed) return;
    actionOpen.value = false; notice.value = `审批${actionNames[action.value]}已提交`;
    try { detail.value = await getWorkflowDetail(detailContextVersion.value, id); }
    catch (failure) { detail.value = undefined; detailError.value = `处理已提交，详情读取失败：${errorMessage(failure)}`; }
    await reload();
  } catch (failure) { actionError.value = errorMessage(failure); actionConflict.value = isConflict(failure); }
  finally { saving.value = false; }
}
function refreshConflict() { if (!saving.value) { actionOpen.value = false; definitionOpen.value = false; closeDetails(); void reload(); } }
function memberName(id?: string) { return detail.value?.snapshot?.nodes?.flatMap((node) => node.members ?? []).find((member) => member.id === id)?.name ?? id ?? ''; }
onMounted(reload);
onBeforeUnmount(() => { disposed = true; generation++; detailGeneration++; groupGeneration++; });
</script>

<template>
  <ErpPageShell title="审批中心" description="当前车间的审批任务、发起记录与流程定义">
    <NAlert v-if="error" type="error" role="alert">{{ error }} <NButton text :disabled="saving" @click="reload">刷新上下文与数据</NButton></NAlert>
    <NAlert v-if="notice" type="success" closable @close="notice = ''">{{ notice }}</NAlert>
    <NAlert v-if="!loading && !context?.workshopId" type="info">请先选择业务车间。<NButton text @click="router.push('/system/workspace')">前往车间工作台</NButton></NAlert>
    <section v-if="context?.workshopId && tabs.length" class="workflow-card">
      <NTabs :value="active" type="line" :animated="false" @update:value="changeTab">
        <NTabPane v-for="tab in tabs" :key="tab.name" :name="tab.name" :tab="tab.label" :disabled="saving || definitionOpen || actionOpen">
          <ErpActionToolbar><NButton v-if="tab.name === 'definitions' && can('wf:definition:manage')" type="primary" :disabled="loading || saving" @click="openDefinition()">新增流程定义</NButton><NButton :loading="loading" :disabled="saving" @click="reload">刷新</NButton><template #end>{{ context?.workshopName }}</template></ErpActionToolbar>
          <form class="workflow-search" @submit.prevent="search"><label for="workflow-query">{{ tab.name === 'definitions' ? '流程名称 / 业务类型' : '单据摘要' }}</label><NInput id="workflow-query" v-model:value="query" :maxlength="active === 'definitions' ? 80 : 200" clearable placeholder="输入查询条件" :disabled="loading || saving" /><NButton attr-type="submit" :loading="loading" :disabled="saving">查询</NButton></form>
          <template v-if="tab.name === 'definitions'"><ErpDataTable v-if="definitionRows.length" height="100%" :rows="definitionRows" :columns="definitionColumns" :loading="loading" table-id="workflow-definitions"><template #actions="{ row }"><NButton v-if="can('wf:definition:manage')" size="small" :disabled="saving" @click="openDefinition(row as WorkflowDefinition)">编辑新修订</NButton><span v-else>仅可查看</span></template></ErpDataTable><ErpEmptyState v-else :message="loading ? '正在加载流程定义' : '尚未配置流程定义'" /></template>
          <template v-else-if="tab.name === 'started'"><ErpDataTable v-if="instanceRows.length" height="100%" :rows="instanceRows" :columns="instanceColumns" :loading="loading" table-id="workflow-started"><template #actions="{ row }"><NButton size="small" :disabled="saving" @click="openDetail((row as WorkflowInstance).id)">查看详情</NButton></template></ErpDataTable><ErpEmptyState v-else :message="loading ? '正在加载发起记录' : '尚无我发起的审批；请从对应业务单据提交'" /></template>
          <template v-else><ErpDataTable v-if="taskRows.length" height="100%" :rows="taskRows" :columns="taskColumns" :loading="loading" :table-id="`workflow-${tab.name}`"><template #actions="{ row }"><NButton size="small" :disabled="saving" @click="openDetail((row as WorkflowTask).instanceId)">{{ tab.name === 'pending' ? '查看并处理' : '查看详情' }}</NButton></template></ErpDataTable><ErpEmptyState v-else :message="loading ? '正在加载审批任务' : tab.name === 'pending' ? '暂无待处理审批；业务单据提交后将在这里显示' : '暂无已处理审批'" /></template>
          <ErpPaginationBar :page="page" :page-size="pageSize" :total="total" :disabled="loading || saving" @update:page="(value) => { page = value; reload(); }" @update:page-size="(value) => { pageSize = value; page = 1; reload(); }" />
        </NTabPane>
      </NTabs>
    </section>
    <ErpEmptyState v-else-if="!loading && context?.workshopId" message="暂无审批访问权限，请联系管理员" />

    <NModal :show="definitionOpen" preset="card" class="workflow-definition-dialog" :title="editedDefinition ? '编辑流程新修订' : '新增流程定义'" :mask-closable="!saving" :closable="!saving" :close-on-esc="!saving" @close="closeDefinition" @update:show="(value) => { if (!value) closeDefinition(); }">
      <NAlert v-if="definitionError" type="error" role="alert">{{ definitionError }} <NButton v-if="definitionConflict" text :disabled="saving" @click="refreshConflict">关闭并刷新</NButton></NAlert>
      <NForm @submit.prevent="saveDefinition">
        <NFormItem label="流程名称" required><NInput v-model:value="definitionName" :maxlength="80" placeholder="请输入流程名称" :disabled="saving" /></NFormItem>
        <NFormItem label="适用业务编码" required><NInput v-model:value="businessType" :maxlength="64" placeholder="填写对应业务类型编码" :disabled="saving || !!editedDefinition" /></NFormItem>
        <NFormItem label="启用"><NSwitch v-model:value="definitionEnabled" :disabled="saving" /></NFormItem>
        <p class="workflow-help">节点绑定审批角色组，每次提交业务时再选择本次审批人员。保存新修订不会改变已有审批。</p>
        <ol class="workflow-node-editor"><li v-for="(node, index) in nodes" :key="index"><div class="workflow-node-title"><strong>第 {{ index + 1 }} 个节点</strong><div><NButton size="small" :disabled="saving || index === 0" @click="moveNode(index, -1)">上移</NButton><NButton size="small" :disabled="saving || index === nodes.length - 1" @click="moveNode(index, 1)">下移</NButton><NButton size="small" type="error" quaternary :disabled="saving || nodes.length === 1" @click="nodes.splice(index, 1)">移除</NButton></div></div><div class="workflow-node-fields"><NFormItem label="节点名称" required><NInput v-model:value="node.name" :maxlength="80" placeholder="请输入节点名称" :disabled="saving" /></NFormItem><NFormItem label="节点编码" required><NInput v-model:value="node.key" :maxlength="64" :disabled="saving" /></NFormItem><NFormItem label="角色组" required><NSelect v-model:value="node.roleId" filterable remote :options="groupOptions" placeholder="选择审批角色组" :disabled="saving" @search="loadGroups" /></NFormItem><NFormItem label="通过方式" required><NSelect v-model:value="node.mode" :options="modeOptions" :disabled="saving" /></NFormItem></div></li></ol>
        <NButton :disabled="saving || nodes.length >= 20" @click="addNode">增加节点</NButton>
        <div class="workflow-form-actions"><NButton :disabled="saving" @click="closeDefinition">取消</NButton><NButton type="primary" attr-type="submit" :loading="saving" :disabled="definitionConflict">{{ editedDefinition ? '保存新修订' : '保存流程定义' }}</NButton></div>
      </NForm>
    </NModal>

    <NDrawer :show="detailOpen" :width="760" placement="right" :mask-closable="!saving" :close-on-esc="!saving" @update:show="(value) => { if (!value) closeDetails(); }"><NDrawerContent title="审批详情" :closable="!saving">
      <NAlert v-if="detailError" type="error" role="alert">{{ detailError }} <NButton text :disabled="saving" @click="closeDetails(); reload()">关闭并刷新</NButton></NAlert>
      <ErpEmptyState v-if="detailLoading" message="正在读取审批详情" />
      <template v-else-if="detail"><NDescriptions bordered :column="1" label-placement="left"><NDescriptionsItem label="单据摘要">{{ detail.instance?.summary }}</NDescriptionsItem><NDescriptionsItem label="业务类型">{{ detail.instance?.businessType }}</NDescriptionsItem><NDescriptionsItem label="业务单据">{{ detail.instance?.businessId }}</NDescriptionsItem><NDescriptionsItem label="当前状态"><ErpStatusTag :status="semantic(detail.instance?.status)" :label="statusName(detail.instance?.status)" /></NDescriptionsItem><NDescriptionsItem label="流程修订">{{ detail.instance?.definitionRevision }}</NDescriptionsItem></NDescriptions>
        <h2 class="workflow-detail-heading">本次流程与人员</h2><ol class="workflow-snapshot"><li v-for="(node, index) in detail.snapshot?.nodes" :key="node.key"><strong>{{ index + 1 }}. {{ node.name }}</strong><p>{{ node.roleName }} · {{ node.mode === 'ALL' ? '全员通过' : '任意一人通过' }}</p><p>本次选择：{{ node.selected?.map((member) => member.name).join('、') || '未选择' }}</p><p class="workflow-help">冻结组成员：{{ node.members?.map((member) => member.name).join('、') || '无' }}</p></li></ol>
        <h2 class="workflow-detail-heading">处理任务</h2><ul class="workflow-task-list"><li v-for="task in detail.tasks" :key="task.id"><div><strong>{{ task.nodeName }}</strong><p>{{ task.assigneeName }} · {{ statusName(task.status) }}</p></div><div class="workflow-task-actions"><NButton v-if="task.id && detail.canProcessTaskIds?.includes(task.id) && can('wf:task:process')" size="small" type="primary" :disabled="saving" @click="openAction(task, 'APPROVE')">通过</NButton><NButton v-if="task.id && detail.canProcessTaskIds?.includes(task.id) && can('wf:task:process')" size="small" type="error" :disabled="saving" @click="openAction(task, 'REJECT')">驳回</NButton><NButton v-if="task.id && detail.canTransferTaskIds?.includes(task.id) && can('wf:task:transfer')" size="small" :disabled="saving || !transferTargets(task).length" @click="openAction(task, 'TRANSFER')">转办</NButton></div></li></ul>
        <h2 class="workflow-detail-heading">审批记录</h2><NTimeline><NTimelineItem v-for="record in detail.records" :key="record.id" :title="recordNames[record.action ?? ''] ?? record.action" :time="dateTime(record.createdAt)"><p>{{ record.actorName }}<span v-if="record.targetUserId"> → {{ memberName(record.targetUserId) }}</span><span v-if="record.nodeKey"> · {{ record.nodeKey }}</span></p><p v-if="record.comment" class="workflow-record-comment">{{ record.comment }}</p></NTimelineItem></NTimeline>
      </template>
    </NDrawerContent></NDrawer>

    <NModal :show="actionOpen" preset="card" class="workflow-action-dialog" :title="`审批${actionNames[action]} · ${actionTask?.nodeName ?? ''}`" :mask-closable="!saving" :closable="!saving" :close-on-esc="!saving" @close="closeAction" @update:show="(value) => { if (!value) closeAction(); }">
      <NAlert v-if="actionError" type="error" role="alert">{{ actionError }} <NButton v-if="actionConflict" text :disabled="saving" @click="refreshConflict">关闭并刷新</NButton></NAlert>
      <NForm @submit.prevent="submitAction"><NFormItem v-if="action === 'TRANSFER'" label="转办接收人" required><NSelect v-model:value="transferTo" filterable :options="transferTargets(actionTask)" placeholder="选择本节点冻结组成员" :disabled="saving" /><template #feedback>仅可转给本次流程启动时已冻结的同组成员。</template></NFormItem><NFormItem :label="action === 'REJECT' ? '驳回原因' : '处理意见'" :required="action === 'REJECT'"><NInput v-model:value="comment" type="textarea" :maxlength="1000" :autosize="{ minRows: 3, maxRows: 6 }" :disabled="saving" placeholder="请输入处理意见" /></NFormItem><div class="workflow-form-actions"><NButton :disabled="saving" @click="closeAction">取消</NButton><NButton :type="action === 'REJECT' ? 'error' : 'primary'" attr-type="submit" :loading="saving" :disabled="actionConflict">确认{{ actionNames[action] }}</NButton></div></NForm>
    </NModal>
  </ErpPageShell>
</template>

<style scoped>
.workflow-card { display: flex; flex: 1; flex-direction: column; min-height: 0; overflow: hidden; border: 1px solid var(--erp-color-border); border-radius: var(--erp-radius-card); background: var(--erp-color-surface); }
.workflow-card :deep(.n-tabs) { height: 100%; }
.workflow-card :deep(.n-tabs-pane-wrapper) { flex: 1; min-height: 0; }
.workflow-card :deep(.n-tab-pane) { display: flex; flex-direction: column; min-height: 0; height: 100%; }
.workflow-search { display: flex; align-items: center; gap: var(--erp-space-3); padding: var(--erp-space-4); }
.workflow-search .n-input { width: 280px; }
.workflow-help { color: var(--erp-color-text-secondary); font-size: var(--erp-font-size-xs); }
.workflow-node-editor { display: flex; flex-direction: column; gap: var(--erp-space-4); margin: var(--erp-space-4) 0; }
.workflow-node-editor li, .workflow-snapshot li { padding: var(--erp-space-4); border: 1px solid var(--erp-color-border); border-radius: var(--erp-radius-card); }
.workflow-node-title, .workflow-task-list li { display: flex; align-items: center; justify-content: space-between; gap: var(--erp-space-3); }
.workflow-node-title > div, .workflow-task-actions { display: flex; gap: var(--erp-space-2); }
.workflow-node-fields { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 0 var(--erp-space-4); margin-top: var(--erp-space-4); }
.workflow-form-actions { display: flex; justify-content: flex-end; gap: var(--erp-space-2); margin-top: var(--erp-space-4); }
.workflow-detail-heading { font-size: var(--erp-font-size-title); font-weight: 600; margin: var(--erp-space-6) 0 var(--erp-space-3); }
.workflow-snapshot, .workflow-task-list { display: flex; flex-direction: column; gap: var(--erp-space-3); }
.workflow-task-list li { padding: var(--erp-space-3); border-bottom: 1px solid var(--erp-color-border); }
.workflow-record-comment { white-space: pre-wrap; overflow-wrap: anywhere; }
:global(.workflow-definition-dialog) { width: 820px; max-width: calc(100vw - 32px); max-height: calc(100vh - 32px); overflow-y: auto; }
:global(.workflow-action-dialog) { width: 520px; max-width: calc(100vw - 32px); }
@media (max-width: 900px) { .workflow-node-fields { grid-template-columns: 1fr; } }
</style>
