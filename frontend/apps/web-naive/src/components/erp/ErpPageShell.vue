<script setup lang="ts">
import { Page } from "@vben/common-ui";
defineProps<{ title: string; description?: string }>();
</script>
<template>
  <Page auto-content-height content-class="erp-page-shell"
    ><header>
      <h1>{{ title }}</h1>
      <p v-if="description">{{ description }}</p>
    </header>
    <slot
  /></Page>
</template>
<style scoped>
:deep(.erp-page-shell) {
  padding: var(--erp-page-padding);
  display: flex;
  flex-direction: column;
  gap: var(--erp-space-3);
  background: var(--erp-color-page-bg);
  min-height: 0;
  color: var(--erp-color-text-primary);
}
header {
  flex-shrink: 0;
}
h1 {
  font-size: var(--erp-font-size-title);
  font-weight: 600;
}
p {
  color: var(--erp-color-text-secondary);
  margin-top: var(--erp-space-1);
}
</style>
