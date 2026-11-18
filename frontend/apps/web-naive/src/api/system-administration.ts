import { api } from './client';
import type { paths } from './generated/schema';

type JsonBody<T extends { requestBody?: unknown }> = NonNullable<T['requestBody']> extends { content: { 'application/json': infer B } } ? B : never;
export type RoleCommand = JsonBody<paths['/api/system/roles']['post']>;
export type DepartmentCommand = JsonBody<paths['/api/system/departments']['post']>;
export type SettingCommand = JsonBody<paths['/api/system/settings']['post']>;

export async function getPermissions() {
  const { data } = await api.GET('/api/system/permissions'); return data?.data ?? [];
}
export async function getRoles() {
  const { data } = await api.GET('/api/system/roles'); return data?.data ?? [];
}
export async function getRolesPage(query: string, page: number, pageSize: number) {
  const { data } = await api.GET('/api/system/roles/page', { params: { query: { query, page, pageSize } } });
  if (!data?.data) throw new Error('角色列表响应无效'); return data.data;
}
export async function saveRole(id: string | undefined, body: RoleCommand) {
  const result = id ? await api.PUT('/api/system/roles/{id}', { params: { path: { id } }, body }) : await api.POST('/api/system/roles', { body });
  return result.data?.data;
}
export async function deleteRole(id: string, expectedVersion: number) {
  await api.DELETE('/api/system/roles/{id}', { params: { path: { id }, query: { expectedVersion } } });
}
export async function getDepartments() {
  const { data } = await api.GET('/api/system/departments'); return data?.data ?? [];
}
export async function saveDepartment(id: string | undefined, body: DepartmentCommand) {
  const result = id ? await api.PUT('/api/system/departments/{id}', { params: { path: { id } }, body }) : await api.POST('/api/system/departments', { body });
  return result.data?.data;
}
export async function deleteDepartment(id: string, expectedVersion: number) {
  await api.DELETE('/api/system/departments/{id}', { params: { path: { id }, query: { expectedVersion } } });
}
export async function getSettings() {
  const { data } = await api.GET('/api/system/settings'); return data?.data ?? [];
}
export async function getSettingsPage(query: string, page: number, pageSize: number) {
  const { data } = await api.GET('/api/system/settings/page', { params: { query: { query, page, pageSize } } });
  if (!data?.data) throw new Error('参数列表响应无效'); return data.data;
}
export async function saveSetting(id: string | undefined, body: SettingCommand) {
  const result = id ? await api.PUT('/api/system/settings/{id}', { params: { path: { id } }, body }) : await api.POST('/api/system/settings', { body });
  return result.data?.data;
}
export async function deleteSetting(id: string, expectedVersion: number) {
  await api.DELETE('/api/system/settings/{id}', { params: { path: { id }, query: { expectedVersion } } });
}
export async function assignRoles(id: string, roleIds: string[], expectedVersion: number) {
  await api.POST('/api/system/users/{id}/roles', { params: { path: { id } }, body: { roleIds, expectedVersion } });
}
export async function assignDepartment(id: string, departmentId: string | null, expectedVersion: number) {
  await api.POST('/api/system/users/{id}/department', { params: { path: { id } }, body: { departmentId, expectedVersion } });
}
export async function getAppearance() {
  const { data } = await api.GET('/api/system/appearance'); return data?.data;
}

export type Role = Awaited<ReturnType<typeof getRoles>>[number];
export type Department = Awaited<ReturnType<typeof getDepartments>>[number];
export type Setting = Awaited<ReturnType<typeof getSettings>>[number];
export type Permission = Awaited<ReturnType<typeof getPermissions>>[number];
