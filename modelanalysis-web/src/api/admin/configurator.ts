import { get, post } from '../http'

export interface ImportResult {
  templateCode: string
  regex: string
  slotLookupRows: number
  error?: string
}

export interface ProductSeriesConfig {
  id: number
  seriesPrefix: string
  sName: string
  stName: string
  templateCode: string
  status: number
  createdAt: string
}

export const configuratorApi = {
  /** 导入系列配置 JSON，直接传 JSON 字符串 */
  importConfig: (rawJson: string) =>
    post<ImportResult>('/admin/configurator/import', rawJson, {
      headers: { 'Content-Type': 'text/plain;charset=utf-8' }
    }),
  list: () => get<ProductSeriesConfig[]>('/admin/configurator/list')
}
