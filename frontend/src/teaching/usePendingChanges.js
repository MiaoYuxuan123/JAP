import { onUnmounted, watch } from 'vue'
import { onBeforeRouteLeave, onBeforeRouteUpdate } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'

// 退出登录会先清除会话并卸载页面，此时路由守卫尚未执行。
const activeChecks = new Set()
export async function canEndSession() {
  for (const check of activeChecks) {
    if (!(await check())) return false
  }
  return true
}

export function usePendingChanges(dirty, saving, message) {
  let confirming = false
  async function check() {
    if (saving.value) {
      ElMessage.info('正在保存，请稍候再离开')
      return false
    }
    if (!dirty.value) return true
    if (confirming) return false
    confirming = true
    try {
      await ElMessageBox.confirm(message, '有内容尚未保存', {
        confirmButtonText: '放弃并离开', cancelButtonText: '留在此页',
        type: 'warning', closeOnClickModal: false, autofocus: false
      })
      return !saving.value
    } catch {
      return false
    } finally {
      confirming = false
    }
  }
  function warn(event) {
    event.preventDefault()
    event.returnValue = ''
  }
  watch(() => dirty.value || saving.value, (pending, _, cleanup) => {
    if (!pending) return
    window.addEventListener('beforeunload', warn)
    cleanup(() => window.removeEventListener('beforeunload', warn))
  }, { immediate: true, flush: 'sync' })
  activeChecks.add(check)
  onUnmounted(() => activeChecks.delete(check))
  onBeforeRouteLeave(check)
  onBeforeRouteUpdate(check)
  return check
}
