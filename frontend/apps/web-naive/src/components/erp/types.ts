import type { Component } from "vue";
export interface RowAction {
  key: string;
  label: string;
  icon: Component;
  danger?: boolean;
  permission?: string;
  disabled?: boolean;
  confirm?: boolean;
}

/** The column field is a display field; the page maps it to an API whitelist. */
export interface ErpTableSort {
  field: string;
  order: "asc" | "desc";
}

export interface ErpTableScroll {
  left: number;
  top: number;
}
