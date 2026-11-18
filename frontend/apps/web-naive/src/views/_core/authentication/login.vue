<script lang="ts" setup>
import type { VbenFormSchema } from '@vben/common-ui';
import { AuthenticationLogin, z } from '@vben/common-ui';
import { computed } from 'vue';
import { useAuthStore } from '#/store';
import type { AuthMode } from '#/utils/auth-mode';
const props = withDefaults(defineProps<{ authMode?: AuthMode }>(), { authMode: 'technical' });
const authStore = useAuthStore();
const formSchema = computed<VbenFormSchema[]>(() => [
  { component: 'VbenInput', fieldName: 'username', label: '账号', componentProps: { placeholder: props.authMode === 'system' ? '输入登录名' : '输入技术验证账号', autocomplete: 'username' }, rules: z.string().min(1, '请输入账号') },
  { component: 'VbenInputPassword', fieldName: 'password', label: '密码', componentProps: { placeholder: props.authMode === 'system' ? '输入密码' : '输入环境中配置的密码', autocomplete: 'current-password' }, rules: z.string().min(1, '请输入密码') },
]);
function submit(values: Record<string, unknown>) { return authStore.authLogin(values, undefined, props.authMode); }
</script>
<template><AuthenticationLogin :form-schema="formSchema" :loading="authStore.loginLoading" :show-code-login="false" :show-qrcode-login="false" :show-forget-password="false" :show-register="false" :show-remember-me="false" :show-third-party-login="false" @submit="submit" /></template>
