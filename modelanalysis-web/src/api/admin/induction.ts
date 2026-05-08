import { get, post } from '../http'

export interface InductionRunReport {
  jobCode: string
  totalRows: number
  clustersFound: number
  clustersPersisted: number
  candidatesGenerated: number
  candidatesDrafted: number
  candidatesSkipped: number
  confidenceHistogram: Record<string, number>
  topCandidates: TemplateCandidatePreview[]
  costMs: number
}

export interface TemplateCandidatePreview {
  clusterId: string
  clusterSize: number
  validatedCount: number
  confidence: number
  regex: string
  brandCode: string
  seriesCode: string
  centroidText: string
  templateCode: string
  drafted: boolean
  skipReason?: string
}

export interface InductionJob {
  id: number
  jobCode: string
  stage: string
  status: string
  reportJson?: string
  total: number
  processed: number
  startedAt?: string
  finishedAt?: string
  triggeredBy?: string
}

export interface ClusterRecord {
  id: number
  jobCode: string
  clusterId: string
  signature: string
  size: number
  brandMajority?: string
  seriesMajority?: string
  centroidText?: string
  metrics?: string
  sampleIds?: string
  createdAt?: string
}

export const inductionApi = {
  /** 触发 W3 自动建模管道。onlyFailed=true 仅对未通过金标行；dryRun=true 不落库。 */
  run: (onlyFailed = true, dryRun = false) =>
    post<InductionRunReport>('/admin/induction/run', undefined, {
      params: { onlyFailed, dryRun }
    }),
  /** 最近作业列表 */
  jobs: (limit = 20) => get<InductionJob[]>('/admin/induction/jobs', { params: { limit } }),
  /** 簇列表（可按 jobCode 过滤） */
  clusters: (jobCode?: string, limit = 100) =>
    get<ClusterRecord[]>('/admin/induction/clusters', { params: { jobCode, limit } }),
  /** 簇详情 */
  cluster: (id: number) => get<ClusterRecord>(`/admin/induction/clusters/${id}`)
}
