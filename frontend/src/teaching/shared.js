import { ref } from 'vue'
import { useAuthStore } from '../stores/auth'
export const modeLabels = { SEGMENTATION: '文本切割', LABEL: '标签选择', RELATION: '关系选择', FULL_GRAPH: '综合解构' }
export const tagLabels = { SF: '个别事实', GF: '一般事实', SM: '裁判结论', GM: '一般规范', 'GM-L': '法律条文', 'GM-I': '法律解释', 'GM-C': '合同规范', 'GM-U': '习惯惯例', 'GM-M': '道德公序', 'GM-O': '其他规范' }
export const relationLabels = { S: '支持', A: '反驳', J: '组合', M: '匹配', I: '同一' }
export function isTeacher() { const a = useAuthStore(); return a.user?.role === 'admin' || a.user?.canCreateTask }
export function formatTime(value) { if (!value) return '不限时'; return new Date(value).toLocaleString('zh-CN', { timeZone: 'Asia/Shanghai', hour12: false }) }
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
