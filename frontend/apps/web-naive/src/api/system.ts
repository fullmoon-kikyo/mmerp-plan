import { api } from './client';
import type { components } from './generated/schema';

export type SystemContext = components['schemas']['SessionContext'];
export type Workshop = components['schemas']['Workshop'];
export type SystemUserView = components['schemas']['UserView'];
export type SystemWorkspace = components['schemas']['Workspace'];

export async function getSystemContext() {
  const { data } = await api.GET('/api/system/context');
  if (!data?.data) throw new Error('车间上下文响应无效');
  return data.data;
}
export async function switchSystemWorkshop(workshopId: string, expectedVersion: number) {
  const { data } = await api.POST('/api/system/context/switch', { body: { workshopId, expectedVersion } });
  if (!data?.data) throw new Error('切换响应无效');
  return data.data;
}
export async function getSystemWorkspace(version: number) {
  const { data } = await api.GET('/api/system/workspace', { params: { header: { 'X-Workshop-Context-Version': version } } });
  if (!data?.data) throw new Error('工作台响应无效');
  return data.data;
}
export async function getSystemWorkshops() {
  const { data } = await api.GET('/api/system/workshops');return data?.data ?? [];
}
export async function createSystemWorkshop(name: string) {
  const { data } = await api.POST('/api/system/workshops', { body: { name } });return data?.data;
}
export async function getSystemUsers(query: string, page: number, pageSize: number) {
  const { data } = await api.GET('/api/system/users', { params: { query: { query, page, pageSize } } });
  if (!data?.data) throw new Error('账号列表响应无效');return data.data;
}
export async function createSystemUser(body: components['schemas']['CreateUser']) {
  const { data } = await api.POST('/api/system/users', { body });return data?.data;
}
export async function grantSystemWorkshops(id: string, workshopIds: string[]) {
  const { data } = await api.POST('/api/system/users/{id}/workshops', { params: { path: { id } }, body: { workshopIds } });return data?.data;
}
export async function getSystemAudit(page: number, pageSize: number) {
  const { data } = await api.GET('/api/system/audit', { params: { query: { page, pageSize } } });return data?.data;
}
