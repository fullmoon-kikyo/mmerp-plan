<script setup lang="ts">
import { computed } from "vue";
import { NTag } from "#/adapter/naive";
const props = withDefaults(
  defineProps<{ status: string; label?: string; size?: "small" | "medium" }>(),
  { size: "small" },
);
const semantic = {
  success: "success",
  processing: "info",
  warning: "warning",
  danger: "error",
  neutral: "default",
} as const;
const type = computed(() => semantic[props.status as keyof typeof semantic] ?? "default");
</script>
<template>
  <NTag :type="type" :size="size">{{ label || status }}</NTag>
</template>
