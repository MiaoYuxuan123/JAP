import { ref } from 'vue'
import { useAuthStore } from '../stores/auth'
export const modeLabels = { SEGMENTATION: '文本切割', LABEL: '要素定性', RELATION: '论证关系', FULL_GRAPH: '综合解构' }
export const tagLabels = { SF: '个别事实', GF: '一般事实', SM: '裁判结论', GM: '一般规范', 'GM-L': '法律条文', 'GM-I': '法律解释', 'GM-C': '合同规范', 'GM-U': '习惯惯例', 'GM-M': '道德公序', 'GM-O': '其他规范' }
export const relationLabels = { S: '支持', A: '反驳', J: '组合', M: '匹配', I: '同一' }
const caseTagTones = ['blue', 'green', 'amber', 'purple', 'teal', 'berry']
const semanticTagTones = {
  GM: 'blue', 'GM-L': 'blue', 'GM-I': 'blue', 'GM-C': 'blue', 'GM-U': 'blue', 'GM-M': 'blue', 'GM-O': 'blue',
  SF: 'green', GF: 'purple', SM: 'amber',
  一般规范: 'blue', 法律条文: 'blue', 法律解释: 'blue', 合同及解释: 'blue', 合同规范: 'blue', 习惯与惯例: 'blue', 习惯惯例: 'blue', 道德与公序良俗: 'blue', 道德公序: 'blue', 其他规范判断: 'blue', 其他规范: 'blue',
  个别事实判断: 'green', 个别事实: 'green', 一般事实判断: 'purple', 一般事实: 'purple', 个别规范判断: 'amber', 裁判结论: 'amber'
}
const relationTones = { S: 'green', A: 'berry', J: 'purple', M: 'blue', I: 'teal' }
export function tagTone(tag = '') {
  const text = String(tag || '').trim()
  if (!text) return 'tone-neutral'
  if (semanticTagTones[text]) return `tone-${semanticTagTones[text]}`
  if (/^GM([-－]|$)/.test(text)) return 'tone-blue'
  let h = 5381
  for (const ch of text) h = (Math.imul(h, 33) + ch.codePointAt(0)) >>> 0
  return `tone-${caseTagTones[h % caseTagTones.length]}`
}
const caseTagShortNames = new Map(Object.entries({
  民事案件: '民事', 民事纠纷: '民事', 买卖合同纠纷: '买卖', 买卖合同与公司人格混同纠纷: '买卖',
  劳务合同纠纷: '劳务', 劳动争议: '劳动', 新就业形态劳动争议: '就业',
  房屋租赁合同纠纷: '租赁', 租赁合同纠纷: '租赁', 民间借贷纠纷: '借贷',
  新就业形态典型案例: '就业', 担保与金融: '担保', 担保与金融纠纷: '担保', 担保与金融借款合同纠纷: '担保',
  最高人民法院再审典型案例: '再审', 技术合作合同纠纷: '技术', 医疗与预付式服务合同纠纷: '医疗',
  矿业权压覆补偿典型案例: '矿业', 预付式消费典型判决: '消费', 最高法指导案例: '指导'
}))
export function shortCaseTag(tag = '') {
  const text = String(tag || '').trim()
  if (!text) return ''
  return caseTagShortNames.get(text) || Array.from(text).slice(0, 2).join('')
}
export function relationTone(type) {
  const text = String(type || '').trim().toUpperCase()
  return `tone-${relationTones[text] || 'neutral'}`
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
  if (message.type === 'TEACHING_COMMENT' && message.dataId) {
    return `/learning/submissions/${message.dataId}?focus=comment`
  }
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
