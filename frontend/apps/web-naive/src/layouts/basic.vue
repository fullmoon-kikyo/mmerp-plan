<script setup lang="ts">
import { computed } from 'vue';
import { BasicLayout, UserDropdown } from '@vben/layouts';
import { useUserStore } from '@vben/stores';
import { useAuthStore } from '#/store';
const userStore = useUserStore();
const authStore = useAuthStore();
const name = computed(() => userStore.userInfo?.realName ?? '技术验证');
</script>
<template>
  <BasicLayout @clear-preferences-and-logout="authStore.logout(false)">
    <template #user-dropdown><UserDropdown avatar="/mes-mark.svg" :menus="[]" :text="name" description="本地技术验证" tag-text="阶段 0" @logout="authStore.logout(false)" /></template>
  </BasicLayout>
</template>
