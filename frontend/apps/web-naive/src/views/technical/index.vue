<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from "vue";
import { useAccessStore, useUserStore } from "@vben/stores";
import {
  NAlert,
  NButton,
  NDrawer,
  NDrawerContent,
  NForm,
  NFormItem,
  NInput,
  NModal,
  NSkeleton,
  NSpace,
  useMessage,
} from "#/adapter/naive";
import ErpPageShell from "#/components/erp/ErpPageShell.vue";
import ErpStandardSearchBar from "#/components/erp/ErpStandardSearchBar.vue";
import ErpActionToolbar from "#/components/erp/ErpActionToolbar.vue";
import ErpDataTable from "#/components/erp/ErpDataTable.vue";
import ErpPaginationBar from "#/components/erp/ErpPaginationBar.vue";
import ErpEmptyState from "#/components/erp/ErpEmptyState.vue";
import ErpRowActions from "#/components/erp/ErpRowActions.vue";
import ErpStatusTag from "#/components/erp/ErpStatusTag.vue";
import { Eye, Pencil } from "@vben/icons";
import type { ErpTableScroll, ErpTableSort, RowAction } from "#/components/erp/types";
import { ApiError } from "#/api/client";
import { listRecords, recordAudit, saveRecord } from "#/api/technical";
import type { RecordSortDirection, RecordSortField, TechnicalRecord } from "#/api/technical";
import type { VxeTableGridColumns } from "#/adapter/vxe-table";
import type { components } from "#/api/generated/schema";
import { technicalListStateCache } from "./list-state";

const columns: VxeTableGridColumns = [
  { type: "checkbox", width: 48, fixed: "left" },
  { field: "id", title: "编号", width: 100, sortable: true },
  { field: "title", title: "标题", minWidth: 180, sortable: true, showOverflow: "tooltip" },
  { field: "description", title: "说明", minWidth: 240, showOverflow: "tooltip" },
  { field: "version", title: "版本", width: 80 },
  { field: "updatedAtDisplay", title: "更新时间（上海）", minWidth: 200, sortable: true },
  { field: "actions", title: "操作", fixed: "right", width: 160, slots: { default: "actions" } },
];

const message = useMessage();
const access = useAccessStore();
const user = useUserStore();
const owner = user.userInfo?.userId;
const stateKey = owner ? JSON.stringify([owner, "technical-validation"]) : undefined;
const cacheGeneration = technicalListStateCache.generation;
const restored = stateKey ? technicalListStateCache.get(stateKey) : undefined;
const query = ref(restored?.query ?? "");
const appliedQuery = ref(restored?.appliedQuery ?? "");
const page = ref(restored?.page ?? 1);
const pageSize = ref(restored?.pageSize ?? 20);
const selectedCount = ref(0);
const sortBy = ref<RecordSortField>(restored?.sortBy ?? "id");
const sortDirection = ref<RecordSortDirection>(restored?.sortDirection ?? "desc");
const scrollPosition = ref<ErpTableScroll>(restored?.scroll ?? { left: 0, top: 0 });
const table = ref<InstanceType<typeof ErpDataTable>>();
const tableSort = computed<ErpTableSort>(() => ({
  field: sortBy.value === "updatedAt" ? "updatedAtDisplay" : sortBy.value,
  order: sortDirection.value,
}));
const dateTimeFormatter = new Intl.DateTimeFormat("zh-CN", {
  timeZone: "Asia/Shanghai",
  dateStyle: "short",
  timeStyle: "medium",
  hourCycle: "h23",
});
function displayTime(value?: string) {
  return value ? dateTimeFormatter.format(new Date(value)) : "";
}
const displayRows = computed(() =>
  rows.value.map((row) => ({
    ...row,
    updatedAtDisplay: displayTime(row.updatedAt),
  })),
);
const rows = ref<TechnicalRecord[]>([]);
const total = ref(0);
const loading = ref(false);
const firstLoad = ref(true);
const error = ref("");
const forbidden = ref(false);
const modal = ref(false);
const saving = ref(false);
const conflict = ref(false);
const editing = ref<TechnicalRecord>();
const title = ref("");
const description = ref("");
const fieldError = ref("");
const detail = ref<TechnicalRecord>();
const audits = ref<components["schemas"]["Audit"][]>([]);
const auditError = ref("");
const drawer = ref(false);
const canCreate = computed(() => access.accessCodes.includes("tech:record:create"));
const canUpdate = computed(() => access.accessCodes.includes("tech:record:update"));
const canAudit = computed(() => access.accessCodes.includes("tech:audit:read"));
const rowActions = computed<RowAction[]>(() => [
  { key: "detail", label: "详情", icon: Eye },
  ...(canUpdate.value ? [{ key: "edit", label: "修改", icon: Pencil }] : []),
]);
let listRequest = 0;
let detailRequest = 0;
let disposed = false;
onBeforeUnmount(() => {
  if (stateKey && owner === user.userInfo?.userId && access.accessToken) {
    const position = table.value?.getScrollPosition() ?? scrollPosition.value;
    technicalListStateCache.set(stateKey, {
      query: query.value,
      appliedQuery: appliedQuery.value,
      page: page.value,
      pageSize: pageSize.value,
      sortBy: sortBy.value,
      sortDirection: sortDirection.value,
      scroll: { left: position.left, top: position.top },
    }, cacheGeneration);
  }
  disposed = true;
  listRequest++;
  detailRequest++;
});

async function load() {
  if (disposed) return;
  const request = ++listRequest;
  loading.value = true;
  error.value = "";
  forbidden.value = false;
  try {
    const result = await listRecords(
      appliedQuery.value, page.value, pageSize.value, sortBy.value, sortDirection.value,
    );
    if (request !== listRequest) return;
    const lastPage = Math.max(1, Math.ceil((result.total ?? 0) / pageSize.value));
    if (page.value > lastPage) {
      page.value = lastPage;
      scrollPosition.value = { left: 0, top: 0 };
      await load();
      return;
    }
    rows.value = result.items ?? [];
    total.value = result.total ?? 0;
    selectedCount.value = 0;
  } catch (e) {
    if (request !== listRequest) return;
    forbidden.value = e instanceof ApiError && [401, 403].includes(e.status);
    error.value = e instanceof Error ? e.message : "列表加载失败";
  } finally {
    if (request === listRequest) {
      loading.value = false;
      firstLoad.value = false;
    }
  }
}
function search() {
  appliedQuery.value = query.value;
  page.value = 1;
  scrollPosition.value = { left: 0, top: 0 };
  void load();
}
function reset() {
  if (stateKey) technicalListStateCache.delete(stateKey);
  query.value = "";
  sortBy.value = "id";
  sortDirection.value = "desc";
  search();
}
function changePage(value: number) {
  page.value = value;
  scrollPosition.value = { left: 0, top: 0 };
  void load();
}
function changePageSize(value: number) {
  pageSize.value = value;
  changePage(1);
}
function changeSort(sort: ErpTableSort | null) {
  const field = sort?.field === "updatedAtDisplay" ? "updatedAt" : sort?.field;
  // Display-only and action fields must never become API sort parameters.
  if (sort && field !== "id" && field !== "title" && field !== "updatedAt") return;
  sortBy.value = sort ? field as RecordSortField : "id";
  sortDirection.value = sort?.order ?? "desc";
  changePage(1);
}
function edit(row?: TechnicalRecord) {
  editing.value = row;
  title.value = row?.title ?? "";
  description.value = row?.description ?? "";
  fieldError.value = "";
  conflict.value = false;
  modal.value = true;
}
async function submit() {
  if (saving.value || conflict.value) return;
  if (!title.value.trim() || title.value.length > 120) {
    fieldError.value = "请输入 1～120 字符的标题";
    return;
  }
  if (description.value.length > 1000) {
    fieldError.value = "说明不能超过 1000 字符";
    return;
  }
  saving.value = true;
  fieldError.value = "";
  try {
    await saveRecord({ title: title.value, description: description.value }, editing.value);
    if (disposed) return;
    modal.value = false;
    message.success("保存成功");
    await load();
  } catch (e) {
    if (disposed) return;
    conflict.value = e instanceof ApiError && e.status === 409;
    fieldError.value = e instanceof Error ? e.message : "保存失败";
  } finally {
    if (!disposed) saving.value = false;
  }
}
async function showDetail(row: TechnicalRecord) {
  const request = ++detailRequest;
  detail.value = row;
  drawer.value = true;
  audits.value = [];
  auditError.value = "";
  if (canAudit.value && row.id) {
    try {
      const result = await recordAudit(row.id);
      if (request === detailRequest && drawer.value) audits.value = result;
    } catch (e) {
      if (request === detailRequest && drawer.value)
        auditError.value = e instanceof Error ? e.message : "审计加载失败";
    }
  }
}
onMounted(load);
</script>

<template>
  <ErpPageShell title="技术验证记录" description="阶段 0 · 验证查询、权限、版本与审计链路">
    <ErpStandardSearchBar v-model="query" :loading="loading" @search="search" @reset="reset" />
    <section class="records-card">
      <ErpActionToolbar
        ><NButton v-if="canCreate" type="primary" @click="edit()">新增记录</NButton
        ><NButton :loading="loading" @click="load">刷新</NButton
        ><template #end
          ><span v-if="selectedCount">已选 {{ selectedCount }} 项 · </span
          ><ErpStatusTag status="processing" label="技术验证样例" /></template
      ></ErpActionToolbar>
      <NSkeleton v-if="firstLoad && loading" text :repeat="8" />
      <ErpEmptyState
        v-else-if="forbidden"
        :message="error || '无访问权限，请重新登录或联系管理员'"
      />
      <ErpEmptyState v-else-if="error" :message="error" action="重新加载" @action="load" />
      <template v-else>
        <ErpDataTable
          v-if="rows.length"
          ref="table"
          :rows="displayRows"
          :columns="columns"
          :loading="loading"
          table-id="technical-validation-records"
          :sort="tableSort"
          :scroll-position="scrollPosition"
          @sort-change="changeSort"
          @scroll-change="scrollPosition = $event"
          @selection-change="selectedCount = $event"
          ><template #actions="{ row }"
            ><ErpRowActions
              :row="row"
              :actions="rowActions"
              @action="(key) => (key === 'detail' ? showDetail(row) : edit(row))" /></template
        ></ErpDataTable>
        <ErpEmptyState
          v-else
          :message="appliedQuery ? '没有符合条件的记录' : '暂无记录，新增一条开始验证'"
          :action="appliedQuery ? '清除查询条件' : undefined"
          @action="reset"
        />
      </template>
      <ErpPaginationBar
        :page="page"
        :page-size="pageSize"
        :total="total"
        :disabled="loading"
        @update:page="changePage"
        @update:page-size="changePageSize"
      />
    </section>
    <NModal
      v-model:show="modal"
      preset="card"
      class="record-dialog"
      :title="editing ? '修改技术验证记录' : '新增技术验证记录'"
      :mask-closable="!saving"
      :closable="!saving"
      :close-on-esc="!saving"
    >
      <NAlert v-if="fieldError" type="error" role="alert"
        >{{ fieldError
        }}<NButton
          v-if="conflict"
          text
          @click="
            modal = false;
            load();
          "
          >关闭并刷新记录</NButton
        ></NAlert
      >
      <NForm @submit.prevent="submit"
        ><NFormItem
          label="标题"
          required
          :validation-status="fieldError && !title.trim() ? 'error' : undefined"
          ><NInput
            v-model:value="title"
            aria-label="标题"
            :maxlength="120"
            :disabled="saving || conflict" /></NFormItem
        ><NFormItem label="说明"
          ><NInput
            v-model:value="description"
            aria-label="说明"
            type="textarea"
            :maxlength="1000"
            :disabled="saving || conflict" /></NFormItem
        ><NSpace justify="end"
          ><NButton :disabled="saving" @click="modal = false">取消</NButton
          ><NButton type="primary" attr-type="submit" :loading="saving" :disabled="saving || conflict"
            >保存</NButton
          ></NSpace
        ></NForm
      >
    </NModal>
    <NDrawer v-model:show="drawer" :width="560"
      ><NDrawerContent title="记录详情" closable
        ><template v-if="detail"
          ><h2>{{ detail.title }}</h2>
          <p>{{ detail.description || "未填写说明" }}</p>
          <p>版本 {{ detail.version }} · {{ displayTime(detail.updatedAt) }}（上海）</p>
          <h3 v-if="canAudit">操作审计</h3>
          <NAlert v-if="auditError" type="error">{{ auditError }}</NAlert>
          <p v-for="audit in audits" :key="audit.id">
            {{ audit.action }} · {{ audit.actorId }} · {{ displayTime(audit.occurredAt) }}（上海）
          </p></template
        ></NDrawerContent
      ></NDrawer
    >
  </ErpPageShell>
</template>
<style scoped>
.records-card {
  display: flex;
  flex-direction: column;
  flex: 1;
  min-height: 0;
  background: var(--erp-color-surface);
  border: 1px solid var(--erp-color-border);
  border-radius: var(--erp-radius-card);
  overflow: hidden;
}
:global(.record-dialog) {
  width: 560px;
  max-width: calc(100vw - var(--erp-space-8));
}
h2,
h3 {
  font-weight: 600;
  margin: var(--erp-space-4) 0 var(--erp-space-2);
}
</style>
