<script setup lang="ts">
import { NButton, NInput } from "naive-ui";
defineProps<{ modelValue: string; loading?: boolean }>();
defineEmits<{ "update:modelValue": [value: string]; search: []; reset: [] }>();
</script>
<template>
  <form class="erp-search" @submit.prevent="$emit('search')">
    <label for="record-query">标题</label
    ><NInput
      id="record-query"
      :value="modelValue"
      placeholder="按标题查询"
      clearable
      @update:value="$emit('update:modelValue', $event)"
    /><NButton type="primary" attr-type="submit" :loading="loading">搜索</NButton
    ><NButton :disabled="loading" @click="$emit('reset')">重置</NButton>
  </form>
</template>
<style scoped>
.erp-search {
  display: flex;
  align-items: center;
  gap: var(--erp-space-2);
  padding: var(--erp-space-4);
  background: var(--erp-color-surface);
  border: 1px solid var(--erp-color-border);
  border-radius: var(--erp-radius-card);
}
label {
  white-space: nowrap;
}
.n-input {
  max-width: calc(var(--erp-sidebar-width) + var(--erp-space-8));
}
</style>
