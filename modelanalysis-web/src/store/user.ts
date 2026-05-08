import { defineStore } from 'pinia'
import { apiLogin, apiLogout, type LoginPayload } from '@/api/auth'

interface UserState {
  token: string
  username: string
  role: string
}

export const useUserStore = defineStore('user', {
  state: (): UserState => ({
    token: '',
    username: '',
    role: ''
  }),
  getters: {
    isLoggedIn: (s) => !!s.token
  },
  actions: {
    async login(payload: LoginPayload) {
      const resp = await apiLogin(payload)
      const data = resp.data!
      this.token = data.token
      this.username = data.username
      this.role = data.role
      return data
    },
    async logout(callServer = true) {
      if (callServer && this.token) {
        try {
          await apiLogout()
        } catch (e) {
          /* ignore */
        }
      }
      this.token = ''
      this.username = ''
      this.role = ''
    }
  },
  persist: {
    key: 'ma:user',
    storage: localStorage
  }
})
