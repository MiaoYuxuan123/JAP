import { computed, onUnmounted, reactive, ref, watch } from 'vue'
import client from '../api/client'
import { useAuthStore } from '../stores/auth'
import { getToken } from '../utils/authStorage'

const emptyForm = () => ({ enabled: false, productName: '', publicBaseUrl: '', fromAddress: '', smtpHost: '', smtpPort: null, smtpUsername: '', smtpAuth: true, securityMode: 'SSL', password: '' })
const emptyStatus = () => ({ source: '', revision: 0, hasPassword: false, available: false, problem: null })
const fields = ['productName', 'publicBaseUrl', 'fromAddress', 'smtpHost', 'smtpUsername']
const limits = [128, 2048, 254, 255, 254]
const hasText = value => typeof value === 'string' && value.trim().length > 0
const safe = (value, limit) => typeof value === 'string' && value.length <= limit && !/[\x00-\x1f\x7f]/.test(value)
const emailValid = value => safe(value, 254) && /^[^\s@<>]+@[^\s@<>]+\.[^\s@<>]+$/.test(value)
function websiteValid(value) {
  try {
    // Check the raw path before URL normalizes dot segments away.
    const path = value.replace(/^[a-z]+:\/\/[^/]+/i, '').split(/[?#]/)[0]
    const decoded = decodeURIComponent(path)
    const url = new URL(value)
    return !/[\\\s]/.test(value) && !decoded.includes('\\') && !decoded.split('/').some(s => s === '.' || s === '..')
      && !url.username && !url.password && !value.includes('?') && !value.includes('#')
      && (url.protocol === 'https:' || url.protocol === 'http:')
  } catch { return false }
}
function hostValid(value) {
  try {
    if (/[\s/@?#\\]/.test(value)) return false
    const host = value.includes(':') && !value.startsWith('[') ? `[${value}]` : value
    const url = new URL(`smtp://${host}`)
    return Boolean(url.hostname) && !url.port && !url.username && !url.password && !url.pathname
  } catch { return false }
}

export function useAdminMailSettings() {
  const auth = useAuthStore()
  const form = reactive(emptyForm())
  const status = ref(emptyStatus())
  const loading = ref(false), saving = ref(false), testing = ref(false)
  const error = ref(''), message = ref(''), recipient = ref('')
  const loaded = ref(false)
  let baseline = JSON.stringify(form), savedHost = '', savedUsername = ''
  let generation = 0, disposed = false
  const dirty = computed(() => JSON.stringify(form) !== baseline)
  const busy = computed(() => loading.value || saving.value || testing.value)
  const allowed = () => !disposed && auth.isLoggedIn && auth.user?.role === 'admin' && getToken() === auth.token

  function clear() {
    generation += 1
    Object.assign(form, emptyForm()); status.value = emptyStatus()
    baseline = JSON.stringify(form); savedHost = ''; savedUsername = ''
    loading.value = saving.value = testing.value = loaded.value = false
    error.value = message.value = recipient.value = ''
  }
  watch(() => [auth.token, auth.user?.id, auth.user?.role], clear, { flush: 'sync' })
  function capture() {
    const version = generation, token = auth.token, id = auth.user?.id, role = auth.user?.role
    return () => allowed() && generation === version && auth.token === token && auth.user?.id === id && auth.user?.role === role
  }
  function apply(data) {
    const next = emptyForm()
    for (const field of fields) next[field] = data[field] ?? ''
    next.enabled = Boolean(data.enabled); next.smtpAuth = Boolean(data.smtpAuth)
    next.smtpPort = data.smtpPort ?? null; next.securityMode = data.securityMode ?? 'SSL'
    Object.assign(form, next)
    // Only consume the documented safe fields; never spread an API object into form state.
    status.value = { source: data.source, revision: data.revision, hasPassword: Boolean(data.hasPassword), available: Boolean(data.available), problem: data.problem ?? null }
    savedHost = form.smtpHost; savedUsername = form.smtpUsername
    baseline = JSON.stringify(form); loaded.value = true
  }
  function failure(e, fallback) { error.value = e.response?.data?.message || e.message || fallback }
  function validate(transport = false) {
    for (let i = 0; i < fields.length; i++) if (!safe(form[fields[i]], limits[i])) return '邮件配置字段格式或长度不正确'
    if (!safe(form.password, 2048)) return '授权码格式或长度不正确'
    if (hasText(form.publicBaseUrl) && !websiteValid(form.publicBaseUrl)) return '网站地址须为HTTP或HTTPS，且不能包含凭据、查询或路径遍历'
    if (hasText(form.fromAddress) && !emailValid(form.fromAddress)) return '发件邮箱格式不正确'
    if (hasText(form.smtpHost) && !hostValid(form.smtpHost)) return 'SMTP主机须为主机名或IP地址'
    if (form.smtpPort != null && (!Number.isInteger(form.smtpPort) || form.smtpPort < 1 || form.smtpPort > 65535)) return 'SMTP端口须在1至65535之间'
    if (!['SSL', 'STARTTLS', 'NONE'].includes(form.securityMode)) return '邮件加密模式不正确'
    if (!transport && form.smtpAuth && (status.value.source === 'DATABASE' || status.value.hasPassword) && (form.smtpHost !== savedHost || form.smtpUsername !== savedUsername) && !hasText(form.password)) return '修改SMTP主机或账号后请重新输入授权码'
    if ((transport || form.enabled) && (!hasText(form.fromAddress) || !hasText(form.smtpHost) || form.smtpPort == null)) return 'SMTP配置尚未完整填写'
    if (!transport && form.enabled && (!hasText(form.productName) || !hasText(form.publicBaseUrl))) return '启用邮件功能需要产品名称和网站公开地址'
    if ((transport || form.enabled) && form.smtpAuth && (!hasText(form.smtpUsername) || !(hasText(form.password) || status.value.hasPassword))) return 'SMTP认证需要账号和授权码'
    return ''
  }
  async function load() {
    if (!allowed() || busy.value) return
    const current = capture(); loading.value = true; error.value = message.value = ''
    try {
      const data = await client.get('/admin/mail-settings', { _mailSettingsCurrent: current })
      if (current()) apply(data)
    } catch (e) { if (current()) failure(e, '邮件配置加载失败，请重试') }
    finally { if (current()) loading.value = false }
  }
  async function save() {
    if (!allowed() || busy.value) return
    error.value = message.value = ''
    if (!loaded.value) { error.value = '请先加载邮件配置'; return }
    error.value = validate()
    if (error.value) return
    const current = capture(), payload = { revision: status.value.revision, enabled: form.enabled }
    for (const field of fields) payload[field] = form[field] === '' ? null : form[field]
    Object.assign(payload, { smtpPort: form.smtpPort, smtpAuth: form.smtpAuth, securityMode: form.securityMode, password: hasText(form.password) ? form.password : null })
    saving.value = true
    try {
      const data = await client.put('/admin/mail-settings', payload, { _mailSettingsCurrent: current })
      if (!current()) return
      apply(data); message.value = '邮件配置已保存，新开始的发信使用此配置'
    } catch (e) { if (current()) failure(e, '邮件配置保存失败，请重试') }
    finally { if (current()) saving.value = false }
  }
  async function sendTest() {
    if (!allowed() || busy.value) return
    error.value = message.value = ''
    if (!loaded.value || dirty.value || status.value.source !== 'DATABASE' || status.value.revision <= 0) { error.value = '请先保存邮件配置，再发送测试邮件'; return }
    error.value = validate(true)
    if (error.value) return
    // Reject controls before trim so a pasted newline cannot bypass validation.
    const email = recipient.value.trim().toLowerCase()
    if (!safe(recipient.value, 254) || !emailValid(email)) { error.value = '请输入有效测试收件邮箱（不超过254个字符）'; return }
    const current = capture(); testing.value = true
    try {
      await client.post('/admin/mail-settings/test', { revision: status.value.revision, email }, { timeout: 60_000, _mailSettingsCurrent: current })
      if (current()) { recipient.value = email; message.value = '测试邮件已提交SMTP，请检查收件箱及垃圾邮件；SMTP接受不保证最终送达' }
    } catch (e) { if (current()) failure(e, '测试邮件发送失败，请检查配置后重试') }
    finally { if (current()) testing.value = false }
  }
  onUnmounted(() => { disposed = true; clear() })
  return { form, status, loading, saving, testing, error, message, recipient, dirty, busy, load, save, sendTest }
}
