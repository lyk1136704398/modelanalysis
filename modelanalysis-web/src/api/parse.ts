import { post } from './http'

export interface ParseRequest {
  raw: string
  trace?: boolean
  hintBrand?: string
  hintSeries?: string
}

export interface NormalizeTrace {
  phase: string
  before: string
  after: string
  hitRules: string[]
  costMs: number
}

export interface Segment {
  name: string
  raw: string
  value: string
  numericValue?: number
  unit?: string
  confidence?: number
  matched?: boolean
  tableName?: string
}

export interface ParseResponse {
  raw: string
  normalized: string
  templateId?: number
  templateCode?: string
  brandCode?: string
  seriesCode?: string
  deviceTypeCode?: string
  channel?: string
  segments?: Segment[]
  traces?: NormalizeTrace[]
  missingSlots?: string[]
  suggestedQuestions?: string[]
  totalMs?: number
  goldReference?: GoldReference
}

export interface GoldReference {
  id: number
  rowNo?: number
  sourceFile?: string
  brandHint?: string
  parseStatus?: string
  slots: Record<string, string>
}

export function apiParse(req: ParseRequest) {
  return post<ParseResponse>('/parse', req)
}
