import { del, get, post } from '../http'
import http from '../http'
import type { PageResult, PageQuery } from './common'

export interface GoldDataset {
  id?: number
  sourceFile?: string
  rowNo?: number
  materialName?: string
  modelCode: string
  seriesLabel?: string
  breakingLabel?: string
  frameCurrentLabel?: string
  polesLabel?: string
  currentLabel?: string
  voltageLabel?: string
  curveLabel?: string
  rcdPolesLabel?: string
  goldSlotsJson?: string
  brandHint?: string
  parseStatus?: string
  parseTemplateCode?: string
  parseConfidence?: number
  parseResultJson?: string
  parseDiffJson?: string
  parseError?: string
  parseAt?: string
  createdAt?: string
  updatedAt?: string
}

export interface GoldStats {
  total: number
  activeTemplateCount: number
  byStatus: Record<string, number>
  bySeries: Array<{
    series_label: string
    total: number
    parsed: number
    partial: number
    failed: number
    mismatch: number
    pending: number
  }>
}

export interface GoldBatchSummary {
  total: number
  parsed: number
  partial: number
  mismatch: number
  failed: number
  costMs: number
}

export interface GoldQuery extends PageQuery {
  series?: string
  status?: string
  brand?: string
  templateCode?: string
}

export interface GoldImportReport {
  total: number
  imported: number
  skipped: number
  failed: number
  costMs: number
  errors: Array<{ row: number; msg: string }>
  importedIds: number[]
}

export const goldApi = {
  page: (q: GoldQuery) => get<PageResult<GoldDataset>>('/admin/gold/page', { params: q }),
  get: (id: number) => get<GoldDataset>(`/admin/gold/${id}`),
  parseOne: (id: number) => post<unknown>(`/admin/gold/${id}/run-parse`),
  runBatch: (params: { status?: string; limit?: number }) =>
    post<GoldBatchSummary>('/admin/gold/run-parse', null, { params }),
  stats: () => get<GoldStats>('/admin/gold/stats'),
  seriesList: () => get<string[]>('/admin/gold/series-list'),
  /** 上传金标 Excel 文件 (.xlsx/.xls，后端用 EasyExcel 解析)。 */
  upload: (file: File) => {
    const fd = new FormData()
    fd.append('file', file)
    return post<GoldImportReport>('/admin/gold/upload', fd, {
      headers: { 'Content-Type': 'multipart/form-data' }
    })
  },
  remove: (id: number) => del<void>(`/admin/gold/${id}`),
  batchRemove: (ids: number[]) => del<void>('/admin/gold/batch', { data: ids }),
  deleteByFilter: (params: { series?: string; status?: string; brand?: string; keyword?: string; templateCode?: string }) =>
    del<number>('/admin/gold/by-filter', { params }),
  /** 下载上传模板 Excel（GET /admin/gold/template），触发浏览器下载。 */
  downloadTemplate: async () => {
    const blob = (await http.get('/admin/gold/template', {
      responseType: 'blob',
      timeout: 15000
    })) as unknown as Blob
    const url = URL.createObjectURL(blob)
    const a = document.createElement('a')
    a.href = url
    a.download = '金标上传模板.xlsx'
    a.click()
    setTimeout(() => URL.revokeObjectURL(url), 1000)
  }
}
