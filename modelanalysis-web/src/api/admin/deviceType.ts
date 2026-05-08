import { del, get, post, put } from '../http'
import type { PageQuery, PageResult } from './common'

export interface DictDeviceType {
  id?: number
  typeCode: string
  typeNameCn: string
  typeNameEn: string
  parentCode?: string
  aliases?: string
  remark?: string
  status?: number
}

export const deviceTypeApi = {
  page: (q: PageQuery) => get<PageResult<DictDeviceType>>('/admin/device-type/page', { params: q }),
  list: () => get<DictDeviceType[]>('/admin/device-type/list'),
  create: (b: DictDeviceType) => post<DictDeviceType>('/admin/device-type', b),
  update: (id: number, b: DictDeviceType) => put<DictDeviceType>(`/admin/device-type/${id}`, b),
  remove: (id: number) => del<void>(`/admin/device-type/${id}`)
}
