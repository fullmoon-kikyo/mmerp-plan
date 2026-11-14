import { api } from "./client";
import type { components, operations } from "./generated/schema";
export type TechnicalRecord = components["schemas"]["Detail"];
export type SaveRecord = components["schemas"]["Save"];
export type UpdateRecord = components["schemas"]["Update"];

type RecordListQuery = NonNullable<operations["list"]["parameters"]["query"]>;
export type RecordSortField = NonNullable<RecordListQuery["sortBy"]>;
export type RecordSortDirection = NonNullable<RecordListQuery["sortDirection"]>;

export async function listRecords(
  query: string,
  page: number,
  pageSize: number,
  sortBy: RecordSortField = "id",
  sortDirection: RecordSortDirection = "desc",
) {
  const { data } = await api.GET("/api/technical/records", {
    params: { query: { query, page, pageSize, sortBy, sortDirection } },
  });
  if (!data?.data) throw new Error("列表响应缺少数据");
  return data.data;
}
export async function saveRecord(input: SaveRecord, record?: TechnicalRecord) {
  const result = record?.id
    ? await api.PUT("/api/technical/records/{id}", {
        params: { path: { id: record.id } },
        body: { ...input, version: record.version ?? 0 },
      })
    : await api.POST("/api/technical/records", { body: input });
  if (!result.data?.data) throw new Error("保存响应缺少数据");
  return result.data.data;
}
export async function recordAudit(id: string) {
  const { data } = await api.GET("/api/technical/records/{id}/audit", { params: { path: { id } } });
  return data?.data ?? [];
}
