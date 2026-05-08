import { get } from '../http'

export interface StatsOverview {
  brand: number
  deviceType: number
  series: number
  template: { draft: number; pending_review: number; active: number; archived: number }
  slotLookup: number
  normalizationRule: number
}

export const statsApi = {
  overview: () => get<StatsOverview>('/admin/stats/overview')
}
