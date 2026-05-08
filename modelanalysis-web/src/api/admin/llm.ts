import { get, post } from '../http'
import type { PageQuery, PageResult } from './common'

export interface LlmCallLog {
  id: number
  traceId?: string
  purpose: string
  model: string
  promptHash?: string
  promptExcerpt?: string
  responseExcerpt?: string
  inputTokens: number
  outputTokens: number
  latencyMs: number
  status: string
  errCode?: string
  errMessage?: string
  costRmb?: number
  createdAt: string
}

export interface OutlierRecord {
  id: number
  jobCode?: string
  raw: string
  reason: string
  detail?: string
  status: string
  reviewer?: string
  reviewedAt?: string
  createdAt: string
}

export interface LlmConfig {
  provider: string
  apiKeyAvailable: boolean
  parseModel: string
  embeddingModel: string
  timeoutMs: number
  maxRetries: number
  fallback: {
    enabled: boolean
    minConfidence: number
    maxCandidateTemplates: number
    writeOutlier: boolean
    asyncLog: boolean
    cacheTtlSeconds: number
  }
}

export interface FallbackSegment {
  name: string
  raw?: string
  value?: string
  unit?: string
  numericValue?: number
  confidence?: number
  matched?: boolean
}

export interface FallbackResult {
  action: 'SUCCESS' | 'ASK_USER' | 'UNKNOWN' | 'DISABLED'
  brand?: string
  series?: string
  deviceType?: string
  segments?: FallbackSegment[]
  confidence?: number
  question?: string
  errMessage?: string
  llmCallLogId?: number
  llmLatencyMs?: number
  llmRawText?: string
  totalMs?: number
}

export interface LlmCallQuery extends PageQuery {
  status?: string
  purpose?: string
  traceId?: string
}

export interface OutlierQuery extends PageQuery {
  status?: string
  reason?: string
}

export const llmApi = {
  calls: (q: LlmCallQuery) => get<PageResult<LlmCallLog>>('/admin/llm/calls', { params: q }),
  callDetail: (id: number) => get<LlmCallLog>(`/admin/llm/calls/${id}`),
  callStats: () => get<{ byStatus: Array<Record<string, unknown>> }>('/admin/llm/calls/stats'),

  outlier: (q: OutlierQuery) => get<PageResult<OutlierRecord>>('/admin/llm/outlier', { params: q }),
  outlierStats: () => get<{ byReason: Array<Record<string, unknown>> }>('/admin/llm/outlier/stats'),

  config: () => get<LlmConfig>('/admin/llm/config'),

  /** 在线试调一次兜底（不影响主链路） */
  dryRun: (body: { raw: string; normalized?: string; hintBrand?: string; hintSeries?: string }) =>
    post<FallbackResult>('/admin/llm/dry-run', body)
}
