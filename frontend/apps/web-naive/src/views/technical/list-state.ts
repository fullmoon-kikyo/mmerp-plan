import type { RecordSortDirection, RecordSortField } from "#/api/technical";
import type { ErpTableScroll } from "#/components/erp/types";
import { createPageStateCache } from "#/utils/page-state-cache";

export interface TechnicalListState {
  query: string;
  appliedQuery: string;
  page: number;
  pageSize: number;
  sortBy: RecordSortField;
  sortDirection: RecordSortDirection;
  scroll: ErpTableScroll;
}

// Display metadata only. Business rows, forms and credentials never enter this cache.
export const technicalListStateCache = createPageStateCache<TechnicalListState>(10);
