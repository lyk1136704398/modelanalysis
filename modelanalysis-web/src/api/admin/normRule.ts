import { del, get, post, put } from '../http'
import type { PageQuery, PageResult } from './common'

export interface NormalizationRule {
  id?: number
  ruleCategory: string
  ruleCode: string
  pattern: string
  replacement?: string
  contextCondition?: string
  scope?: string
  priority?: number
  isRegex?: number
  preserveCase?: number
  status?: string
  remark?: string
  source?: string
}

export const normRuleApi = {
  page: (q: PageQuery) =>
    get<PageResult<NormalizationRule>>('/admin/normalization-rule/page', { params: q }),
  categories: () => get<string[]>('/admin/normalization-rule/categories'),
  create: (b: NormalizationRule) => post<NormalizationRule>('/admin/normalization-rule', b),
  update: (id: number, b: NormalizationRule) =>
    put<NormalizationRule>(`/admin/normalization-rule/${id}`, b),
  remove: (id: number) => del<void>(`/admin/normalization-rule/${id}`),
  toggle: (id: number) => post<NormalizationRule>(`/admin/normalization-rule/${id}/toggle`),
  reload: () => post<void>('/admin/normalization-rule/reload')
}
