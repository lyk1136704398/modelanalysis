import { del, get, post, put } from '../http'
import type { PageQuery, PageResult } from './common'

export interface DictSeries {
  id?: number
  seriesCode: string
  brandCode: string
  deviceTypeCode: string
  seriesNameCn?: string
  seriesNameEn?: string
  caseSensitive?: number
  aliases?: string
  remark?: string
  status?: number
}

export const seriesApi = {
  page: (q: PageQuery) => get<PageResult<DictSeries>>('/admin/series/page', { params: q }),
  list: (brandCode?: string) =>
    get<DictSeries[]>('/admin/series/list', { params: brandCode ? { brandCode } : {} }),
  create: (b: DictSeries) => post<DictSeries>('/admin/series', b),
  update: (id: number, b: DictSeries) => put<DictSeries>(`/admin/series/${id}`, b),
  remove: (id: number) => del<void>(`/admin/series/${id}`)
}
