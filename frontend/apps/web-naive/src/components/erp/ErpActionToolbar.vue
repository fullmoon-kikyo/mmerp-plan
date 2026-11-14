<template>
  <div class="erp-toolbar">
    <slot />
    <div class="erp-toolbar-end"><slot name="end" /></div>
  </div>
</template>
<style scoped>
.erp-toolbar {
  display: flex;
  align-items: center;
  gap: var(--erp-space-2);
  padding: var(--erp-space-4);
}
.erp-toolbar-end {
  margin-left: auto;
  color: var(--erp-color-text-secondary);
}
</style>
