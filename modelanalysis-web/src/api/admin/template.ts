import { del, get, post, put } from '../http'
import type { PageQuery, PageResult } from './common'

export interface ModelTemplate {
  id?: number
  templateCode: string
  brandCode: string
  seriesCode: string
  deviceTypeCode: string
  templateSignature?: string
  /** JSON 字符串 */
  templateStruct: string
  /** JSON 字符串（数组） */
  requiredSlots?: string
  /** JSON 字符串（数组） */
  exampleInputs?: string
  status?: string
  grayRatio?: number
  source?: string
  support?: number
  confidence?: number
  remark?: string
}

export interface RegexTestRequest {
  regex: string
  sample: string
  compactWhitespace?: boolean
}

export interface RegexTestResponse {
  matched: boolean
  input: string
  compact: string
  error?: string
  groups?: { name: string; value: string; start: number; end: number }[]
}

export interface TemplateSampleRow {
  id: number
  modelCode: string
  brandHint?: string
  seriesLabel?: string
  parseStatus?: string
  parseTemplateCode?: string
  goldSlots: Record<string, unknown>
  normalized: string
  compact: string
  matched: boolean
  groups?: Record<string, string>
  literals?: Record<string, string>
  diff?: Record<string, { gold: string; got: string }>
  diffCount?: number
}

export interface TemplateSamplesResponse {
  template: ModelTemplate
  cluster?: {
    clusterId: string
    signature: string
    size: number
    centroidText?: string
  }
  samples: TemplateSampleRow[]
  sampleCount?: number
  matchedCount?: number
  error?: string
}

export interface TemplateStats {
  templateCount: number
  totalSupport: number
  supportNote?: string
  avgConfidence: number
  byStatus: Record<string, number>
  bySource: Record<string, number>
  supportByStatus: Record<string, number>
  /** 真实金标覆盖（来自 gold_dataset.parse_status='parsed'，与筛选条件无关） */
  totalGold: number
  realParsed: number
  goldByStatus: Record<string, number>
}

export interface TemplateStatsQuery {
  brandCode?: string
  seriesCode?: string
  status?: string
  source?: string
}

export const templateApi = {
  page: (q: PageQuery) => get<PageResult<ModelTemplate>>('/admin/template/page', { params: q }),
  stats: (q: TemplateStatsQuery = {}) => get<TemplateStats>('/admin/template/stats', { params: q }),
  get: (id: number) => get<ModelTemplate>(`/admin/template/${id}`),
  create: (b: ModelTemplate) => post<ModelTemplate>('/admin/template', b),
  update: (id: number, b: ModelTemplate) => put<ModelTemplate>(`/admin/template/${id}`, b),
  remove: (id: number) => del<void>(`/admin/template/${id}`),
  changeStatus: (id: number, status: string) =>
    post<ModelTemplate>(`/admin/template/${id}/status`, undefined, { params: { status } }),
  reload: () => post<void>('/admin/template/reload'),
  regexTest: (req: RegexTestRequest) => post<RegexTestResponse>('/admin/template/regex-test', req),
  /** 模板审核视图：返回该模板对应簇的样本列表 + 实时模拟解析结果 */
  samples: (id: number) => get<TemplateSamplesResponse>(`/admin/template/${id}/samples`)
}
