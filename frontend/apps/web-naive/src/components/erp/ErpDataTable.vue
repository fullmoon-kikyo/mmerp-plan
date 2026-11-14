<script setup lang="ts">
import { nextTick, onBeforeUnmount, onMounted, watch } from "vue";
import { NButton } from "naive-ui";
import { useVbenVxeGrid } from "#/adapter/vxe-table";
import type { VxeTableGridColumns } from "#/adapter/vxe-table";
import type { ErpTableScroll, ErpTableSort } from "./types";

const props = defineProps<{
  rows: Record<string, unknown>[];
  loading: boolean;
  columns: VxeTableGridColumns;
  /** Stable, page-specific key. Without one, column preferences are not persisted. */
  tableId?: string;
  height?: number | string;
  sort?: ErpTableSort;
  scrollPosition?: ErpTableScroll;
}>();
const emit = defineEmits<{
  "selection-change": [count: number];
  "sort-change": [sort: ErpTableSort | null];
  "scroll-change": [position: ErpTableScroll];
}>();
let mounted = false;
let restoringScroll = true;
let scrollRestoreRequest = 0;
const [Grid, grid] = useVbenVxeGrid({
  gridEvents: {
    // Vben reconfigures columns after option updates, including loading/data changes.
    // Vxe emits this after the new header columns are ready.
    columnsChange: syncSort,
    initRendered: restoreScroll,
    dataRendered: restoreScroll,
    scroll: ({ scrollLeft, scrollTop }: { scrollLeft: number; scrollTop: number }) => {
      if (!restoringScroll && mounted) emit("scroll-change", { left: scrollLeft, top: scrollTop });
    },
    checkboxAll: ({ records }: { records: unknown[] }) => emit("selection-change", records.length),
    checkboxChange: ({ records }: { records: unknown[] }) =>
      emit("selection-change", records.length),
    sortChange: ({ field, order }: { field: string; order: string | null }) => {
      emit("sort-change", order === "asc" || order === "desc" ? { field, order } : null);
      // Restore the controlled indicator even when the parent keeps the same default.
      void nextTick(syncSort);
    },
  },
  gridOptions: {
    columns: props.columns,
    data: props.rows,
    loading: props.loading,
    rowConfig: { keyField: "id" },
    cellConfig: { height: 48 },
    headerCellConfig: { height: 40 },
    height: props.height ?? "auto",
    pagerConfig: { enabled: false },
    proxyConfig: { enabled: false },
    // The page owns all requests and ordering; never sort only the current page.
    sortConfig: { remote: true, multiple: false, defaultSort: props.sort },
    virtualYConfig: { enabled: true, gt: 100 },
    toolbarConfig: { custom: false },
    customConfig: { storage: Boolean(props.tableId), trigger: "manual" },
    id: props.tableId,
  },
});
function getScrollPosition(): ErpTableScroll {
  if (!mounted || restoringScroll) return { ...(props.scrollPosition ?? { left: 0, top: 0 }) };
  const current = grid.grid.getScrollData();
  return { left: current.scrollLeft, top: current.scrollTop };
}
async function restoreScroll() {
  if (!mounted || props.loading) return;
  const request = ++scrollRestoreRequest;
  restoringScroll = true;
  const position = props.scrollPosition ?? { left: 0, top: 0 };
  await grid.grid.scrollTo(position.left, position.top);
  if (!mounted || request !== scrollRestoreRequest) return;
  restoringScroll = false;
  emit("scroll-change", getScrollPosition());
}
defineExpose({ getScrollPosition });
function syncSort() {
  if (!mounted) return;
  const active = grid.grid.getSortColumns();
  // These public methods update indicators without firing sort-change or API requests.
  if (props.sort) {
    if (active.length === 1 && active[0]?.field === props.sort.field && active[0]?.order === props.sort.order) return;
    void grid.grid.setSort(props.sort);
  } else if (active.length) void grid.grid.clearSort();
}
onMounted(() => {
  mounted = true;
  syncSort();
});
onBeforeUnmount(() => { mounted = false; scrollRestoreRequest++; });
watch(() => props.sort, syncSort, { deep: true, flush: "post" });
watch(
  () => props.rows,
  (data) => {
    restoringScroll = true;
    void grid.grid.clearCheckboxRow();
    grid.setGridOptions({ data });
    emit("selection-change", 0);
  },
);
watch(
  () => props.columns,
  (columns) => grid.setGridOptions({ columns }),
);
watch(
  () => props.loading,
  (loading) => {
    restoringScroll = true;
    grid.setLoading(loading);
  },
);
watch(
  () => props.height,
  (height) => grid.setGridOptions({ height: height ?? "auto" }),
);
</script>
<template>
  <div class="erp-table">
    <Grid>
      <template #toolbar-tools>
        <NButton size="small" @click="grid.grid.openCustom()">列设置</NButton>
      </template>
      <template #actions="{ row }"><slot name="actions" :row="row" /></template>
    </Grid>
  </div>
</template>

<style scoped>
.erp-table {
  flex: 1;
  min-height: 0;
}
</style>
