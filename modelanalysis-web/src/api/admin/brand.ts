import { del, get, post, put } from '../http'
import type { PageQuery, PageResult } from './common'

export interface DictBrand {
  id?: number
  brandCode: string
  brandNameCn: string
  brandNameEn: string
  aliases?: string
  country?: string
  remark?: string
  status?: number
}

export const brandApi = {
  page: (q: PageQuery) => get<PageResult<DictBrand>>('/admin/brand/page', { params: q }),
  list: () => get<DictBrand[]>('/admin/brand/list'),
  create: (b: DictBrand) => post<DictBrand>('/admin/brand', b),
  update: (id: number, b: DictBrand) => put<DictBrand>(`/admin/brand/${id}`, b),
  remove: (id: number) => del<void>(`/admin/brand/${id}`)
}
