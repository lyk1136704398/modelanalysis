import { get } from './http'

export interface LlmPingResp {
  model: string
  apiKeyConfigured: boolean
  status: string
  rawText?: string
  latencyMs?: number
  inputTokens?: number
  outputTokens?: number
  requestId?: string
  hint?: string
}

export interface LlmEmbedResp {
  model: string
  dim: number
  status: string
  count?: number
  realDim?: number
  latencyMs?: number
}

export interface CachePingResp {
  written: number
  readBack: number
  ok: boolean
}

export const apiLlmPing = () => get<LlmPingResp>('/admin/llm/ping')
export const apiLlmEmbed = () => get<LlmEmbedResp>('/admin/llm/embed')
export const apiCachePing = () => get<CachePingResp>('/admin/cache/ping')
