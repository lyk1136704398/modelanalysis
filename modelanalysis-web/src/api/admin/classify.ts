import { get } from '../http'

export interface StandardClassify {
  id: string
  parentId?: string
  name: string
  businessCode?: string
}

export const classifyApi = {
  list: () => get<StandardClassify[]>('/admin/classify/list'),
  search: (keyword: string) => get<StandardClassify[]>('/admin/classify/search', { params: { keyword } })
}
