import axios, { AxiosError, AxiosInstance, AxiosRequestConfig } from 'axios'
import { ElMessage } from 'element-plus'
import type { ApiResult } from '@/types/global'
import { useUserStore } from '@/store/user'
import router from '@/router'

const TRACE_HEADER = 'X-Trace-Id'

function genTraceId(): string {
  const r = () => Math.random().toString(16).slice(2, 10)
  return `${Date.now().toString(16)}${r()}${r()}`
}

const http: AxiosInstance = axios.create({
  baseURL: '/api',
  timeout: 30000
})

http.interceptors.request.use((config) => {
  const userStore = useUserStore()
  config.headers = config.headers || {}
  if (userStore.token) {
    config.headers['Authorization'] = `Bearer ${userStore.token}`
  }
  if (!config.headers[TRACE_HEADER]) {
    config.headers[TRACE_HEADER] = genTraceId()
  }
  return config
})

http.interceptors.response.use(
  (resp) => {
    const body = resp.data as ApiResult
    if (body && typeof body.code === 'number') {
      if (body.code === 0) {
        return body
      }
      // 业务错误
      if (body.code === 1401 /* UNAUTHORIZED */) {
        const userStore = useUserStore()
        userStore.logout(false)
        router.replace({ path: '/login', query: { redirect: router.currentRoute.value.fullPath } })
      }
      ElMessage.error(`[${body.code}] ${body.message || 'request failed'}`)
      return Promise.reject(body)
    }
    return resp.data
  },
  (err: AxiosError) => {
    const status = err.response?.status
    if (status === 401) {
      const userStore = useUserStore()
      userStore.logout(false)
      router.replace({ path: '/login', query: { redirect: router.currentRoute.value.fullPath } })
      return Promise.reject(err)
    }
    const respBody = err.response?.data as ApiResult | undefined
    const msg = respBody?.message || err.message || 'network error'
    ElMessage.error(msg)
    return Promise.reject(err)
  }
)

export function get<T = unknown>(url: string, config?: AxiosRequestConfig) {
  return http.get<unknown, ApiResult<T>>(url, config)
}

export function post<T = unknown>(url: string, data?: unknown, config?: AxiosRequestConfig) {
  return http.post<unknown, ApiResult<T>>(url, data, config)
}

export function put<T = unknown>(url: string, data?: unknown, config?: AxiosRequestConfig) {
  return http.put<unknown, ApiResult<T>>(url, data, config)
}

export function del<T = unknown>(url: string, config?: AxiosRequestConfig) {
  return http.delete<unknown, ApiResult<T>>(url, config)
}

export default http
