import { onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { syncTasksRoute } from '../../utils/navigationReturn'
import client from '../../api/client'

export function useTaskDetails(enrichDetail) {
  const tasks = ref([])
  const details = ref({})

  async function loadDetail(taskId) {
    const [detail, review] = await Promise.all([
      client.get(`/tasks/${taskId}`),
      client.get(`/reviews/${taskId}`)
    ])
    detail._review = review
    if (enrichDetail) await enrichDetail(taskId, detail)
    details.value[taskId] = detail
    return detail
  }

  async function ensureTaskInList(taskId) {
    if (!taskId || tasks.value.some((task) => task.taskId === taskId)) return
    const detail = details.value[taskId] || await loadDetail(taskId)
    tasks.value.unshift(detail.summary)
  }

  function applyOverviews(pageTasks, overviews = {}) {
    for (const task of pageTasks) {
      const overview = overviews[task.taskId]
      if (!overview?.detail) continue
      const detail = overview.detail
      detail._review = overview.review
      detail._segmentationReview = overview.segmentationReview
      detail._segmentationStatus = overview.segmentationStatus || {}
      details.value[task.taskId] = detail
    }
  }

  const router = useRouter()
  const route = useRoute()
  const activeTaskId = ref(null)
  const expandedKey = ref(null)
  const drawerVisible = ref(false)

  function openDrawer(taskId, rowKey = null) {
    syncTasksRoute(router, taskId, rowKey)
  }

  function handleDrawerClosed() {
    if (route.path !== '/tasks') return
    expandedKey.value = null
    if (route.query.expand || route.query.rowKey) syncTasksRoute(router, activeTaskId.value, null, false)
  }

  // The query is the single source of truth for clicks and return links.
  function bindDrawer(loadList, { prepare, useRowKey = false } = {}) {
    let ready = false
    async function restore() {
      if (!ready || route.path !== '/tasks') return
      const { taskId: id, expand, rowKey } = route.query
      const taskId = Number(id)
      activeTaskId.value = taskId || null
      drawerVisible.value = false
      if (!taskId) return
      await ensureTaskInList(taskId)
      if (expand !== '1' && !(useRowKey && rowKey)) return
      if (!details.value[taskId] || details.value[taskId]._listOverview) await loadDetail(taskId)
      if (prepare) await prepare(taskId)
      if (route.path !== '/tasks' || route.query.taskId !== id || route.query.expand !== expand || route.query.rowKey !== rowKey) return
      expandedKey.value = useRowKey ? rowKey || String(taskId) : taskId
      drawerVisible.value = true
    }
    onMounted(async () => {
      await loadList()
      ready = true
      await restore()
    })
    watch(() => [route.query.taskId, route.query.expand, route.query.rowKey], restore)
  }

  return { tasks, details, applyOverviews, activeTaskId, expandedKey, drawerVisible, bindDrawer, openDrawer, handleDrawerClosed }
}
