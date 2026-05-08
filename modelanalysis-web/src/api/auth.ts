import { post, get } from './http'

export interface LoginPayload {
  username: string
  password: string
}

export interface LoginResult {
  token: string
  username: string
  role: string
  expireSeconds: number
}

export function apiLogin(payload: LoginPayload) {
  return post<LoginResult>('/auth/login', payload)
}

export function apiLogout() {
  return post('/auth/logout')
}

export function apiMe() {
  return get<Record<string, unknown>>('/auth/me')
}
