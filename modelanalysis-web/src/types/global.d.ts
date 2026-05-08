declare module '*.vue' {
  import type { DefineComponent } from 'vue'
  // eslint-disable-next-line @typescript-eslint/no-explicit-any
  const component: DefineComponent<{}, {}, any>
  export default component
}

declare module '*.scss'
declare module '*.css'

export interface ApiResult<T = unknown> {
  code: number
  message: string
  data?: T
  traceId?: string
  timestamp?: number
}
