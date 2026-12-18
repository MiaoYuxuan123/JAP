import { ref } from 'vue'
import { useAuthStore } from '../stores/auth'
export const modeLabels = { SEGMENTATION: '文本切割', LABEL: '标签选择', RELATION: '关系选择', FULL_GRAPH: '综合解构' }
export const tagLabels = { SF: '个别事实', GF: '一般事实', SM: '裁判结论', GM: '一般规范', 'GM-L': '法律条文', 'GM-I': '法律解释', 'GM-C': '合同规范', 'GM-U': '习惯惯例', 'GM-M': '道德公序', 'GM-O': '其他规范' }
export const relationLabels = { S: '支持', A: '反驳', J: '组合', M: '匹配', I: '同一' }
const caseTagTones = ['blue', 'green', 'amber', 'purple', 'teal', 'berry']
export function tagTone(tag = '') {
  let h = 5381
  for (const ch of String(tag)) h = (Math.imul(h, 33) + ch.codePointAt(0)) >>> 0
  return `tone-${caseTagTones[h % caseTagTones.length]}`
}
export function isTeacher() { const a = useAuthStore(); return a.user?.role === 'admin' || a.user?.canCreateTask }
export function formatTime(value) { if (!value) return '不限时'; return new Date(value).toLocaleString('zh-CN', { timeZone: 'Asia/Shanghai', hour12: false }) }
export function generateRequestKey() {
  if (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function') {
    return crypto.randomUUID()
  }
  if (typeof crypto !== 'undefined' && typeof crypto.getRandomValues === 'function') {
    const bytes = new Uint8Array(16)
    crypto.getRandomValues(bytes)
    bytes[6] = (bytes[6] & 0x0f) | 0x40
    bytes[8] = (bytes[8] & 0x3f) | 0x80
    const hex = [...bytes].map(b => b.toString(16).padStart(2, '0')).join('')
    return `${hex.slice(0, 8)}-${hex.slice(8, 12)}-${hex.slice(12, 16)}-${hex.slice(16, 20)}-${hex.slice(20)}`
  }
  return `req-${Date.now().toString(36)}-${Math.random().toString(36).slice(2, 12)}`
}
export function messageRoute(message) {
  if (!message.taskId) return null
  if (message.type?.startsWith('TEACHING_')) return `${isTeacher() ? '/teaching' : '/learning'}/tasks/${message.taskId}`
  if (message.dataId) return `/tasks/${message.taskId}/data`
  return { path: '/tasks', query: { taskId: message.taskId, expand: '1' } }
}
export function useRequest() {
  const busy = ref(false), error = ref('')
  async function run(action) { if (busy.value) return; busy.value = true; error.value = ''; try { return await action() } catch (e) { error.value = e.response?.data?.message || e.message || '操作失败，请重试' } finally { busy.value = false } }
  return { busy, error, run }
}
