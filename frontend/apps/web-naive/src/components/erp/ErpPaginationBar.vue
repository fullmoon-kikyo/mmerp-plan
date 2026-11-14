<script setup lang="ts">
import { NPagination } from "naive-ui";
defineProps<{ page: number; pageSize: number; total: number; disabled?: boolean }>();
defineEmits<{ "update:page": [value: number]; "update:pageSize": [value: number] }>();
</script>
<template>
  <footer class="erp-pagination">
    <span>共 {{ total }} 条</span
    ><NPagination
      :page="page"
      :page-size="pageSize"
      :item-count="total"
      :disabled="disabled"
      :page-sizes="[10, 20, 50, 100]"
      show-size-picker
      @update:page="$emit('update:page', $event)"
      @update:page-size="$emit('update:pageSize', $event)"
    />
  </footer>
</template>
<style scoped>
.erp-pagination {
  margin-top: auto;
  flex-shrink: 0;
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding: var(--erp-space-4);
  border-top: 1px solid var(--erp-color-border);
}
</style>
