<script lang="ts" setup>
import type { VbenFormSchema } from '@vben/common-ui';
import { AuthenticationLogin, z } from '@vben/common-ui';
import { useAuthStore } from '#/store';
const authStore = useAuthStore();
const formSchema: VbenFormSchema[] = [
  { component: 'VbenInput', fieldName: 'username', label: '账号', componentProps: { placeholder: '输入技术验证账号', autocomplete: 'username' }, rules: z.string().min(1, '请输入账号') },
  { component: 'VbenInputPassword', fieldName: 'password', label: '密码', componentProps: { placeholder: '输入环境中配置的密码', autocomplete: 'current-password' }, rules: z.string().min(1, '请输入密码') },
];
</script>
<template><AuthenticationLogin :form-schema="formSchema" :loading="authStore.loginLoading" :show-code-login="false" :show-qrcode-login="false" :show-forget-password="false" :show-register="false" :show-remember-me="false" :show-third-party-login="false" @submit="authStore.authLogin" /></template>
