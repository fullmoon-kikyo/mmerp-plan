import { api } from './client';
import type { paths } from './generated/schema';

type JsonBody<T extends { requestBody?: unknown }> = NonNullable<T['requestBody']> extends { content: { 'application/json': infer B } } ? B : never;
export type DefinitionCommand = JsonBody<paths['/api/workflow/definitions']['post']>;
export type TaskActionCommand = JsonBody<paths['/api/workflow/tasks/{id}/actions']['post']>;

export async function getWorkflowDefinitions(query: string, page: number, pageSize: number) {
  const { data } = await api.GET('/api/workflow/definitions', { params: { query: { query, page, pageSize } } });
  if (!data?.data) throw new Error('流程定义响应无效'); return data.data;
}
export async function saveWorkflowDefinition(id: string | undefined, body: DefinitionCommand) {
  const result = id ? await api.PUT('/api/workflow/definitions/{id}', { params: { path: { id } }, body }) : await api.POST('/api/workflow/definitions', { body });
  if (!result.data?.data) throw new Error('流程定义保存响应无效'); return result.data.data;
}
export async function getWorkflowGroups(query = '') {
  const { data } = await api.GET('/api/workflow/groups', { params: { query: { query } } });
  return data?.data ?? [];
}
export async function getWorkflowTasks(box: 'PENDING' | 'PROCESSED', query: string, page: number, pageSize: number) {
  const { data } = await api.GET('/api/workflow/tasks', { params: { query: { box, query, page, pageSize } } });
  if (!data?.data) throw new Error('审批任务响应无效'); return data.data;
}
export async function getWorkflowInstances(query: string, page: number, pageSize: number) {
  const { data } = await api.GET('/api/workflow/instances', { params: { query: { query, page, pageSize } } });
  if (!data?.data) throw new Error('发起记录响应无效'); return data.data;
}
export async function getWorkflowDetail(id: string) {
  const { data } = await api.GET('/api/workflow/instances/{id}', { params: { path: { id } } });
  if (!data?.data) throw new Error('审批详情响应无效'); return data.data;
}
export async function actOnWorkflowTask(id: string, body: TaskActionCommand) {
  const { data } = await api.POST('/api/workflow/tasks/{id}/actions', { params: { path: { id } }, body });
  if (!data?.data) throw new Error('审批处理响应无效'); return data.data;
}

export type WorkflowDefinition = NonNullable<Awaited<ReturnType<typeof getWorkflowDefinitions>>['items']>[number];
export type WorkflowGroup = Awaited<ReturnType<typeof getWorkflowGroups>>[number];
export type WorkflowTask = NonNullable<Awaited<ReturnType<typeof getWorkflowTasks>>['items']>[number];
export type WorkflowInstance = NonNullable<Awaited<ReturnType<typeof getWorkflowInstances>>['items']>[number];
export type WorkflowDetail = Awaited<ReturnType<typeof getWorkflowDetail>>;
