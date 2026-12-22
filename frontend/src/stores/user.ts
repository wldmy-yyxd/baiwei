import { defineStore } from 'pinia'
import { authApi } from '../api'
import type { User } from '../types'

function safeParseUser(): User | null {
  try { return JSON.parse(localStorage.getItem('bw_user') || 'null') as User | null }
  catch {
    localStorage.removeItem('bw_token'); localStorage.removeItem('bw_user')
    return null
  }
}
export const useUserStore = defineStore('user', {
  state: () => ({
    token: localStorage.getItem('bw_token') || '',
    user: safeParseUser(),
  }),
  getters: {
    isLogin: s => !!s.token,
    role: s => s.user?.role || '',
    displayName: s => s.user?.nickname || s.user?.username || '',
  },
  actions: {
    setAuth(token: string, user: User) {
      this.token = token; this.user = user
      localStorage.setItem('bw_token', token); localStorage.setItem('bw_user', JSON.stringify(user))
    },
    setUser(user: User) { this.user = user; localStorage.setItem('bw_user', JSON.stringify(user)) },
    async login(username: string, password: string) {
      const data: any = await authApi.login({ username, password })
      this.setAuth(data.token, data.user)
      return data.user
    },
    async fetchMe() { const u: any = await authApi.me(); this.setUser(u); return u },
    async logout() {
      try { await authApi.logout() } catch { /* ignore */ }
      this.token = ''; this.user = null
      localStorage.removeItem('bw_token'); localStorage.removeItem('bw_user')
    },
  },
})
