import { del, get, post, put } from '../http'
import type { PageQuery, PageResult } from './common'

export interface SlotLookup {
  id?: number
  tableName: string
  contextKey?: string
  rawChar: string
  parsedValue: string
  numericValue?: number | null
  unit?: string
  confidence?: number
  source?: string
  remark?: string
  status?: number
}

export interface SlotLookupBulkRequest {
  tableName: string
  contextKey?: string
  lines: string[]
  overwrite?: boolean
}

export interface SlotLookupBulkResult {
  inserted: number
  updated: number
  skipped: number
  failed: number
}

export const slotLookupApi = {
  page: (q: PageQuery) =>
    get<PageResult<SlotLookup>>('/admin/slot-lookup/page', { params: q }),
  tables: () => get<string[]>('/admin/slot-lookup/tables'),
  create: (b: SlotLookup) => post<SlotLookup>('/admin/slot-lookup', b),
  update: (id: number, b: SlotLookup) => put<SlotLookup>(`/admin/slot-lookup/${id}`, b),
  remove: (id: number) => del<void>(`/admin/slot-lookup/${id}`),
  bulk: (req: SlotLookupBulkRequest) =>
    post<SlotLookupBulkResult>('/admin/slot-lookup/bulk', req),
  reload: () => post<void>('/admin/slot-lookup/reload')
}
