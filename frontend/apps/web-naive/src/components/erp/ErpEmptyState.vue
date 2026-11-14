<script setup lang="ts">
import { NButton, NEmpty } from "naive-ui";
defineProps<{ message: string; action?: string }>();
defineEmits<{ action: [] }>();
</script>
<template>
  <NEmpty class="erp-empty" :description="message"
    ><template v-if="action" #extra
      ><NButton @click="$emit('action')">{{ action }}</NButton></template
    ></NEmpty
  >
</template>
<style scoped>
.erp-empty {
  padding: var(--erp-space-8);
}
</style>
