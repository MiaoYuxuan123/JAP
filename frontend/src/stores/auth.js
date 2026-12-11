import { defineStore } from 'pinia'
import client from '../api/client'
import { isJwtExpired } from '../utils/jwt'
import {
  clearSession,
  clearRememberedCredentials,
  getStoredUser,
  getToken,
  hasPersistentSession,
  persistSession
} from '../utils/authStorage'

function loadSession() {
  const token = getToken()
  const user = getStoredUser()
  if (!token || !user || isJwtExpired(token)) {
    clearSession()
    return { token: '', user: null }
  }
  return { token, user }
}

export const useAuthStore = defineStore('auth', {
  state: () => ({ ...loadSession(), identityCheckedAt: 0, identityToken: '' }),
  getters: {
    isLoggedIn: (state) => Boolean(state.token && state.user && !isJwtExpired(state.token))
  },
  actions: {
    async syncIdentity() {
      const token = this.token
      if (!this.isLoggedIn || (this.identityToken === token && Date.now() - this.identityCheckedAt < 30000)) return
      const user = await client.get('/users/me')
      if (this.token !== token || !user?.id || !user?.role) return
      this.user = user
      persistSession(token, user, hasPersistentSession())
      this.identityToken = token
      this.identityCheckedAt = Date.now()
    },
    clearLocalSession() {
      this.token = ''
      this.user = null
      clearSession()
      clearRememberedCredentials()
      sessionStorage.removeItem('jap_remembered_credentials')
    },
    async login(payload) {
      const rememberMe = Boolean(payload?.rememberMe)
      const data = await client.post('/auth/login', {
        username: payload.username,
        password: payload.password,
        rememberMe
      })
      this.refreshSession(data, rememberMe)
    },
    async updateProfile(payload) {
      if (!this.user?.id) throw new Error('未登录')
      const data = await client.put(`/users/${this.user.id}`, payload)
      if (data?.token && data?.user) {
        this.refreshSession(data, hasPersistentSession())
      }
    },
    refreshSession(data, rememberMe = hasPersistentSession()) {
      if (!data?.token || !data?.user) {
        throw new Error('会话响应异常')
      }
      if (isJwtExpired(data.token)) {
        throw new Error('服务器返回的令牌已过期')
      }
      this.token = data.token
      this.user = data.user
      persistSession(data.token, data.user, rememberMe)
    },
    async logout() {
      try { await client.post('/auth/logout'); } catch (_) { /* ignore */ }
      this.token = ''
      this.user = null
      clearSession()
    },
    ensureSession() {
      if (!this.isLoggedIn) {
        this.token = ''
        this.user = null
        clearSession()
      }
    }
  }
})
