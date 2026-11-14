<script setup lang="ts">
import { ref } from "vue";
import ErpDataTable from "../../apps/web-naive/src/components/erp/ErpDataTable.vue";
import type { VxeTableGridColumns } from "../../apps/web-naive/src/adapter/vxe-table";

const rows = Array.from({ length: 1200 }, (_, index) => ({
  id: String(index + 1),
  title: `性能样例-${String(index + 1).padStart(4, "0")}`,
  description: "仅用于测试浏览器虚拟滚动；未写入业务数据库",
}));
const columns: VxeTableGridColumns = [
  { type: "checkbox", width: 48, fixed: "left" },
  { field: "id", title: "编号", width: 100 },
  { field: "title", title: "标题", minWidth: 240 },
  { field: "description", title: "说明", minWidth: 500 },
  { field: "actions", title: "操作", width: 100, fixed: "right", slots: { default: "actions" } },
];
const selected = ref(0);
</script>
<template>
  <main class="fixture">
    <p>1200 行技术测试数据 · 已选 {{ selected }}</p>
    <ErpDataTable :rows="rows" :columns="columns" :loading="false" :height="520" table-id="performance-fixture" @selection-change="selected = $event">
      <template #actions="{ row }"><button :aria-label="`查看${row.id}`">查看</button></template>
    </ErpDataTable>
  </main>
</template>
<style scoped>
.fixture { display: flex; flex-direction: column; margin: 12px; height: 640px; min-height: 0; }
</style>
