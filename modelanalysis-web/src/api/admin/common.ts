export interface PageQuery {
  page?: number
  size?: number
  keyword?: string
  [key: string]: unknown
}

export interface PageResult<T> {
  records: T[]
  total: number
  page: number
  size: number
}
