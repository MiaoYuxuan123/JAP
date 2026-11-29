import { onUnmounted, ref } from 'vue'
import client from '../api/client'
import { useAuthStore } from '../stores/auth'
import { getToken } from '../utils/authStorage'

export const resetRequestMessage = '如果该邮箱已绑定账号，我们会发送密码重置邮件，请检查收件箱及垃圾邮件。'
// 32 bytes encoded as canonical, unpadded base64url: the final two bits are zero.
export const isRecoveryToken = token => typeof token === 'string' && /^[A-Za-z0-9_-]{42}[AEIMQUYcgkosw048]$/.test(token)

export function useEmailRecovery() {
  const auth = useAuthStore()
  const busy = ref(false)
  const error = ref('')
  const success = ref(false)
  const message = ref('')
  const cooldown = ref(0)
  let timer
  let disposed = false
  let linkVersion = 0

  function resetLinkState() {
    linkVersion += 1
    error.value = ''
    success.value = false
    busy.value = false
  }

  async function submit(path, payload) {
    const version = linkVersion
    busy.value = true
    error.value = ''
    success.value = false
    try {
      await client.post(path, payload)
      return true
    } catch (e) {
      if (!disposed && version === linkVersion) error.value = e.response?.data?.message || e.message || '请求失败，请重试'
      return false
    } finally {
      if (!disposed && version === linkVersion) busy.value = false
    }
  }

  async function requestReset(email) {
    if (busy.value || cooldown.value || disposed) return
    message.value = ''
    error.value = ''
    const normalized = email.trim().toLowerCase()
    if (normalized.length > 254 || !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(normalized)) {
      error.value = '请输入有效邮箱（不超过 254 个字符）'
      return
    }
    if (!await submit('/auth/password/forgot', { email: normalized }) || disposed) return
    message.value = resetRequestMessage
    cooldown.value = 60
    timer = setInterval(() => {
      cooldown.value -= 1
      if (!cooldown.value) clearInterval(timer)
    }, 1000)
  }

  async function verifyEmail(token) {
    if (busy.value || success.value || disposed) return
    if (!isRecoveryToken(token)) { error.value = '链接无效，请重新申请'; return }
    const version = linkVersion
    if (await submit('/auth/email/verify', { token }) && !disposed && version === linkVersion) success.value = true
  }

  async function resetPassword(token, newPassword, confirmation) {
    if (busy.value || success.value || disposed) return
    error.value = ''
    if (!isRecoveryToken(token)) { error.value = '链接无效，请重新申请'; return }
    if (newPassword.length < 6 || newPassword.length > 128) { error.value = '新密码须为 6–128 个字符'; return }
    if (newPassword !== confirmation) { error.value = '两次密码输入不一致'; return }
    const initiatingUser = auth.user
    const initiatingToken = auth.token
    const storedToken = getToken()
    const version = linkVersion
    if (await submit('/auth/password/reset', { token, newPassword })) {
      // Clear the initiating browser session even after navigation, but preserve a
      // later login. The server still decides whether that newer JWT is valid.
      if (auth.user === initiatingUser && auth.token === initiatingToken && getToken() === storedToken) auth.clearLocalSession()
      if (!disposed && version === linkVersion) success.value = true
    }
  }

  onUnmounted(() => { disposed = true; clearInterval(timer) })
  return { busy, error, success, message, cooldown, requestReset, verifyEmail, resetPassword, resetLinkState }
}
