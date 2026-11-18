import { api } from './client';
import type { components } from './generated/schema';

export type SystemUserView = components['schemas']['UserView'];
export type SystemWorkspace = components['schemas']['Workspace'];

export async function getSystemWorkspace() {
  const { data } = await api.GET('/api/system/workspace');
  if (!data?.data) throw new Error('工作台响应无效');
  return data.data;
}
export async function getSystemUsers(query: string, page: number, pageSize: number) {
  const { data } = await api.GET('/api/system/users', { params: { query: { query, page, pageSize } } });
  if (!data?.data) throw new Error('账号列表响应无效'); return data.data;
}
export async function createSystemUser(body: components['schemas']['CreateUser']) {
  const { data } = await api.POST('/api/system/users', { body }); return data?.data;
}
export async function getSystemAudit(page: number, pageSize: number) {
  const { data } = await api.GET('/api/system/audit', { params: { query: { page, pageSize } } }); return data?.data;
}
