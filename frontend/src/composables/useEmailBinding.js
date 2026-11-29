import { onUnmounted, ref, watch } from 'vue'
import client from '../api/client'
import { useAuthStore } from '../stores/auth'
import { getToken } from '../utils/authStorage'

export function useEmailBinding() {
  const auth = useAuthStore()
  const status = ref({ email: null, pendingEmail: null, pendingExpiresAt: null, available: false })
  const email = ref('')
  const currentPassword = ref('')
  const loading = ref(false)
  const sending = ref(false)
  const cooldown = ref(0)
  const error = ref('')
  let timer = null
  let disposed = false
  let sessionVersion = 0

  watch(() => [auth.token, auth.user?.id], () => {
    sessionVersion += 1
    status.value = { email: null, pendingEmail: null, pendingExpiresAt: null, available: false }
    email.value = ''
    currentPassword.value = ''
    loading.value = false
    sending.value = false
    cooldown.value = 0
    error.value = ''
    if (timer) clearInterval(timer)
    timer = null
  }, { flush: 'sync' })

  function captureSession() {
    const version = sessionVersion
    const token = auth.token
    const userId = auth.user?.id
    return () => !disposed && version === sessionVersion && auth.isLoggedIn
      && auth.token === token && auth.user?.id === userId && getToken() === token
  }

  async function load() {
    if (loading.value || disposed || !auth.isLoggedIn) return
    const isCurrent = captureSession()
    loading.value = true
    error.value = ''
    try {
      const data = await client.get('/users/me/email')
      if (!isCurrent()) return
      status.value = data
      email.value = data.pendingEmail || data.email || ''
    } catch (e) {
      if (isCurrent()) error.value = e.response?.data?.message || e.message || '邮箱状态加载失败，请重试'
    } finally {
      if (isCurrent()) loading.value = false
    }
  }

  async function send() {
    if (disposed || !auth.isLoggedIn || sending.value || loading.value || cooldown.value > 0) return
    const isCurrent = captureSession()
    error.value = ''
    if (!status.value.available) {
      error.value = '邮箱验证服务暂不可用，请联系管理员'
      return
    }
    const normalizedEmail = email.value.trim().toLowerCase()
    if (!normalizedEmail || !currentPassword.value) {
      error.value = '请填写绑定邮箱和当前密码'
      return
    }
    if (normalizedEmail.length > 254 || !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(normalizedEmail)) {
      error.value = '请输入有效邮箱（不超过 254 个字符）'
      return
    }
    sending.value = true
    try {
      // Private binding waits for SMTP. Each backend connection/read/write operation
      // has a 5s timeout; allow multiple SMTP round trips beyond the shared 10s limit.
      await client.post('/users/me/email/verification', {
        email: normalizedEmail,
        currentPassword: currentPassword.value
      }, { timeout: 60_000 })
      if (!isCurrent()) return
      currentPassword.value = ''
      email.value = normalizedEmail
      cooldown.value = 60
      timer = setInterval(() => {
        cooldown.value -= 1
        if (cooldown.value === 0) {
          clearInterval(timer)
          timer = null
        }
      }, 1000)
      await load()
    } catch (e) {
      if (isCurrent()) error.value = e.response?.data?.message || e.message || '验证邮件发送失败，请重试'
    } finally {
      if (isCurrent()) sending.value = false
    }
  }

  onUnmounted(() => {
    disposed = true
    currentPassword.value = ''
    if (timer) clearInterval(timer)
  })

  return { status, email, currentPassword, loading, sending, cooldown, error, load, send }
}
