<script setup lang="ts">
import { computed } from "vue";
import { useAccessStore } from "@vben/stores";
import { NButton, NDropdown, NSpace, NTooltip, dialog } from "#/adapter/naive";
import type { RowAction } from "./types";
const props = withDefaults(
  defineProps<{ actions: RowAction[]; row: unknown; maxVisible?: number }>(),
  { maxVisible: 3 },
);
const emit = defineEmits<{ action: [key: string, row: unknown] }>();
const access = useAccessStore();
const allowed = computed(() =>
  props.actions.filter(
    (action) => !action.permission || access.accessCodes.includes(action.permission),
  ),
);
const overflow = computed(() =>
  allowed.value
    .slice(props.maxVisible)
    .map((action) => ({ key: action.key, label: action.label, disabled: action.disabled })),
);
function run(key: string) {
  const action = allowed.value.find((item) => item.key === key);
  if (!action || action.disabled) return;
  if (action.danger || action.confirm)
    dialog.warning({
      title: "确认操作",
      content: `确认${action.label}？`,
      positiveText: "确认",
      negativeText: "取消",
      onPositiveClick: () => emit("action", key, props.row),
    });
  else emit("action", key, props.row);
}
</script>
<template>
  <NSpace :wrap="false" :size="8"
    ><NTooltip v-for="action in allowed.slice(0, maxVisible)" :key="action.key"
      ><template #trigger
        ><NButton
          quaternary
          circle
          size="small"
          :type="action.danger ? 'error' : 'primary'"
          :disabled="action.disabled"
          :aria-label="action.label"
          @click="run(action.key)"
          ><component :is="action.icon" /></NButton></template
      >{{ action.label }}</NTooltip
    ><NDropdown v-if="overflow.length" :options="overflow" @select="(key) => run(String(key))"
      ><NButton quaternary aria-label="更多操作">···</NButton></NDropdown
    ></NSpace
  >
</template>
