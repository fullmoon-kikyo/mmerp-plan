<script setup lang="ts">
import { computed, onBeforeUnmount, watch } from 'vue';
import { BasicLayout, UserDropdown } from '@vben/layouts';
import { updatePreferences } from '@vben/preferences';
import { useUserStore } from '@vben/stores';
import { getAppearance } from '#/api/system-administration';
import { useAuthStore } from '#/store';
import { getAuthMode } from '#/utils/auth-mode';
const userStore = useUserStore();
const authStore = useAuthStore();
const name = computed(() => userStore.userInfo?.realName ?? '技术验证');
const formal = computed(() => userStore.userInfo?.roles?.includes('system-user') ?? false);
let appearanceGeneration = 0;
watch(() => userStore.userInfo?.userId, async () => {
  const current = ++appearanceGeneration;
  if (getAuthMode() !== 'system') {
    updatePreferences({ app: { name: import.meta.env.VITE_APP_TITLE } }); return;
  }
  try {
    const appearance = await getAppearance();
    if (current === appearanceGeneration && appearance?.name) updatePreferences({ app: { name: appearance.name } });
  } catch {
    // A display parameter must not prevent opening the workspace.
    if (current === appearanceGeneration) updatePreferences({ app: { name: import.meta.env.VITE_APP_TITLE } });
  }
}, { immediate: true });
onBeforeUnmount(() => { appearanceGeneration++; });
</script>
<template>
  <BasicLayout @clear-preferences-and-logout="authStore.logout(false)">
    <template #user-dropdown><UserDropdown avatar="/mes-mark.svg" :menus="[]" :text="name" :description="formal ? '模具加工车间' : '本地技术验证'" :tag-text="formal ? '正式账号' : '阶段 0'" @logout="authStore.logout(false)" /></template>
  </BasicLayout>
</template>
